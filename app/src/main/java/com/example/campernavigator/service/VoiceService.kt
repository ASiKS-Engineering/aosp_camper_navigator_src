package com.example.campernavigator.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Spoken navigation prompts.
 *
 * - Prompts play on the assistant stream, which has its own volume on this head unit (no voice
 *   assistant runs there), so the navigation volume is independent of the media volume.
 * - While a prompt plays the app holds transient audio focus that allows ducking: Android lowers
 *   music, radio and Bluetooth audio and raises it again afterwards.
 */
class VoiceService(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setOnAudioFocusChangeListener { }
        .build()
    private val nextId = AtomicInteger()
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.apply {
                    language = Locale.GERMAN
                    setAudioAttributes(PROMPT_ATTRIBUTES)
                    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) = releaseFocusIfIdle()
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) = releaseFocusIfIdle()
                        override fun onError(utteranceId: String?, errorCode: Int) = releaseFocusIfIdle()
                        override fun onStop(utteranceId: String?, interrupted: Boolean) = releaseFocusIfIdle()
                    })
                }
                isInitialized = true
            }
        }
    }

    fun speak(text: String) {
        if (!isInitialized) return
        audioManager?.requestAudioFocus(focusRequest)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "navi-${nextId.incrementAndGet()}")
    }

    /** Called after each prompt; a newer prompt may already be playing (QUEUE_FLUSH). */
    private fun releaseFocusIfIdle() {
        if (tts?.isSpeaking != true) audioManager?.abandonAudioFocusRequest(focusRequest)
    }

    fun shutdown() {
        tts?.stop()
        audioManager?.abandonAudioFocusRequest(focusRequest)
        tts?.shutdown()
    }

    companion object {
        val PROMPT_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
