package com.example.media

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class NarrationTtsController(context: Context) {
    private var tts: TextToSpeech? = null
    private var isReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.02f)
                isReady = true
            }
        }
    }

    fun speak(line: String) {
        if (!isReady || line.isBlank()) return
        tts?.speak(line, TextToSpeech.QUEUE_FLUSH, null, "scene_${line.hashCode()}")
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }
}
