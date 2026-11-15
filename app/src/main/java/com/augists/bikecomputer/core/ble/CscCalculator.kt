package com.augists.bikecomputer.core.ble

/**
 * 解析 BLE 骑行速度/踏频服务（CSC，0x1816）的测量值。
 *
 * 设备上报的是"累计圈数 + 最后一次事件时间"，速度/踏频必须由两次上报的差值算出来，
 * 所以这里保留上一帧的状态，并且要处理计数器回绕：
 *  - 轮圈数（UINT32）几乎不会回绕，但时间戳（UINT16，1/1024 秒）每 64 秒回绕一次
 *  - 踏频圈数（UINT16）会回绕
 */
object CscCalculator {

    /** 一次解析结果。 */
    data class Sample(
        val speedMps: Double? = null,
        val cadenceRpm: Int? = null,
    )

    private data class Frame(
        val wheelRevs: Long?,
        val wheelEventTime: Int?,
        val crankRevs: Int?,
        val crankEventTime: Int?,
    )

    private var lastFrame: Frame? = null

    /** 断开/换传感器时清掉历史，避免用上一次的数据算出离谱速度 */
    @Synchronized
    fun reset() {
        lastFrame = null
    }

    @Synchronized
    fun onMeasurement(value: ByteArray, wheelCircumferenceM: Double): Sample {
        val frame = parseFrame(value) ?: return Sample()
        val previous = lastFrame
        lastFrame = frame
        if (previous == null) return Sample()

        var speed: Double? = null
        var cadence: Int? = null

        val fr = frame.wheelRevs
        val ft = frame.wheelEventTime
        val pr = previous.wheelRevs
        val pt = previous.wheelEventTime
        if (fr != null && ft != null && pr != null && pt != null) {
            val dRevs = (fr - pr) and 0xFFFFFFFFL
            if (dRevs in 1..MAX_WHEEL_REVS_PER_FRAME) {
                val dSeconds = ((ft - pt) and 0xFFFF) / 1024.0
                if (dSeconds in MIN_INTERVAL_SEC..MAX_INTERVAL_SEC) {
                    speed = dRevs * wheelCircumferenceM / dSeconds
                }
            }
        }

        val cr = frame.crankRevs
        val ct = frame.crankEventTime
        val pcr = previous.crankRevs
        val pct = previous.crankEventTime
        if (cr != null && ct != null && pcr != null && pct != null) {
            val dRevs = (cr - pcr) and 0xFFFF
            if (dRevs in 1..MAX_CRANK_REVS_PER_FRAME) {
                val dSeconds = ((ct - pct) and 0xFFFF) / 1024.0
                if (dSeconds in MIN_INTERVAL_SEC..MAX_INTERVAL_SEC) {
                    cadence = Math.round(dRevs * 60.0 / dSeconds).toInt().coerceIn(0, 255)
                }
            }
        }

        return Sample(speedMps = speed, cadenceRpm = cadence)
    }

    private fun parseFrame(value: ByteArray): Frame? {
        if (value.isEmpty()) return null
        val flags = value[0].toInt() and 0xFF
        val wheelPresent = flags and 0x01 != 0
        val crankPresent = flags and 0x02 != 0
        var offset = 1

        var wheelRevs: Long? = null
        var wheelTime: Int? = null
        if (wheelPresent) {
            if (value.size < offset + 6) return null
            wheelRevs = readUInt32(value, offset)
            wheelTime = readUInt16(value, offset + 4)
            offset += 6
        }

        var crankRevs: Int? = null
        var crankTime: Int? = null
        if (crankPresent) {
            if (value.size < offset + 4) return null
            crankRevs = readUInt16(value, offset)
            crankTime = readUInt16(value, offset + 2)
        }

        return Frame(wheelRevs, wheelTime, crankRevs, crankTime)
    }

    private fun readUInt16(value: ByteArray, offset: Int): Int =
        (value[offset].toInt() and 0xFF) or ((value[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32(value: ByteArray, offset: Int): Long =
        (value[offset].toLong() and 0xFF) or
            ((value[offset + 1].toLong() and 0xFF) shl 8) or
            ((value[offset + 2].toLong() and 0xFF) shl 16) or
            ((value[offset + 3].toLong() and 0xFF) shl 24)

    /** 700x25c 默认周长，可在设置里改 */
    const val DEFAULT_WHEEL_CIRCUMFERENCE_M = 2.096

    private const val MAX_WHEEL_REVS_PER_FRAME = 100L
    private const val MAX_CRANK_REVS_PER_FRAME = 60
    private const val MIN_INTERVAL_SEC = 0.05
    private const val MAX_INTERVAL_SEC = 10.0
}
