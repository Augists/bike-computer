package com.augists.bikecomputer.core.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class NavPrefsCodecTest {

    @Test
    fun `同名同纬度但经度不同的收藏互不影响`() {
        val a = SavedPlace("", "便利店", "", 31.0, 120.0)
        assertEquals(false, a.matches(a.copy(lon = 121.0)))
        assertEquals(true, a.matches(a.copy(lon = 120.00001)))
    }

    @Test
    fun `收藏地点与最近搜索编解码保持顺序并去重截断`() {
        val places = listOf(
            SavedPlace("p1", "元荡湖|慢行桥", "青浦区", 31.081234, 120.901234),
            SavedPlace("p2", "世纪公园", "浦东新区", 31.215678, 121.551234),
        )
        val decodedPlaces = NavPrefsCodec.decodePlaces(NavPrefsCodec.encodePlaces(places))
        assertEquals(2, decodedPlaces.size)
        assertEquals("元荡湖 慢行桥", decodedPlaces[0].name)
        assertEquals(31.081234, decodedPlaces[0].lat, 0.00001)

        val searches = (1..12).map { "地点$it" } + listOf("地点1", "地点2")
        val decodedSearches = NavPrefsCodec.decodeSearches(NavPrefsCodec.encodeSearches(searches))
        assertEquals(8, decodedSearches.size)
        assertEquals("地点1", decodedSearches.first())
    }
}
