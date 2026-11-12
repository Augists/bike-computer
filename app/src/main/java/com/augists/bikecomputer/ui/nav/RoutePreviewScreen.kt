package com.augists.bikecomputer.ui.nav

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import org.maplibre.android.geometry.LatLng
import kotlin.math.cos
import kotlin.math.min

/**
 * 路线预览：规划完先看一眼距离和走向，确认了再开始骑。
 *
 * 直接弹回首页的话，用户完全不知道规划出来的是什么路线。
 */
@Composable
fun RoutePreviewScreen(
    routeId: String,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val routes by dao.observeRoutes().collectAsStateWithLifecycle(initialValue = emptyList())
    val route = routes.firstOrNull { it.id == routeId }

    val points: List<RoutePoint> = remember(route?.id) {
        route?.let { runCatching { RouteCodec.decode(it.pointsBlob) }.getOrNull() } ?: emptyList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "路线预览", onBack = onBack)

        if (route == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("路线不存在", color = TextSecondary)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Text(text = route.name, color = TextPrimary, fontSize = 22.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${Formatters.distance(route.totalDistanceM)} km  ·  " +
                    "爬升 ${Formatters.elevation(route.totalAscentM)} m",
                style = LabelStyle,
                color = Accent,
            )
            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDark),
            ) {
                if (TiandituStyle.hasKey(BuildConfig.TIANDITU_TK) && points.size > 1) {
                    BaseMap(
                        modifier = Modifier.fillMaxSize(),
                        center = LatLng(points.first().lat, points.first().lon),
                        zoom = 13.0,
                        route = points.map { it.lat to it.lon },
                        interactive = false,
                    )
                } else if (points.size > 1) {
                    RouteSketch(points = points, modifier = Modifier.fillMaxSize().padding(20.dp))
                }
            }

            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent.copy(alpha = 0.15f))
                    .clickable(onClick = onStart)
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "开始骑行",
                    color = Accent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDark)
                    .clickable(onClick = onBack)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "重新选择目的地", color = TextSecondary, fontSize = 14.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 没有地图 key 时的兜底：直接画路线形状。 */
@Composable
private fun RouteSketch(points: List<RoutePoint>, modifier: Modifier = Modifier) {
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
        points.forEachIndexed { i, p ->
            val x = dx + ((p.lon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).toFloat() * scale
            val y = dy + ((maxLat - p.lat) * 110_540.0).toFloat() * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Accent, style = Stroke(width = 4f, cap = StrokeCap.Round))

        val start = path.getBounds()
        drawCircle(Color(0xFF3DDC84), 7f, Offset(start.left, start.top))
        drawCircle(Color(0xFFFF5252), 7f, Offset(start.right, start.bottom))
    }
}
