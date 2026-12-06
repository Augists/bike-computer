package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Amber
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary

@Composable
fun HistoryScreen(
    imperial: Boolean,
    onBack: () -> Unit,
    onOpenRide: (String) -> Unit,
    onOpenStats: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val allRides by dao.observeRides().collectAsStateWithLifecycle(initialValue = emptyList())
    val rides = remember(allRides) { allRides.filter { it.finished } }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.history),
            onBack = onBack,
            action = {
                Text(
                    text = "统计",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable(onClick = onOpenStats).padding(12.dp),
                )
            },
        )

        if (rides.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.empty_history),
                    color = TextSecondary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 24.sp,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rides, key = { it.id }) { ride ->
                    RideRow(ride = ride, imperial = imperial, onClick = { onOpenRide(ride.id) })
                }
            }
        }
    }
}

@Composable
private fun RideRow(ride: RideEntity, imperial: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) },
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Row {
                Text(
                    text = "${Formatters.distance(ride.distanceM, imperial)} ${Formatters.distanceUnit(imperial)}",
                    color = Accent,
                    fontSize = 13.sp,
                )
                Text(
                    text = "  ·  ${Formatters.duration(ride.movingMs)}  ·  " +
                        "均速 ${Formatters.speed(ride.avgMovingSpeedMps, imperial)} ${Formatters.speedUnit(imperial)}",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "+${Formatters.elevation(ride.ascentM, imperial)} ${Formatters.elevationUnit(imperial)}",
                color = TextSecondary,
                fontSize = 13.sp,
            )
            // 没有里程基本等于没记到轨迹（多数是全程没拿到 GPS），
            // 列表里就标出来，别让人点进去才发现是空的
            if (ride.finished && ride.distanceM < 1.0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "无轨迹",
                    style = LabelStyle.copy(fontSize = 11.sp),
                    color = Amber,
                )
            }
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.back),
            color = TextSecondary,
            fontSize = 15.sp,
            modifier = Modifier.clickable(onClick = onBack).padding(12.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(text = title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        if (action != null) {
            action()
        } else {
            Spacer(Modifier.padding(horizontal = 24.dp))
        }
    }
}
