package com.augists.bikecomputer.service

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 转向语音播报。
 *
 * 用系统 TTS，不引入任何第三方语音 SDK。初始化是异步的，
 * 前几百毫秒内的播报会被丢弃——比阻塞主线程或崩溃好。
 * 设备上没有中文语音引擎时直接静默降级，不影响其他功能。
 */
class VoiceCoach(private val appContext: Context) {

    private companion object {
        const val TAG = "VoiceCoach"
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false

    fun speak(text: String) {
        ensureInitialized()
        if (!ready) {
            android.util.Log.d(TAG, "语音引擎未就绪，跳过播报：$text")
            return
        }
        val result = runCatching {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "turn")
        }.getOrNull()
        android.util.Log.i(TAG, "播报：$text (result=$result)")
    }

    private fun ensureInitialized() {
        if (initializing) return
        initializing = true
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    ready = false
                    return@TextToSpeech
                }
                val engine = tts
                if (engine == null) {
                    ready = false
                    return@TextToSpeech
                }
                val localeResult = runCatching { engine.setLanguage(Locale.CHINESE) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                ready = localeResult != TextToSpeech.LANG_MISSING_DATA &&
                    localeResult != TextToSpeech.LANG_NOT_SUPPORTED
                android.util.Log.i(TAG, "TTS 初始化：ready=$ready localeResult=$localeResult")
                if (ready) {
                    runCatching { engine.setSpeechRate(1.05f) }
                }
            }
        }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
        initializing = false
    }
}
