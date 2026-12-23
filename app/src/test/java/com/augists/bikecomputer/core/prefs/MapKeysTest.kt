package com.augists.bikecomputer.core.prefs

import org.junit.Assert.*
import org.junit.Test

class MapKeysTest {
    @Test fun validateInputBeforeUsingInTileStyleOrUrl() {
        assertTrue(MapKeys.accepts(""))
        assertTrue(MapKeys.accepts("Sample-123_4"))
        assertFalse(MapKeys.accepts("tk=SampleToken"))
        assertFalse(MapKeys.accepts("12345678&x=1"))
        assertFalse(MapKeys.accepts("abcd\"efgh"))
    }

    @Test fun distinguishNetworkQuotaAndInvalidKeys() {
        assertEquals("连接成功", MapKeys.result(200, "10000", false))
        assertEquals("连接成功", MapKeys.result(200, "", true))
        assertTrue(MapKeys.result(200, "10003", false).contains("限"))
        assertTrue(MapKeys.result(200, "10001", false).contains("无效"))
        assertTrue(MapKeys.result(503, "", false).contains("HTTP"))
        assertNotEquals("连接成功", MapKeys.result(200, "", false))
    }
}
