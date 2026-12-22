package com.augists.bikecomputer.core.map

/**
 * 天地图栅格瓦片样式。
 *
 * MapLibre 自渲染 + 天地图标准 WMTS 栅格瓦片：
 * - 矢量底图：`vec_w` 底图 + `cva_w` 中文注记
 * - 卫星影像：`img_w` 影像 + `cia_w` 影像中文注记（适合林道、越野、乡间小路辨识）
 *
 * 使用 t0~t7 多子域负载均衡提速；夜间模式下通过栅格压暗与降饱和避免刺眼。
 */
object TiandituStyle {

    private val HOSTS = (0..7).map { "t$it.tianditu.gov.cn" }

    fun build(
        tk: String,
        nightMode: Boolean = false,
        satellite: Boolean = false,
    ): String {
        val baseLayerSet = if (satellite) "img_w" else "vec_w"
        val baseLayer = if (satellite) "img" else "vec"
        val labelLayerSet = if (satellite) "cia_w" else "cva_w"
        val labelLayer = if (satellite) "cia" else "cva"

        val baseUrls = tileUrlsJson(baseLayerSet, baseLayer, tk)
        val labelUrls = tileUrlsJson(labelLayerSet, labelLayer, tk)
        val bgColor = if (nightMode || satellite) "#0E1216" else "#eef1f3"
        val basePaint = when {
            nightMode && satellite -> """
              "paint": {
                "raster-brightness-min": 0.0,
                "raster-brightness-max": 0.62,
                "raster-saturation": -0.25,
                "raster-contrast": 0.10
              }
            """.trimIndent()
            nightMode -> """
              "paint": {
                "raster-brightness-min": 0.0,
                "raster-brightness-max": 0.46,
                "raster-saturation": -0.45,
                "raster-contrast": 0.14
              }
            """.trimIndent()
            else -> """"paint": {}"""
        }
        val labelPaint = if (nightMode) {
            """
              "paint": {
                "raster-brightness-max": 0.78,
                "raster-saturation": -0.25
              }
            """.trimIndent()
        } else {
            """"paint": {}"""
        }
        return """
        {
          "version": 8,
          "sources": {
            "tdt_base": {
              "type": "raster",
              "tiles": [$baseUrls],
              "tileSize": 256,
              "minzoom": 1,
              "maxzoom": 18
            },
            "tdt_label": {
              "type": "raster",
              "tiles": [$labelUrls],
              "tileSize": 256,
              "minzoom": 1,
              "maxzoom": 18
            }
          },
          "layers": [
            { "id": "bg", "type": "background", "paint": { "background-color": "$bgColor" } },
            { "id": "tdt_base", "type": "raster", "source": "tdt_base", $basePaint },
            { "id": "tdt_label", "type": "raster", "source": "tdt_label", $labelPaint }
          ]
        }
        """.trimIndent()
    }

    private fun tileUrlsJson(layerSet: String, layer: String, tk: String): String =
        HOSTS.joinToString(",") { host -> "\"${tileUrl(host, layerSet, layer, tk)}\"" }

    private fun tileUrl(host: String, layerSet: String, layer: String, tk: String): String =
        "https://$host/$layerSet/wmts" +
            "?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0" +
            "&LAYER=$layer&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles" +
            "&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&tk=$tk"

    fun hasKey(tk: String): Boolean = tk.isNotBlank()
}
