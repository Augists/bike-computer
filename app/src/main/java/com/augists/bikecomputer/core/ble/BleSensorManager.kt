package com.augists.bikecomputer.core.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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

/** 传感器实时状态，UI 只依赖这个。 */
data class BleSensorState(
    val supported: Boolean = true,
    val scanning: Boolean = false,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    /** 是否拿到了速度/踏频数据服务 */
    val cscReady: Boolean = false,
    /** 是否拿到了心率服务 */
    val hrReady: Boolean = false,
    val speedMps: Double? = null,
    val cadenceRpm: Int? = null,
    val heartRateBpm: Int? = null,
    /** 最近一次收到数据的时刻（墙钟），用于判断数据是否还新鲜 */
    val lastUpdateMs: Long = 0L,
    /** 连接/订阅失败等错误，给界面显示 */
    val lastError: String? = null,
) {
    val connected: Boolean get() = connectedAddress != null
}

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

    fun hasPermission(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            @Suppress("DEPRECATION")
            listOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
        return needed.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermissions(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        @Suppress("DEPRECATION")
        listOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
    }

    fun setWheelCircumference(meters: Double) {
        wheelCircumferenceM = meters.coerceIn(1.0, 3.0)
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!hasPermission()) {
            log("扫描被拒绝：缺少蓝牙权限")
            _state.update { it.copy(lastError = "缺少蓝牙权限，请在系统设置中开启附近设备权限") }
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
            val record = result.scanRecord ?: return
            val services = record.serviceUuids?.map { it.uuid } ?: emptyList()
            val hasCsc = services.contains(CSC_SERVICE)
            val hasHr = services.contains(HR_SERVICE)
            val rawName = record.deviceName
                ?: if (hasPermission()) runCatching { result.device.name }.getOrNull() else null
            // Apple Watch 广播心率时不保证把 0x180D 放进广播包，
            // 所以不能只看服务 UUID，否则手表根本不显示。
            if (!SensorFilter.shouldShow(rawName, hasCsc, hasHr, includeAllDevices)) return
            val address = result.device.address ?: return
            val name = rawName
                ?: if (hasCsc) "速度/踏频传感器" else "心率传感器"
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
            log("扫描失败 errorCode=$errorCode")
            mainHandler.removeCallbacks(scanTimeoutRunnable)
            _state.update { it.copy(scanning = false, lastError = "蓝牙扫描失败，请重试（$errorCode）") }
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String, name: String) {
        if (!hasPermission()) {
            log("连接被拒绝：缺少蓝牙权限")
            return
        }
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        stopScan()
        disconnect()
        CscCalculator.reset()
        _state.update {
            it.copy(
                connectedAddress = address,
                connectedName = name,
                cscReady = false,
                hrReady = false,
                speedMps = null,
                cadenceRpm = null,
                heartRateBpm = null,
                lastError = null,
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
            _state.update {
                it.copy(connectedAddress = null, connectedName = null, lastError = "连接传感器失败，请重试")
            }
        } else {
            log("连接传感器 $name($address)")
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val previous = gatt
        gatt = null
        runCatching { previous?.disconnect() }
        runCatching { previous?.close() }
        CscCalculator.reset()
        _state.update {
            it.copy(
                connectedAddress = null,
                connectedName = null,
                cscReady = false,
                hrReady = false,
                speedMps = null,
                cadenceRpm = null,
                heartRateBpm = null,
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (this@BleSensorManager.gatt !== gatt) return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("已连接，开始发现服务")
                runCatching { gatt.discoverServices() }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("连接断开 status=$status")
                // 断连后必须释放底层 GATT 客户端句柄，防止耗尽系统上限导致后续无法连接
                this@BleSensorManager.gatt = null
                runCatching { gatt.close() }
                CscCalculator.reset()
                _state.update {
                    it.copy(
                        connectedAddress = null,
                        connectedName = null,
                        cscReady = false,
                        hrReady = false,
                        speedMps = null,
                        cadenceRpm = null,
                        heartRateBpm = null,
                    )
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (this@BleSensorManager.gatt !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                log("服务发现失败 status=$status")
                _state.update { it.copy(lastError = "连接成功但读取服务失败（status=$status）") }
                return
            }
            val csc = gatt.getService(CSC_SERVICE)?.getCharacteristic(CSC_MEASUREMENT)
            val hr = gatt.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)

            if (csc == null && hr == null) {
                // 连上了但没有标准服务：多半是连错了设备，或者手表没在广播
                val hint = if (SensorFilter.isAppleWatch(_state.value.connectedName)) {
                    "这台设备没有心率服务。Apple Watch 需要先在手表上开始「体能训练」，" +
                        "并在 iPhone 的 Watch App → 体能训练 → 打开「广播心率」"
                } else {
                    "这个设备没有提供标准心率/速度服务，换一个试试"
                }
                log("连接成功但没有可用服务：${_state.value.connectedName}")
                _state.update { it.copy(lastError = hint) }
                runCatching { gatt.disconnect() }
                return
            }

            if (csc != null) enableNotifications(gatt, csc)
            if (hr != null) enableNotifications(gatt, hr)
            _state.update {
                it.copy(cscReady = csc != null, hrReady = hr != null, lastError = null)
            }
            log("服务就绪 csc=${csc != null} hr=${hr != null}")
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
    private fun enableNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        runCatching {
            gatt.setCharacteristicNotification(characteristic, true)
            val descriptor = characteristic.getDescriptor(CCCD) ?: return@runCatching
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(descriptor)
            }
        }.onFailure { log("订阅失败 ${characteristic.uuid}: ${it.message}") }
    }

    private fun handleValue(uuid: UUID, value: ByteArray) {
        when (uuid) {
            CSC_MEASUREMENT -> {
                val sample = CscCalculator.onMeasurement(value, wheelCircumferenceM)
                if (sample.speedMps == null && sample.cadenceRpm == null) return
                _state.update {
                    it.copy(
                        speedMps = sample.speedMps ?: it.speedMps,
                        cadenceRpm = sample.cadenceRpm ?: it.cadenceRpm,
                        lastUpdateMs = System.currentTimeMillis(),
                    )
                }
            }

            HR_MEASUREMENT -> {
                val bpm = HeartRateParser.parse(value) ?: return
                _state.update {
                    it.copy(heartRateBpm = bpm, lastUpdateMs = System.currentTimeMillis())
                }
            }
        }
    }

    private fun log(message: String) = Log.i(TAG, message)

    companion object {
        private const val TAG = "BleSensor"
        private const val SCAN_TIMEOUT_MS = 15_000L
        private val CSC_SERVICE: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        private val CSC_MEASUREMENT: UUID = UUID.fromString("00002a5b-0000-1000-8000-00805f9b34fb")
        private val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        private val HR_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
