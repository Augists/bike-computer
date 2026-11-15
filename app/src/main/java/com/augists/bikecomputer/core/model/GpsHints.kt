package com.augists.bikecomputer.core.model

/**
 * 把定位状态翻译成"骑行中会不会记到轨迹"的提示。
 *
 * 单独抽出来是为了能单元测试：这类文案一旦回退成"正在记录中"，
 * 用户骑完一圈才发现轨迹是空的，这个代价太高了。
 */
object GpsHints {

    /**
     * 骑行中需要用户注意的定位问题；null 表示 GPS 正常，不需要提示。
     *
     * 措辞必须明确说"轨迹不会记录"，只说"正在搜星"用户不会当回事。
     */
    fun ridingWarning(gps: GpsStatus): String? = when (gps.state) {
        GpsUiState.FIXED -> null
        GpsUiState.NO_PERMISSION -> "没有定位权限，本次不会记录轨迹"
        GpsUiState.LOCATION_DISABLED -> "系统定位已关闭，本次不会记录轨迹"
        GpsUiState.COARSE ->
            "只有粗略定位（约 ${gps.bestAccuracyM.coerceAtLeast(0f).toInt()} 米），" +
                "轨迹不会记录，正在等 GPS"
        GpsUiState.STALE -> "定位已中断，轨迹可能缺失"
        GpsUiState.SEARCHING ->
            if (gps.noSignalForMs >= NO_SIGNAL_MS) {
                "已经 ${gps.noSignalForMs / 1000} 秒收不到卫星信号，轨迹不会记录"
            } else {
                "正在等 GPS 定位，拿到定位才会开始记轨迹"
            }
    }

    /** 连续这么久收不到信号，提示词从"等一下"升级成"收不到"。 */
    const val NO_SIGNAL_MS = 60_000L

    /**
     * 骑行结束后的数据体检提示。
     *
     * @param distanceM 本次骑行距离
     * @param pointCount 落库的轨迹点数
     */
    fun finishedWarning(distanceM: Double, pointCount: Int): String? = when {
        pointCount >= 2 && distanceM >= 50.0 -> null
        pointCount < 2 ->
            "这次没有记录到轨迹点：骑行期间可能一直没拿到 GPS 定位（室内/遮挡/无信号）"
        else ->
            "这次只记录到 ${"%.0f".format(distanceM)} 米轨迹：定位信号太差，数据可能不完整"
    }
}
