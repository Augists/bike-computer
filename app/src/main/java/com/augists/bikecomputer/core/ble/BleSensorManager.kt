package com.augists.bikecomputer.core.ble

import android.Manifest
import com.augists.bikecomputer.BuildConfig
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** 扫到的一个传感器。 */
data class DiscoveredSensor(
    val address: String,
    val name: String,
    val hasCsc: Boolean,
    val hasHeartRate: Boolean,
)

/**
 * BLE 传感器（速度/踏频 CSC 0x1816、心率 0x180D）。
 *
 * 为什么单独做这块：手机 GPS 收不到信号时，速度计/踏频计仍然能给出真实数据，
 * 骑行距离也能靠轮速累加出来——这比"什么都记不到"好得多。
 *
 * 只做标准 GATT：扫描 → 连接 → 订阅 Measurement 特征值。
 */
class BleSensorManager(private val context: Context) {

    private val _state = MutableStateFlow(BleSensorState(supported = isSupported()))
    val state: StateFlow<BleSensorState> = _state.asStateFlow()

    private val _found = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
    val found: StateFlow<List<DiscoveredSensor>> = _found.asStateFlow()

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private var gatt: BluetoothGatt? = null
    private var wheelCircumferenceM = CscCalculator.DEFAULT_WHEEL_CIRCUMFERENCE_M
    private val mainHandler = Handler(Looper.getMainLooper())
    private val setupTimeout = Runnable { closeConnection("连接传感器超时，请重新扫描连接") }
    private val expiryCheck = Runnable { refreshReadings() }
    private var measurements = emptyMap<UUID, BluetoothGattCharacteristic>()
    private val subscriptions = GattSubscriptionQueue(
        write = ::writeSubscription,
        onResult = ::onSubscriptionResult,
        onComplete = ::finishSubscriptions,
    )
    private val scanTimeoutRunnable = Runnable {
        if (_state.value.scanning) {
            log("扫描超时自动停止")
            stopScan()
        }
    }

    /** 是否显示所有 BLE 设备（有些心率设备广播里不带服务 UUID） */
    private var includeAllDevices = false

    fun setIncludeAllDevices(enabled: Boolean) {
        includeAllDevices = enabled
    }

    fun isSupported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    fun hasPermission(): Boolean =
        requiredPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    fun requiredPermissions(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun hasConnectPermission(): Boolean {
        @Suppress("DEPRECATION")
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_CONNECT
        } else {
            Manifest.permission.BLUETOOTH
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun setWheelCircumference(meters: Double) {
        wheelCircumferenceM = meters.coerceIn(1.0, 3.0)
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (_state.value.scanning) return
        if (!hasPermission()) {
            log("扫描被拒绝：缺少蓝牙权限")
            val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "附近设备" else "定位"
            _state.update { it.copy(lastError = "扫描需要${permission}权限，请在系统设置中授权") }
            return
        }
        if (!isSupported()) {
            log("这台设备不支持 BLE")
            _state.update { it.copy(supported = false, lastError = "当前设备不支持低功耗蓝牙（BLE）") }
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            log("蓝牙未开启")
            _state.update { it.copy(scanning = false, lastError = "请先打开手机蓝牙后再扫描传感器") }
            return
        }
        val scanner = btAdapter.bluetoothLeScanner ?: run {
            log("无法获取 BLE 扫描器")
            _state.update { it.copy(scanning = false, lastError = "请确认手机蓝牙已开启后重试") }
            return
        }
        _found.value = emptyList()
        _state.update { it.copy(scanning = true, lastError = null) }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching { scanner.startScan(null, settings, scanCallback) }
            .onSuccess {
                mainHandler.removeCallbacks(scanTimeoutRunnable)
                mainHandler.postDelayed(scanTimeoutRunnable, SCAN_TIMEOUT_MS)
            }
            .onFailure {
                log("扫描失败：${it.message}")
                _state.update { s -> s.copy(scanning = false, lastError = "扫描启动失败：${it.message ?: "请重试"}") }
            }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        mainHandler.removeCallbacks(scanTimeoutRunnable)
        if (!hasPermission()) {
            _state.update { it.copy(scanning = false) }
            return
        }
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        _state.update { it.copy(scanning = false) }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!_state.value.scanning) return
            val record = result.scanRecord ?: return
            val services = record.serviceUuids?.map { it.uuid } ?: emptyList()
            val hasCsc = services.contains(CSC_SERVICE)
            val hasHr = services.contains(HR_SERVICE)
            val rawName = record.deviceName
                ?: if (hasConnectPermission()) runCatching { result.device.name }.getOrNull() else null
            // 一些心率播发设备不在广告包中列出服务，连接后再验证。
            if (!SensorFilter.shouldShow(rawName, hasCsc, hasHr, includeAllDevices)) return
            val address = result.device.address ?: return
            val name = rawName ?: when {
                hasCsc -> "速度/踏频传感器"
                hasHr -> "心率传感器"
                else -> "未命名蓝牙设备"
            }
            val sensor = DiscoveredSensor(address, name, hasCsc, hasHr)
            _found.update { current ->
                if (current.any { it.address == address }) {
                    current.map { if (it.address == address) sensor else it }
                } else {
                    current + sensor
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            if (!_state.value.scanning) return
            log("扫描失败 errorCode=$errorCode")
            mainHandler.removeCallbacks(scanTimeoutRunnable)
            _state.update { it.copy(scanning = false, lastError = "蓝牙扫描失败，请重试（$errorCode）") }
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String, name: String) {
        if (!hasConnectPermission()) {
            _state.update { it.copy(lastError = "缺少蓝牙权限，请开启附近设备权限") }
            return
        }
        val device = runCatching { adapter?.takeIf { it.isEnabled }?.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            _state.update { it.copy(lastError = "找不到传感器，请确认蓝牙已开启并重新扫描") }
            return
        }
        stopScan()
        disconnect()
        _state.update {
            it.copy(
                connectedAddress = address,
                connectedName = name,
                phase = BleConnectionPhase.CONNECTING,
            )
        }
        val result = runCatching {
            device.connectGatt(
                context, false, gattCallback, BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M_MASK, mainHandler,
            )
        }
        gatt = result.getOrNull()
        if (gatt == null) {
            log("connectGatt 失败：${result.exceptionOrNull()?.message}")
            closeConnection("连接传感器失败，请重试")
        } else {
            mainHandler.postDelayed(setupTimeout, SETUP_TIMEOUT_MS)
        }
    }

    fun disconnect() = closeConnection()

    @SuppressLint("MissingPermission")
    private fun closeConnection(error: String? = null) {
        val previous = gatt
        gatt = null
        mainHandler.removeCallbacks(setupTimeout)
        mainHandler.removeCallbacks(expiryCheck)
        subscriptions.clear()
        measurements = emptyMap()
        runCatching { previous?.disconnect() }
        runCatching { previous?.close() }
        CscCalculator.reset()
        _state.update { BleSensorState(supported = it.supported, scanning = it.scanning, lastError = error) }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (this@BleSensorManager.gatt !== gatt) return
            when {
                status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED -> {
                    closeConnection("传感器连接已断开，可重新扫描连接（$status）")
                }
                newState == BluetoothProfile.STATE_CONNECTED -> {
                    _state.update { it.copy(phase = BleConnectionPhase.SUBSCRIBING) }
                    if (!runCatching { gatt.discoverServices() }.getOrDefault(false)) {
                        closeConnection("无法读取传感器服务，请重新连接")
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (this@BleSensorManager.gatt !== gatt || measurements.isNotEmpty()) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                closeConnection("无法读取传感器服务，请重新连接（$status）")
                return
            }
            val csc = gatt.getService(CSC_SERVICE)?.getCharacteristic(CSC_MEASUREMENT)
            val hr = gatt.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)

            if (csc == null && hr == null) {
                val hint = if (SensorFilter.isAppleWatch(_state.value.connectedName)) {
                    "未发现标准心率服务。请在兼容应用中启动 Apple Watch 心率播发，再连接播发端。"
                } else {
                    "设备没有提供标准心率或速度／踏频服务"
                }
                closeConnection(hint)
                return
            }

            measurements = listOfNotNull(csc, hr).associateBy { it.uuid }
            subscriptions.start(measurements.keys.toList())
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (this@BleSensorManager.gatt !== gatt || descriptor.uuid != CCCD) return
            subscriptions.onWriteComplete(descriptor.characteristic.uuid, status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (this@BleSensorManager.gatt !== gatt) return
            handleValue(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (this@BleSensorManager.gatt !== gatt) return
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            handleValue(characteristic.uuid, value)
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeSubscription(uuid: UUID): Boolean {
        val gatt = gatt ?: return false
        val characteristic = measurements[uuid] ?: return false
        val descriptor = characteristic.getDescriptor(CCCD) ?: return false
        val value = when {
            characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ->
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            characteristic.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0 ->
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> return false
        }
        return runCatching {
            if (!gatt.setCharacteristicNotification(characteristic, true)) return@runCatching false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = value
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(descriptor)
            }
        }.getOrDefault(false)
    }

    private fun onSubscriptionResult(uuid: UUID, success: Boolean) {
        _state.update {
            if (success) {
                it.copy(cscReady = it.cscReady || uuid == CSC_MEASUREMENT, hrReady = it.hrReady || uuid == HR_MEASUREMENT)
            } else {
                val label = if (uuid == HR_MEASUREMENT) "心率" else "速度／踏频"
                it.copy(lastError = "$label 数据订阅失败，可重新连接")
            }
        }
    }

    private fun finishSubscriptions() {
        mainHandler.removeCallbacks(setupTimeout)
        val state = _state.value
        if (state.cscReady || state.hrReady) {
            _state.update { it.copy(phase = BleConnectionPhase.SUBSCRIBED) }
        } else {
            closeConnection("无法订阅传感器数据，请重新连接")
        }
    }

    private fun handleValue(uuid: UUID, value: ByteArray) {
        val now = SystemClock.elapsedRealtime()
        when (uuid) {
            CSC_MEASUREMENT -> {
                if (!_state.value.cscReady) return
                val sample = CscCalculator.onMeasurement(value, wheelCircumferenceM)
                if (sample.speedMps == null && sample.cadenceRpm == null) return
                _state.update {
                    it.copy(
                        speedMps = sample.speedMps ?: it.speedMps,
                        cadenceRpm = sample.cadenceRpm ?: it.cadenceRpm,
                        speedUpdatedAtMs = if (sample.speedMps != null) now else it.speedUpdatedAtMs,
                        cadenceUpdatedAtMs = if (sample.cadenceRpm != null) now else it.cadenceUpdatedAtMs,
                    )
                }
            }

            HR_MEASUREMENT -> {
                if (!_state.value.hrReady) return
                val bpm = HeartRateParser.parse(value) ?: return
                _state.update {
                    it.copy(heartRateBpm = bpm, heartRateUpdatedAtMs = now)
                }
            }
        }
        refreshReadings()
    }

    private fun refreshReadings() {
        val now = SystemClock.elapsedRealtime()
        _state.update { it.freshReadings(now) }
        mainHandler.removeCallbacks(expiryCheck)
        val expiry = _state.value.nextReadingExpiryMs() ?: return
        mainHandler.postDelayed(expiryCheck, (expiry - now).coerceAtLeast(1L))
    }

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, message)
    }

    companion object {
        private const val TAG = "BleSensor"
        private const val SCAN_TIMEOUT_MS = 15_000L
        private const val SETUP_TIMEOUT_MS = 20_000L
        private val CSC_SERVICE: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        private val CSC_MEASUREMENT: UUID = UUID.fromString("00002a5b-0000-1000-8000-00805f9b34fb")
        private val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        private val HR_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
