package com.augists.bikecomputer.ui.nav

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.map.TiandituStyle
import com.augists.bikecomputer.core.route.RouteCodec
import com.augists.bikecomputer.core.route.RoutePoint
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.map.BaseMap
import com.augists.bikecomputer.ui.map.MapControlStack
import com.augists.bikecomputer.ui.map.rememberMapCameraController
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import kotlin.math.cos
import kotlin.math.min

/** 路线预览：规划完先看一眼距离和走向，确认了再开始骑。 */
@Composable
fun RoutePreviewScreen(
    routeId: String,
    imperial: Boolean = false,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val scope = rememberCoroutineScope()
    val routes by dao.observeRoutes().collectAsStateWithLifecycle(initialValue = null)
    val route = routes?.firstOrNull { it.id == routeId }

    val points: List<RoutePoint> = remember(route?.id) {
        route?.let { runCatching { RouteCodec.decode(it.pointsBlob) }.getOrNull() } ?: emptyList()
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(title = "路线预览", onBack = onBack)

        if (routes == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            return@Column
        }
        if (route == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("路线不存在", color = c.textSecondary)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(text = route.name, color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${Formatters.distance(route.totalDistanceM, imperial)} ${Formatters.distanceUnit(imperial)}  ·  " +
                    "爬升 ${Formatters.elevation(route.totalAscentM, imperial)} ${Formatters.elevationUnit(imperial)}",
                style = LabelStyle.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"),
                color = c.accent,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))

            val mapShape = RoundedCornerShape(14.dp)
            val routeCoords = remember(points) { points.map { it.lat to it.lon } }
            val camera = rememberMapCameraController()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(mapShape)
                    .background(c.surfaceSubtle)
                    .border(1.5.dp, c.borderStrong, mapShape),
            ) {
                if (TiandituStyle.hasKey(BuildConfig.TIANDITU_TK) && routeCoords.size > 1) {
                    BaseMap(
                        modifier = Modifier.fillMaxSize(),
                        center = null,
                        zoom = 14.0,
                        route = routeCoords,
                        position = LatLng(points.first().lat, points.first().lon),
                        interactive = true,
                        followCenter = false,
                        fitRoute = true,
                        controller = camera,
                    )
                    MapControlStack(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        onZoomIn = { camera.zoomBy(1.2) },
                        onZoomOut = { camera.zoomBy(-1.2) },
                        showFitRoute = true,
                        onFitRoute = { camera.fitBounds(routeCoords) },
                    )
                } else if (points.size > 1) {
                    RouteSketch(points = points, modifier = Modifier.fillMaxSize().padding(20.dp))
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent)
                    .clickable {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.clearActiveRoute()
                                dao.setActiveRoute(route.id)
                            }
                            onStart()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (route.active) "返回出发（当前跟随中）" else "设为跟随路线并返回出发",
                    color = c.onAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "返回上一页", color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RouteSketch(points: List<RoutePoint>, modifier: Modifier = Modifier) {
    val c = BikeTheme.colors
    Canvas(modifier = modifier) {
        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLon = points.minOf { it.lon }
        val maxLon = points.maxOf { it.lon }
        val midLat = (minLat + maxLat) / 2
        val spanX = ((maxLon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
        val scale = min(size.width / spanX, size.height / spanY).toFloat()
        val dx = (size.width - spanX.toFloat() * scale) / 2f
        val dy = (size.height - spanY.toFloat() * scale) / 2f

        val path = Path()
        var firstPt = Offset.Zero
        var lastPt = Offset.Zero
        points.forEachIndexed { i, p ->
            val pt = Offset(
                dx + ((p.lon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).toFloat() * scale,
                dy + ((maxLat - p.lat) * 110_540.0).toFloat() * scale,
            )
            if (i == 0) {
                firstPt = pt
                path.moveTo(pt.x, pt.y)
            } else {
                path.lineTo(pt.x, pt.y)
            }
            lastPt = pt
        }
        drawPath(
            path,
            c.accent,
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(c.success, 6.dp.toPx(), firstPt)
        drawCircle(c.textPrimary, 6.dp.toPx(), lastPt)
    }
}
