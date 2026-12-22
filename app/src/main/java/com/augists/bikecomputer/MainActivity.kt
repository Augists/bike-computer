package com.augists.bikecomputer

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.AppRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    @Volatile
    private var volumeKeyLapEnabled: Boolean = true

    private val incomingGpxUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35 强制边到边，必须自己处理 insets
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        handleIncomingIntent(intent)
        val settingsRepo = SettingsRepository(applicationContext)
        lifecycleScope.launch {
            settingsRepo.settings.collect { settings ->
                volumeKeyLapEnabled = settings.volumeKeyLap
            }
        }
        setContent {
            val gpxUri by incomingGpxUri.collectAsStateWithLifecycle()
            AppRoot(
                incomingGpxUri = gpxUri,
                onConsumeIncomingGpx = { incomingGpxUri.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (uri != null) {
            incomingGpxUri.value = uri
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyLapEnabled &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            val controller = RecordingController.get(applicationContext)
            if (controller.isRecording) {
                if (event == null || event.repeatCount == 0) {
                    controller.lap()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
