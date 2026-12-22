package com.augists.bikecomputer.core.location

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * 封装 Android 硬件气压计（TYPE_PRESSURE），无气压计机型自动静默降级。
 */
class AndroidBarometerSource(context: Context) {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val pressureSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)

    val isAvailable: Boolean get() = pressureSensor != null

    private var listening = false
    private var onReading: ((Double) -> Unit)? = null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val hpa = event.values.firstOrNull()?.toDouble() ?: return
            onReading?.invoke(hpa)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start(onPressureHpa: (Double) -> Unit) {
        val sensor = pressureSensor ?: return
        onReading = onPressureHpa
        if (listening) return
        listening = runCatching {
            sensorManager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL) ?: false
        }.getOrDefault(false)
    }

    fun stop() {
        if (!listening) return
        runCatching { sensorManager?.unregisterListener(listener) }
        listening = false
        onReading = null
    }
}
