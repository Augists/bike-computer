package com.augists.bikecomputer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.augists.bikecomputer.MainActivity
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.model.RidePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 前台服务：唯一的职责是让进程在息屏 / 切后台 / 来电时不被回收，
 * 并在通知栏提供暂停、计圈、结束三个常用操作。
 *
 * 真正的状态与计算在 [RecordingController] 里。
 */
class RecordingService : Service() {

    companion object {
        const val CHANNEL_ID = "ride_recording"
        const val NOTIF_ID = 1001

        const val ACTION_START = "com.augists.bikecomputer.action.START"
        const val ACTION_PAUSE = "com.augists.bikecomputer.action.PAUSE"
        const val ACTION_RESUME = "com.augists.bikecomputer.action.RESUME"
        const val ACTION_LAP = "com.augists.bikecomputer.action.LAP"
        const val ACTION_STOP = "com.augists.bikecomputer.action.STOP"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controller by lazy { RecordingController.get(this) }
    private var stateJob: Job? = null
    private var foreground = false
    private var latest: UiRideState = UiRideState()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        stateJob = scope.launch {
            controller.state.collect { state ->
                latest = state
                if (foreground) {
                    notificationManager().notify(NOTIF_ID, buildNotification(state))
                }
                if (state.phase == RidePhase.IDLE && foreground) {
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_START -> {
                ensureForeground()
                controller.start()
            }
            ACTION_PAUSE -> {
                ensureForeground()
                controller.pause()
            }
            ACTION_RESUME -> {
                ensureForeground()
                controller.resume()
            }
            ACTION_LAP -> {
                ensureForeground()
                controller.lap()
            }
            ACTION_STOP -> {
                controller.stop()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // 系统重启服务且没有动作：不处于记录状态就没必要常驻
                if (!controller.isRecording) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureForeground()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stateJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureForeground() {
        if (foreground) return
        val notification = buildNotification(latest)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
        foreground = true
    }

    private fun stopForegroundCompat() {
        if (!foreground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        foreground = false
    }

    private fun buildNotification(state: UiRideState): Notification {
        val paused = state.phase == RidePhase.PAUSED
        val speed = Formatters.speed(state.snapshot.speedMps)
        val distance = Formatters.distance(state.snapshot.distanceM)
        val duration = Formatters.duration(state.snapshot.elapsedMs)

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ride)
            .setContentTitle(if (paused) "已暂停" else "正在骑行")
            .setContentText("$speed km/h · $distance km · $duration")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        builder.addAction(
            R.drawable.ic_stat_ride,
            if (paused) "继续" else "暂停",
            serviceIntent(if (paused) ACTION_RESUME else ACTION_PAUSE),
        )
        builder.addAction(R.drawable.ic_stat_ride, "计圈", serviceIntent(ACTION_LAP))
        builder.addAction(R.drawable.ic_stat_ride, "结束", serviceIntent(ACTION_STOP))
        return builder.build()
    }

    private fun serviceIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, RecordingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notificationManager()
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_recording),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_recording_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)
}
