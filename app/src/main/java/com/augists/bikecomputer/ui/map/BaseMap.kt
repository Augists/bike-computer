package com.augists.bikecomputer.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.map.TiandituStyle
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * 天地图底图。
 *
 * 用 MapLibre 渲染天地图的标准 WMTS 栅格瓦片，
 * 地图的样式、交互、离线策略都还在我们手里。
 */
@Composable
fun BaseMap(
    modifier: Modifier = Modifier,
    center: LatLng?,
    zoom: Double = 15.0,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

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
            val tk = BuildConfig.TIANDITU_TK
            if (TiandituStyle.hasKey(tk)) {
                map.setStyle(Style.Builder().fromJson(TiandituStyle.build(tk)))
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

    AndroidView(modifier = modifier, factory = { mapView })
}
