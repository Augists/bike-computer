package com.augists.bikecomputer.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.augists.bikecomputer.MainActivity
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.format.NotificationText
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.prefs.SettingsRepository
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
        const val ACTION_CONTINUE_INTERRUPTED = "com.augists.bikecomputer.action.CONTINUE_INTERRUPTED"
        const val ACTION_PAUSE = "com.augists.bikecomputer.action.PAUSE"
        const val ACTION_RESUME = "com.augists.bikecomputer.action.RESUME"
        const val ACTION_LAP = "com.augists.bikecomputer.action.LAP"
        const val ACTION_STOP = "com.augists.bikecomputer.action.STOP"
        private const val TAG = "RecordingService"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controller by lazy { RecordingController.get(this) }
    private val settingsRepository by lazy { SettingsRepository(applicationContext) }
    private var stateJob: Job? = null
    private var settingsJob: Job? = null
    private var foreground = false
    private var latest: UiRideState = UiRideState()
    private var imperialUnits = false
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        settingsJob = scope.launch {
            settingsRepository.settings.collect { settings ->
                if (imperialUnits != settings.imperialUnits) {
                    imperialUnits = settings.imperialUnits
                    if (foreground) {
                        notificationManager().notify(NOTIF_ID, buildNotification(latest))
                    }
                }
            }
        }
        stateJob = scope.launch {
            controller.state.collect { state ->
                val wasRecording = latest.phase == RidePhase.RECORDING || latest.phase == RidePhase.PAUSED
                latest = state
                if (state.phase == RidePhase.IDLE && wasRecording && foreground) {
                    stopForegroundCompat()
                    stopSelf()
                } else if (foreground) {
                    notificationManager().notify(NOTIF_ID, buildNotification(state))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val action = intent?.action
        when (action) {
            ACTION_START, ACTION_CONTINUE_INTERRUPTED -> {
                if (!ensureForeground()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                scope.launch {
                    controller.start(continueInterrupted = action == ACTION_CONTINUE_INTERRUPTED)
                    if (!controller.isRecording) {
                        stopForegroundCompat()
                        stopSelf(startId)
                    }
                }
            }
            ACTION_PAUSE -> {
                if (ensureForeground()) controller.pause() else stopSelf(startId)
            }
            ACTION_RESUME -> {
                if (ensureForeground()) controller.resume() else stopSelf(startId)
            }
            ACTION_LAP -> {
                if (ensureForeground()) controller.lap() else stopSelf(startId)
            }
            ACTION_STOP -> {
                if (!controller.isRecording) {
                    stopForegroundCompat()
                    stopSelf()
                }
                controller.stop()
                return START_NOT_STICKY
            }
            else -> {
                // 系统重启服务且没有动作：不处于记录状态就没必要常驻
                if (!controller.isRecording) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!ensureForeground()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        stateJob?.cancel()
        settingsJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun hasAnyLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureForeground(): Boolean {
        if (foreground) return true
        // Android 14+ 对 FOREGROUND_SERVICE_TYPE_LOCATION 强制要求已授予定位权限，
        // 否则会抛 SecurityException 崩溃；这里做安全兜底，给出提示而非闪退。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasAnyLocationPermission()) {
            Log.w(TAG, "缺少定位权限，无法启动定位前台服务")
            controller.reportExternalError("请先授予定位权限后再开始骑行")
            return false
        }
        val notification = buildNotification(latest)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }.onFailure { err ->
            Log.e(TAG, "启动前台服务失败", err)
            controller.reportExternalError("无法启动后台记录服务，请检查定位与后台权限")
        }.isSuccess
        if (started) {
            foreground = true
            acquireWakeLock()
        }
        return started
    }

    private fun stopForegroundCompat() {
        releaseWakeLock()
        if (!foreground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        foreground = false
    }

    private fun acquireWakeLock() {
        runCatching {
            val lock = wakeLock ?: (getSystemService(POWER_SERVICE) as? PowerManager)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bikecomputer:recording")
                ?.apply { setReferenceCounted(false) }
                ?.also { wakeLock = it }
            if (lock != null && !lock.isHeld) {
                // 最长 12 小时安全上限，防止极端异常下永久耗电
                lock.acquire(12L * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val lock = wakeLock
            if (lock != null && lock.isHeld) lock.release()
        }
        wakeLock = null
    }

    private fun buildNotification(state: UiRideState): Notification {
        val paused = state.phase == RidePhase.PAUSED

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
            // 骑行时手机挂在车把上息屏，通知栏是唯一能看出"其实没在记轨迹"的地方
            .setContentTitle(NotificationText.title(state.phase, state.gps))
            .setContentText(NotificationText.text(state.snapshot, state.gps, imperialUnits))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (state.phase == RidePhase.RECORDING || paused) {
            builder.addAction(
                R.drawable.ic_stat_ride,
                if (paused) "继续" else "暂停",
                serviceIntent(if (paused) ACTION_RESUME else ACTION_PAUSE),
            )
            builder.addAction(R.drawable.ic_stat_ride, "计圈", serviceIntent(ACTION_LAP))
            builder.addAction(R.drawable.ic_stat_ride, "结束", serviceIntent(ACTION_STOP))
        }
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
