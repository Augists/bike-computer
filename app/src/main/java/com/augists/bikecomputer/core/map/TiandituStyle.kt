package com.augists.bikecomputer.core.map

/**
 * 天地图栅格瓦片样式。
 *
 * MapLibre 自渲染 + 天地图标准 WMTS 栅格瓦片：
 * vec_w 是底图，cva_w 是中文注记层，两层叠加才有文字标注。
 * 夜间模式下通过栅格亮度压低与降饱和，避免夜骑看图时强白底刺眼。
 */
object TiandituStyle {

    private const val HOST = "t0.tianditu.gov.cn"

    fun build(tk: String, nightMode: Boolean = false): String {
        val vec = tileUrl("vec_w", "vec", tk)
        val cva = tileUrl("cva_w", "cva", tk)
        val bgColor = if (nightMode) "#0E1216" else "#eef1f3"
        val vecPaint = if (nightMode) {
            """
              "paint": {
                "raster-brightness-min": 0.0,
                "raster-brightness-max": 0.46,
                "raster-saturation": -0.45,
                "raster-contrast": 0.14
              }
            """.trimIndent()
        } else {
            """"paint": {}"""
        }
        val cvaPaint = if (nightMode) {
            """
              "paint": {
                "raster-brightness-max": 0.72,
                "raster-saturation": -0.30
              }
            """.trimIndent()
        } else {
            """"paint": {}"""
        }
        return """
        {
          "version": 8,
          "sources": {
            "tdt_vec": {
              "type": "raster",
              "tiles": ["$vec"],
              "tileSize": 256,
              "minzoom": 1,
              "maxzoom": 18
            },
            "tdt_cva": {
              "type": "raster",
              "tiles": ["$cva"],
              "tileSize": 256,
              "minzoom": 1,
              "maxzoom": 18
            }
          },
          "layers": [
            { "id": "bg", "type": "background", "paint": { "background-color": "$bgColor" } },
            { "id": "tdt_vec", "type": "raster", "source": "tdt_vec", $vecPaint },
            { "id": "tdt_cva", "type": "raster", "source": "tdt_cva", $cvaPaint }
          ]
        }
        """.trimIndent()
    }

    private fun tileUrl(layerSet: String, layer: String, tk: String): String =
        "https://$HOST/$layerSet/wmts" +
            "?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0" +
            "&LAYER=$layer&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles" +
            "&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&tk=$tk"

    fun hasKey(tk: String): Boolean = tk.isNotBlank()
}
