package com.augists.bikecomputer.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BikeProfileTest {

    @Test
    fun `多车档案编解码往返一致且支持异常值兜底`() {
        val list = listOf(
            BikeProfile("b1", "爬坡车|轻量化", "700×25c", 2.096),
            BikeProfile("b2", "折叠车", "20×1.5", 1.590),
        )
        val encoded = BikeProfile.encode(list)
        val decoded = BikeProfile.decode(encoded)

        assertEquals(2, decoded.size)
        assertEquals("爬坡车 轻量化", decoded[0].name)
        assertEquals(2096, decoded[0].wheelMm)
        assertEquals(1590, decoded[1].wheelMm)
        assertEquals(BikeProfile.DEFAULTS, BikeProfile.decode(null))
        assertEquals(BikeProfile.DEFAULTS, BikeProfile.decode("broken|line"))
    }
}
