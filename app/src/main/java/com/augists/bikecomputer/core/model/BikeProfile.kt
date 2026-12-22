package com.augists.bikecomputer.core.model

import java.util.Locale

/**
 * 单车档案（多车管理）：保存车型名称、胎宽标签与精确车轮周长（米），
 * 切换当前车辆时自动同步至 BLE 轮速计，无需每次手动重选轮径。
 */
data class BikeProfile(
    val id: String,
    val name: String,
    val tireLabel: String,
    val wheelCircumferenceM: Double,
) {
    val wheelMm: Int get() = (wheelCircumferenceM * 1000.0).toInt()

    companion object {
        val DEFAULTS: List<BikeProfile> = listOf(
            BikeProfile("road", "公路车", "700×25c", 2.096),
            BikeProfile("gravel", "瓜车 / 通勤", "700×38c", 2.180),
            BikeProfile("mtb", "山地车", "29×2.25", 2.310),
        )

        fun encode(bikes: List<BikeProfile>): String =
            bikes.ifEmpty { DEFAULTS }.joinToString("\n") { bike ->
                listOf(
                    sanitize(bike.id),
                    sanitize(bike.name),
                    sanitize(bike.tireLabel),
                    String.format(Locale.US, "%.4f", bike.wheelCircumferenceM.coerceIn(1.0, 3.0)),
                ).joinToString("|")
            }

        fun decode(raw: String?): List<BikeProfile> {
            if (raw.isNullOrBlank()) return DEFAULTS
            val parsed = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { line ->
                    val parts = line.split("|")
                    if (parts.size < 4) return@mapNotNull null
                    val circ = parts[3].toDoubleOrNull()?.coerceIn(1.0, 3.0) ?: return@mapNotNull null
                    BikeProfile(
                        id = parts[0].ifBlank { "bike_${line.hashCode()}" },
                        name = parts[1].ifBlank { "我的单车" },
                        tireLabel = parts[2].ifBlank { "${(circ * 1000).toInt()}mm" },
                        wheelCircumferenceM = circ,
                    )
                }
                .toList()
            return parsed.ifEmpty { DEFAULTS }
        }

        private fun sanitize(s: String): String =
            s.replace("|", " ").replace("\n", " ").replace("\r", " ").trim()
    }
}
