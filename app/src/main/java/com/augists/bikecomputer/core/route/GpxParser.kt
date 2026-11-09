package com.augists.bikecomputer.core.route

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * GPX 解析器。
 *
 * 用 DOM 而不是 XmlPullParser：GPX 文件通常只有几百 KB，
 * 一次读进内存完全没问题，而 DOM 能在 JVM 单元测试里跑，
 * 不需要 Android 运行时。
 *
 * 支持 <trkpt>（轨迹）和 <rtept>（路线）两种点。
 */
object GpxParser {

    fun parse(stream: InputStream): Route? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // 关掉外部实体，避免 XXE
            runCatching {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            runCatching {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            }
            runCatching {
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
        }
        val doc = factory.newDocumentBuilder().parse(stream)
        return fromDocument(doc)
    }

    fun parse(xml: String): Route? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val doc = factory.newDocumentBuilder()
            .parse(InputSource(StringReader(xml)))
        return fromDocument(doc)
    }

    fun parseBytes(bytes: ByteArray): Route? = parse(ByteArrayInputStream(bytes))

    private fun fromDocument(doc: org.w3c.dom.Document): Route? {
        val name = extractName(doc)

        val points = mutableListOf<RoutePoint>()
        val trkpts = doc.getElementsByTagName("trkpt")
        if (trkpts.length > 0) {
            for (i in 0 until trkpts.length) {
                toRoutePoint(trkpts.item(i) as? Element)?.let(points::add)
            }
        }
        if (points.size < 2) {
            val rtepts = doc.getElementsByTagName("rtept")
            for (i in 0 until rtepts.length) {
                toRoutePoint(rtepts.item(i) as? Element)?.let(points::add)
            }
        }
        if (points.size < 2) return null

        return Route(
            id = "route-${System.currentTimeMillis()}",
            name = name ?: "未命名路线",
            points = points,
        )
    }

    private fun extractName(doc: org.w3c.dom.Document): String? {
        // 优先 <trk><name>，其次 <rte><name>，最后 <metadata><name>
        for (tag in listOf("trk", "rte")) {
            val nodes = doc.getElementsByTagName(tag)
            if (nodes.length > 0) {
                val names = (nodes.item(0) as? Element)?.getElementsByTagName("name")
                if (names != null && names.length > 0) {
                    val text = names.item(0)?.textContent?.trim()
                    if (!text.isNullOrEmpty()) return text
                }
            }
        }
        val meta = doc.getElementsByTagName("metadata")
        if (meta.length > 0) {
            val names = (meta.item(0) as? Element)?.getElementsByTagName("name")
            if (names != null && names.length > 0) {
                val text = names.item(0)?.textContent?.trim()
                if (!text.isNullOrEmpty()) return text
            }
        }
        return null
    }

    private fun toRoutePoint(el: Element?): RoutePoint? {
        if (el == null) return null
        val lat = el.getAttribute("lat").toDoubleOrNull() ?: return null
        val lon = el.getAttribute("lon").toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null

        var elevation = Double.NaN
        val eleNodes = el.getElementsByTagName("ele")
        if (eleNodes.length > 0) {
            elevation = eleNodes.item(0).textContent?.trim()?.toDoubleOrNull() ?: Double.NaN
        }
        return RoutePoint(lat = lat, lon = lon, elevationM = elevation)
    }
}
