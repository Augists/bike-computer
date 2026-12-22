package com.augists.bikecomputer.ui.map

import android.annotation.SuppressLint
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.augists.bikecomputer.ui.theme.BikeTheme
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

/**
 * 地图相机控制器：提供放大、缩小、回到当前位置、路线/轨迹全景缩放等主动控制能力。
 */
@Stable
class MapCameraController {
    internal var mapView: MapView? = null
    internal var density: Float = 2f

    fun zoomBy(delta: Double) {
        val view = mapView ?: return
        view.getMapAsync { map ->
            val current = map.cameraPosition
            val targetZoom = (current.zoom + delta).coerceIn(3.0, 19.0)
            map.animateCamera(CameraUpdateFactory.zoomTo(targetZoom), 220)
        }
    }

    fun moveTo(target: LatLng, zoom: Double? = null, animate: Boolean = true) {
        val view = mapView ?: return
        view.getMapAsync { map ->
            val targetZoom = zoom ?: map.cameraPosition.zoom.coerceAtLeast(15.0)
            val update = CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(target).zoom(targetZoom).build(),
            )
            if (animate) map.animateCamera(update, 260) else map.moveCamera(update)
        }
    }

    fun fitBounds(points: List<Pair<Double, Double>>, fallbackZoom: Double = 15.0, animate: Boolean = true) {
        if (points.isEmpty()) return
        val view = mapView ?: return
        view.doOnLayout {
            view.getMapAsync { map ->
                val first = points.first()
                val update = if (points.all { it == first }) {
                    CameraUpdateFactory.newLatLngZoom(LatLng(first.first, first.second), fallbackZoom)
                } else {
                    val bounds = LatLngBounds.Builder()
                        .includes(points.map { (lat, lon) -> LatLng(lat, lon) })
                        .build()
                    val pad = (36 * density).toInt()
                    CameraUpdateFactory.newLatLngBounds(bounds, pad)
                }
                if (animate) map.animateCamera(update, 280) else map.moveCamera(update)
            }
        }
    }
}

@Composable
fun rememberMapCameraController(): MapCameraController = remember { MapCameraController() }

/**
 * 天地图底图 + 路线/轨迹叠加 + 起终点标记。
 *
 * - 支持日/夜模式自动联动：夜间模式压低栅格瓦片亮度与饱和度，轨迹改用护眼琥珀橙，
 *   双层描边保证在任意底图上清晰锐利。
 * - 支持自由拖动、双指缩放、手势拖动后自动解除跟随，并向父容器独占触摸事件。
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun BaseMap(
    modifier: Modifier = Modifier,
    center: LatLng?,
    zoom: Double = 16.0,
    route: List<Pair<Double, Double>> = emptyList(),
    track: List<Pair<Double, Double>> = emptyList(),
    trackSegmentStarts: List<Int> = emptyList(),
    interactive: Boolean = true,
    followCenter: Boolean = true,
    fitTrack: Boolean = false,
    fitRoute: Boolean = false,
    position: LatLng? = center,
    satellite: Boolean = false,
    controller: MapCameraController? = null,
    onUserGesture: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isNight = BikeTheme.colors.isNight
    val currentOnUserGesture by rememberUpdatedState(onUserGesture)

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

    var style by remember { mutableStateOf<Style?>(null) }
    var initialCentered by remember { mutableStateOf(false) }

    DisposableEffect(controller, mapView) {
        controller?.mapView = mapView
        controller?.density = context.resources.displayMetrics.density
        onDispose {
            if (controller?.mapView === mapView) controller.mapView = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        var started = false
        var resumed = false
        var destroyed = false

        fun stop() {
            if (resumed) {
                resumed = false
                mapView.onPause()
            }
            if (started) {
                started = false
                mapView.onStop()
            }
        }

        fun destroy() {
            if (destroyed) return
            stop()
            destroyed = true
            mapView.onDestroy()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { mapView.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { mapView.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { mapView.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> stop()
                Lifecycle.Event.ON_DESTROY -> destroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            destroy()
        }
    }

    DisposableEffect(mapView) {
        var mapWithListener: MapLibreMap? = null
        var disposed = false
        val listener = MapLibreMap.OnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) currentOnUserGesture()
        }
        mapView.getMapAsync { map ->
            if (!disposed) {
                mapWithListener = map
                map.addOnCameraMoveStartedListener(listener)
            }
        }
        onDispose {
            disposed = true
            mapWithListener?.removeOnCameraMoveStartedListener(listener)
        }
    }

    LaunchedEffect(interactive) {
        if (interactive) {
            mapView.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN ->
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        } else {
            mapView.setOnTouchListener(null)
        }
        mapView.getMapAsync { map ->
            map.uiSettings.setAllGesturesEnabled(interactive)
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
        }
    }

    // 监听日/夜模式与矢量/卫星底图切换并重建样式，确保底图压暗与轨迹/路线配色实时同步
    LaunchedEffect(isNight, satellite) {
        style = null
        val routeColor = if (isNight) "#56A8FF" else "#0A58FF"
        val trackColor = if (isNight) "#FF9500" else "#FF4D00"
        val casingColor = if (isNight) "#0A0C0E" else "#FFFFFF"
        val startColor = if (isNight) "#34D399" else "#0F9D58"
        val endColor = if (isNight) "#FF5C63" else "#111315"

        mapView.getMapAsync { map ->
            val tk = BuildConfig.TIANDITU_TK
            if (!TiandituStyle.hasKey(tk)) return@getMapAsync
            map.setStyle(
                Style.Builder().fromJson(TiandituStyle.build(tk, nightMode = isNight, satellite = satellite)),
            ) { loaded ->
                // 路线层（外描边 + 主色线）
                loaded.addSource(GeoJsonSource(SOURCE_ROUTE, EMPTY))
                loaded.addLayer(
                    LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE).withProperties(
                        PropertyFactory.lineColor(casingColor),
                        PropertyFactory.lineWidth(8.5f),
                        PropertyFactory.lineOpacity(0.85f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                loaded.addLayer(
                    LineLayer(LAYER_ROUTE, SOURCE_ROUTE).withProperties(
                        PropertyFactory.lineColor(routeColor),
                        PropertyFactory.lineWidth(5.5f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                // 实时/历史轨迹层（外描边 + 主色线）
                loaded.addSource(GeoJsonSource(SOURCE_TRACK, EMPTY))
                loaded.addLayer(
                    LineLayer(LAYER_TRACK_CASING, SOURCE_TRACK).withProperties(
                        PropertyFactory.lineColor(casingColor),
                        PropertyFactory.lineWidth(8.5f),
                        PropertyFactory.lineOpacity(0.90f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                loaded.addLayer(
                    LineLayer(LAYER_TRACK, SOURCE_TRACK).withProperties(
                        PropertyFactory.lineColor(trackColor),
                        PropertyFactory.lineWidth(5.5f),
                        PropertyFactory.lineCap("round"),
                        PropertyFactory.lineJoin("round"),
                    ),
                )
                // 起点（绿点）与终点（碳墨/珊瑚红点）标记层
                loaded.addSource(GeoJsonSource(SOURCE_START, EMPTY))
                loaded.addLayer(
                    CircleLayer(LAYER_START, SOURCE_START).withProperties(
                        PropertyFactory.circleRadius(6.5f),
                        PropertyFactory.circleColor(startColor),
                        PropertyFactory.circleStrokeWidth(2.5f),
                        PropertyFactory.circleStrokeColor(casingColor),
                    ),
                )
                loaded.addSource(GeoJsonSource(SOURCE_END, EMPTY))
                loaded.addLayer(
                    CircleLayer(LAYER_END, SOURCE_END).withProperties(
                        PropertyFactory.circleRadius(6.5f),
                        PropertyFactory.circleColor(endColor),
                        PropertyFactory.circleStrokeWidth(2.5f),
                        PropertyFactory.circleStrokeColor(casingColor),
                    ),
                )
                // 当前定位 / 回看游标点
                loaded.addSource(GeoJsonSource(SOURCE_POSITION, EMPTY))
                loaded.addLayer(
                    CircleLayer(LAYER_POSITION, SOURCE_POSITION).withProperties(
                        PropertyFactory.circleRadius(8.5f),
                        PropertyFactory.circleColor(trackColor),
                        PropertyFactory.circleStrokeWidth(3f),
                        PropertyFactory.circleStrokeColor("#FFFFFF"),
                    ),
                )
                style = loaded
            }
        }
    }

    LaunchedEffect(center, followCenter) {
        val target = center ?: return@LaunchedEffect
        if (!followCenter && initialCentered) return@LaunchedEffect
        mapView.getMapAsync { map ->
            runCatching {
                val targetZoom = if (!initialCentered) zoom else map.cameraPosition.zoom.coerceAtLeast(12.0)
                map.cameraPosition = CameraPosition.Builder().target(target).zoom(targetZoom).build()
                initialCentered = true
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

    // 起终点优先标在规划路线上；无规划路线时标在历史轨迹上（骑行实时定位中只有一条轨迹且在动，标起点即可）
    LaunchedEffect(style, route, track) {
        val loaded = style ?: return@LaunchedEffect
        val anchorPoints = when {
            route.size >= 2 -> route
            track.size >= 2 -> track
            else -> emptyList()
        }
        val startLatLng = anchorPoints.firstOrNull()?.let { LatLng(it.first, it.second) }
        val endLatLng = anchorPoints.lastOrNull()?.let { LatLng(it.first, it.second) }
        loaded.getSourceAs<GeoJsonSource>(SOURCE_START)?.setGeoJson(pointGeoJson(startLatLng))
        loaded.getSourceAs<GeoJsonSource>(SOURCE_END)?.setGeoJson(pointGeoJson(endLatLng))
    }

    LaunchedEffect(style, track, fitTrack) {
        if (style == null || !fitTrack || track.isEmpty()) return@LaunchedEffect
        fitCamera(mapView, track, zoom, context.resources.displayMetrics.density)
    }

    LaunchedEffect(style, route, fitRoute) {
        if (style == null || !fitRoute || route.isEmpty()) return@LaunchedEffect
        fitCamera(mapView, route, zoom, context.resources.displayMetrics.density)
    }

    LaunchedEffect(style, position) {
        val loaded = style ?: return@LaunchedEffect
        loaded.getSourceAs<GeoJsonSource>(SOURCE_POSITION)?.setGeoJson(pointGeoJson(position))
    }

    AndroidView(modifier = modifier, factory = { mapView })
}

private fun fitCamera(
    mapView: MapView,
    points: List<Pair<Double, Double>>,
    fallbackZoom: Double,
    density: Float,
) {
    mapView.doOnLayout {
        mapView.getMapAsync { map ->
            val first = points.first()
            val camera = if (points.all { it == first }) {
                CameraUpdateFactory.newLatLngZoom(LatLng(first.first, first.second), fallbackZoom)
            } else {
                val bounds = LatLngBounds.Builder()
                    .includes(points.map { (lat, lon) -> LatLng(lat, lon) })
                    .build()
                val padding = (36 * density).toInt()
                CameraUpdateFactory.newLatLngBounds(bounds, padding)
            }
            map.moveCamera(camera)
        }
    }
}

private const val SOURCE_ROUTE = "route"
private const val SOURCE_TRACK = "track"
private const val SOURCE_START = "start-pt"
private const val SOURCE_END = "end-pt"
private const val SOURCE_POSITION = "position"
private const val LAYER_ROUTE_CASING = "route-casing"
private const val LAYER_ROUTE = "route-line"
private const val LAYER_TRACK_CASING = "track-casing"
private const val LAYER_TRACK = "track-line"
private const val LAYER_START = "start-dot"
private const val LAYER_END = "end-dot"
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
