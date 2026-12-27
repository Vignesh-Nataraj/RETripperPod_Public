package com.retripperpod.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * TtsManager - text-to-speech for voice navigation.
 *
 * Modeled on Super Tripper Pod's TTS voice navigation (TripperService TTS).
 */
class TtsManager(private val context: Context) : TextToSpeech.OnInitListener {

    private companion object {
        const val TAG = "TtsManager"
    }

    private val tts = TextToSpeech(context, this)
    private var isReady = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            // Set default language
            val result = tts.setLanguage(Locale.getDefault())
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "Default locale not supported, trying English")
                tts.setLanguage(Locale.US)
            }
            Log.i(TAG, "TTS initialized")
        } else {
            Log.e(TAG, "TTS initialization failed: $status")
        }
    }

    /**
     * Speak a navigation instruction.
     */
    fun speak(text: String) {
        if (!isReady) {
            Log.w(TAG, "TTS not ready")
            return
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "TripperNav")
    }

    /**
     * Speak a navigation instruction as part of a queue.
     */
    fun speakQueued(text: String) {
        if (!isReady) return
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "TripperNav")
    }

    /**
     * Stop any ongoing speech.
     */
    fun stop() {
        tts.stop()
    }

    /**
     * Shutdown TTS.
     */
    fun shutdown() {
        tts.shutdown()
    }

    val isInitialized: Boolean
        get() = isReady
}