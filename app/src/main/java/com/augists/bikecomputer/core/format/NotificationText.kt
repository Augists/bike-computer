package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.GpsUiState
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot

/**
 * 悬挂通知的文案。
 *
 * 骑行时手机通常息屏挂在车把上，通知栏是唯一能一眼看到状态的地方，
 * 所以"正在记录但没 GPS、轨迹其实没记"这件事必须写在通知里。
 *
 * 纯函数，方便单元测试。
 */
object NotificationText {

    fun title(phase: RidePhase, gps: GpsStatus): String {
        if (phase == RidePhase.PAUSED) return "已暂停"
        return when (gps.state) {
            GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED,
            GpsUiState.SEARCHING, GpsUiState.COARSE,
            -> "正在骑行（无 GPS）"
            GpsUiState.STALE -> "正在骑行（信号中断）"
            GpsUiState.FIXED -> "正在骑行"
        }
    }

    fun text(snapshot: RideSnapshot, gps: GpsStatus, imperial: Boolean = false): String {
        val base = "${Formatters.speed(snapshot.speedMps, imperial)} ${Formatters.speedUnit(imperial)} · " +
            "${Formatters.distance(snapshot.distanceM, imperial)} ${Formatters.distanceUnit(imperial)} · " +
            Formatters.duration(snapshot.elapsedMs)
        val suffix = when (gps.state) {
            GpsUiState.FIXED -> ""
            GpsUiState.NO_PERMISSION -> " · 无定位权限，轨迹未记录"
            GpsUiState.LOCATION_DISABLED -> " · 系统定位已关闭，轨迹未记录"
            GpsUiState.SEARCHING -> " · 正在搜星，轨迹未记录"
            GpsUiState.COARSE -> " · 只有粗略定位，轨迹未记录"
            GpsUiState.STALE -> " · 定位中断，轨迹可能缺失"
        }
        return base + suffix
    }
}
