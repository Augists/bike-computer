package com.augists.bikecomputer.core.nav

import java.util.Locale

/**
 * 常用目的地收藏与最近搜索词的轻量编解码（纯 DataStore 存储，零数据库迁移、零 JSON 依赖）。
 */
data class SavedPlace(
    val id: String,
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
) {
    fun matches(other: SavedPlace): Boolean =
        (id.isNotBlank() && id == other.id) ||
            (name == other.name && kotlin.math.abs(lat - other.lat) < 0.0002 &&
                kotlin.math.abs(lon - other.lon) < 0.0002)
}

object NavPrefsCodec {

    fun encodePlaces(places: List<SavedPlace>): String =
        places.take(10).joinToString("\n") { p ->
            listOf(
                clean(p.id),
                clean(p.name),
                clean(p.address),
                String.format(Locale.US, "%.6f", p.lat),
                String.format(Locale.US, "%.6f", p.lon),
            ).joinToString("|")
        }

    fun decodePlaces(raw: String?): List<SavedPlace> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 5) return@mapNotNull null
                val lat = parts[3].toDoubleOrNull() ?: return@mapNotNull null
                val lon = parts[4].toDoubleOrNull() ?: return@mapNotNull null
                SavedPlace(
                    id = parts[0].ifBlank { "${parts[1]}_${lat}_$lon" },
                    name = parts[1].ifBlank { return@mapNotNull null },
                    address = parts[2],
                    lat = lat,
                    lon = lon,
                )
            }
            .toList()
    }

    fun encodeSearches(items: List<String>): String =
        items.map { clean(it) }.filter { it.isNotEmpty() }.distinct().take(8).joinToString("\n")

    fun decodeSearches(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8).toList()
    }

    private fun clean(s: String): String =
        s.replace("|", " ").replace("\n", " ").replace("\r", " ").trim()
}
