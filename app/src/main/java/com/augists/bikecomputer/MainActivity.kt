package com.augists.bikecomputer

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.AppRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    @Volatile
    private var volumeKeyLapEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35 强制边到边，必须自己处理 insets
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        val settingsRepo = SettingsRepository(applicationContext)
        lifecycleScope.launch {
            settingsRepo.settings.collect { settings ->
                volumeKeyLapEnabled = settings.volumeKeyLap
            }
        }
        setContent {
            AppRoot()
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
