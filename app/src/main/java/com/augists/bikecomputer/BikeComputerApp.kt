package com.augists.bikecomputer

import android.app.Application
import com.augists.bikecomputer.service.RecordingController

class BikeComputerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 提前初始化：一是恢复上次异常中断的骑行，二是让 UI / 通知共享同一份状态
        RecordingController.get(this)
    }
}
