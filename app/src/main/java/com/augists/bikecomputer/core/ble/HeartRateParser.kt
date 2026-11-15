package com.augists.bikecomputer.core.ble

/**
 * 解析 BLE 心率服务（0x180D）的心率测量值（0x2A37）。
 *
 * 结构：flags(1B) + 心率值（flags bit0=0 时 1 字节，=1 时 2 字节）+ 可选字段。
 * 只关心心率本身，其它可选字段按 flags 跳过。
 */
object HeartRateParser {

    fun parse(value: ByteArray): Int? {
        if (value.size < 2) return null
        val flags = value[0].toInt() and 0xFF
        val isUInt16 = flags and 0x01 != 0
        val bpm = if (isUInt16) {
            if (value.size < 3) return null
            (value[1].toInt() and 0xFF) or ((value[2].toInt() and 0xFF) shl 8)
        } else {
            value[1].toInt() and 0xFF
        }
        // 0 或明显不可能的读数直接丢弃
        if (bpm <= 0 || bpm > 250) return null
        return bpm
    }
}
