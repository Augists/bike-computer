package com.augists.bikecomputer

import android.app.Application
import org.maplibre.android.log.Logger
import com.augists.bikecomputer.service.RecordingController

class BikeComputerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Tile requests contain a user credential. Keep SDK diagnostics out of release logs.
        if (!BuildConfig.DEBUG) Logger.setVerbosity(Logger.NONE)
        com.augists.bikecomputer.core.prefs.MapKeys.load(this)
        // 提前初始化：一是恢复上次异常中断的骑行，二是让 UI / 通知共享同一份状态
        RecordingController.get(this)
    }
}
