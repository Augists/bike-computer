package com.augists.bikecomputer.core.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TiandituStyleTest {

    @Test
    fun `矢量底图与卫星影像使用对应图层并包含 t0 到 t7 多子节点`() {
        val vecJson = TiandituStyle.build("test-tk", nightMode = false, satellite = false)
        assertTrue(vecJson.contains("vec_w/wmts"))
        assertTrue(vecJson.contains("cva_w/wmts"))
        assertTrue(vecJson.contains("t0.tianditu.gov.cn"))
        assertTrue(vecJson.contains("t7.tianditu.gov.cn"))

        val satJson = TiandituStyle.build("test-tk", nightMode = true, satellite = true)
        assertTrue(satJson.contains("img_w/wmts"))
        assertTrue(satJson.contains("cia_w/wmts"))
        assertTrue(satJson.contains("raster-brightness-max"))
        assertFalse(satJson.contains("vec_w/wmts"))
    }
}
