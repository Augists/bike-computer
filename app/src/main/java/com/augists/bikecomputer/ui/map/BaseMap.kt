package com.augists.bikecomputer.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.trackSegmentRanges
import com.augists.bikecomputer.core.map.TiandituStyle
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

/**
 * 天地图底图 + 轨迹叠加。
 *
 * 用 MapLibre 渲染天地图的标准 WMTS 栅格瓦片，
 * 叠加层用 GeoJSON 字符串直接喂给 MapLibre，不额外引 geojson 依赖。
 */
@Composable
fun BaseMap(
    modifier: Modifier = Modifier,
    center: LatLng?,
    zoom: Double = 16.0,
    route: List<Pair<Double, Double>> = emptyList(),
    track: List<Pair<Double, Double>> = emptyList(),
    trackSegmentStarts: List<Int> = emptyList(),
    interactive: Boolean = true,
    fitTrack: Boolean = false,
    position: LatLng? = center,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

    var style by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { mapView.onStop() }
            runCatching { mapView.onDestroy() }
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            map.uiSettings.setAllGesturesEnabled(interactive)
            val tk = BuildConfig.TIANDITU_TK
            if (!TiandituStyle.hasKey(tk)) return@getMapAsync
            map.setStyle(Style.Builder().fromJson(TiandituStyle.build(tk))) { loaded ->
                loaded.addSource(GeoJsonSource(SOURCE_ROUTE, EMPTY))
                loaded.addLayer(
                    LineLayer(LAYER_ROUTE, SOURCE_ROUTE).withProperties(
                        PropertyFactory.lineColor("#FFFFFF"),
                        PropertyFactory.lineWidth(6f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                loaded.addSource(GeoJsonSource(SOURCE_TRACK, EMPTY))
                loaded.addLayer(
                    LineLayer(LAYER_TRACK, SOURCE_TRACK).withProperties(
                        PropertyFactory.lineColor("#00E5FF"),
                        PropertyFactory.lineWidth(4f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                loaded.addSource(GeoJsonSource(SOURCE_POSITION, EMPTY))
                loaded.addLayer(
                    CircleLayer(LAYER_POSITION, SOURCE_POSITION).withProperties(
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleColor("#1E88E5"),
                        PropertyFactory.circleStrokeWidth(2.5f),
                        PropertyFactory.circleStrokeColor("#FFFFFF"),
                    ),
                )
                style = loaded
            }
        }
    }

    LaunchedEffect(center) {
        val target = center ?: return@LaunchedEffect
        mapView.getMapAsync { map ->
            runCatching {
                map.cameraPosition = CameraPosition.Builder().target(target).zoom(zoom).build()
            }
        }
    }

    LaunchedEffect(style, route) {
        val loaded = style ?: return@LaunchedEffect
        loaded.getSourceAs<GeoJsonSource>(SOURCE_ROUTE)?.setGeoJson(lineGeoJson(route))
    }

    LaunchedEffect(style, track, trackSegmentStarts) {
        val loaded = style ?: return@LaunchedEffect
        loaded.getSourceAs<GeoJsonSource>(SOURCE_TRACK)?.setGeoJson(trackGeoJson(track, trackSegmentStarts))
    }

    LaunchedEffect(style, track, fitTrack) {
        if (style == null || !fitTrack || track.isEmpty()) return@LaunchedEffect
        mapView.doOnLayout {
            mapView.getMapAsync { map ->
                val first = track.first()
                val camera = if (track.all { it == first }) {
                    CameraUpdateFactory.newLatLngZoom(LatLng(first.first, first.second), zoom)
                } else {
                    val bounds = LatLngBounds.Builder()
                        .includes(track.map { (lat, lon) -> LatLng(lat, lon) })
                        .build()
                    val padding = (20 * context.resources.displayMetrics.density).toInt()
                    CameraUpdateFactory.newLatLngBounds(bounds, padding)
                }
                map.moveCamera(camera)
            }
        }
    }

    LaunchedEffect(style, position) {
        val loaded = style ?: return@LaunchedEffect
        loaded.getSourceAs<GeoJsonSource>(SOURCE_POSITION)?.setGeoJson(pointGeoJson(position))
    }

    AndroidView(modifier = modifier, factory = { mapView })
}

private const val SOURCE_ROUTE = "route"
private const val SOURCE_TRACK = "track"
private const val SOURCE_POSITION = "position"
private const val LAYER_ROUTE = "route-line"
private const val LAYER_TRACK = "track-line"
private const val LAYER_POSITION = "position-dot"
private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

private fun lineGeoJson(points: List<Pair<Double, Double>>): String {
    if (points.size < 2) return EMPTY
    val coords = points.joinToString(",") { (lat, lon) -> "[$lon,$lat]" }
    return """{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[$coords]}}"""
}

private fun trackGeoJson(points: List<Pair<Double, Double>>, segmentStarts: List<Int>): String {
    if (segmentStarts.isEmpty()) return lineGeoJson(points)
    val segments = trackSegmentRanges(points.size, segmentStarts).filter { it.last > it.first }
    if (segments.isEmpty()) return EMPTY
    val lines = segments.joinToString(",") { segment ->
        points.subList(segment.first, segment.last + 1).joinToString(",", "[", "]") { (lat, lon) ->
            "[$lon,$lat]"
        }
    }
    return """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[$lines]}}"""
}

private fun pointGeoJson(point: LatLng?): String {
    if (point == null) return EMPTY
    return """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${point.longitude},${point.latitude}]}}"""
}
