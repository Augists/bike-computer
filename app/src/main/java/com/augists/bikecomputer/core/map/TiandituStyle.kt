package com.augists.bikecomputer.core.map

/**
 * 天地图栅格瓦片样式。
 *
 * MapLibre 自渲染 + 天地图标准 WMTS 栅格瓦片：
 * vec_w 是底图，cva_w 是中文注记层，两层叠加才有文字标注。
 *
 * 不用天地图自家 Android SDK 的原因：那套是闭源的，
 * 渲染、交互、离线都不可控；标准瓦片协议则完全自由。
 */
object TiandituStyle {

    private const val HOST = "t0.tianditu.gov.cn"

    fun build(tk: String): String {
        val vec = tileUrl("vec_w", "vec", tk)
        val cva = tileUrl("cva_w", "cva", tk)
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
            { "id": "bg", "type": "background", "paint": { "background-color": "#eef1f3" } },
            { "id": "tdt_vec", "type": "raster", "source": "tdt_vec" },
            { "id": "tdt_cva", "type": "raster", "source": "tdt_cva" }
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
