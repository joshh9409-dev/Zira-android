package com.nexoron.zira.voice

import android.content.Context
import com.zira.assistant.InteractionGuard
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/** Android TTS emotion layer. Emotion changes pitch/rate conservatively; actual prosody
 * depends on the installed TTS engine and selected voice. */
class ZiraEmotionalVoice(
    context: Context,
    private val onState: (String) -> Unit = {},
    private val onEmotion: (String, Float) -> Unit = { _, _ -> },
    private val onError: (String) -> Unit = {}
) : TextToSpeech.OnInitListener {

    enum class Emotion { NEUTRAL, HAPPY, CURIOUS, CONCERNED, SAD, SURPRISED, CONFIDENT, PLAYFUL, EMPATHETIC, FOCUSED }
    data class Profile(val pitch: Float, val rate: Float)

    private val profiles = mapOf(
        Emotion.NEUTRAL to Profile(1.00f, 1.00f),
        Emotion.HAPPY to Profile(1.09f, 1.06f),
        Emotion.CURIOUS to Profile(1.06f, 1.02f),
        Emotion.CONCERNED to Profile(0.96f, 0.94f),
        Emotion.SAD to Profile(0.91f, 0.88f),
        Emotion.SURPRISED to Profile(1.12f, 1.08f),
        Emotion.CONFIDENT to Profile(0.98f, 1.02f),
        Emotion.PLAYFUL to Profile(1.11f, 1.08f),
        Emotion.EMPATHETIC to Profile(0.96f, 0.92f),
        Emotion.FOCUSED to Profile(0.97f, 0.96f)
    )

    private val app = context.applicationContext
    private val tts = TextToSpeech(app, this)
    @Volatile private var ready = false
    private var currentEmotion = Emotion.NEUTRAL
    private var intensity = 0.65f

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            onError("Android text-to-speech initialisation failed")
            return
        }
        val result = tts.setLanguage(Locale.UK)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            onError("UK English voice unavailable. Install or select a supported Android TTS voice.")
            return
        }
        val localVoice = tts.voices?.filter { !it.isNetworkConnectionRequired && it.locale.language == "en" }
            ?.sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == "GB" }.thenByDescending { it.quality })
            ?.firstOrNull()
        if (localVoice == null || tts.setVoice(localVoice) != TextToSpeech.SUCCESS) {
            onError("No offline English voice installed")
            return
        }
        tts.setSpeechRate(1.0f)
        tts.setPitch(1.0f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { onState("speaking") }
            override fun onDone(utteranceId: String?) { onState("idle") }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { onState("idle") }
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) { onState("idle"); onError("Speech playback failed") }
            override fun onError(utteranceId: String?, errorCode: Int) { onState("idle"); onError("Speech playback failed: $errorCode") }
        })
        ready = true
    }

    /** Set expression before speaking. Intensity is clamped to 0..1. */
    fun setEmotion(emotion: Emotion, intensity: Float = 0.65f) {
        currentEmotion = emotion
        this.intensity = min(1f, max(0f, intensity))
        onEmotion(emotion.name.lowercase(Locale.ROOT), this.intensity)
    }

    fun speak(text: String, emotion: Emotion = currentEmotion, intensity: Float = this.intensity) {
        val clean = text.trim()
        if (clean.isEmpty() || !InteractionGuard.unlocked(app)) { stop(); return }
        if (!ready) { onError("Voice is not ready yet"); return }
        setEmotion(emotion, intensity)
        val profile = profiles[emotion] ?: profiles.getValue(Emotion.NEUTRAL)
        // Blend from neutral so low intensity remains subtle and high intensity stays bounded.
        val amount = min(1f, max(0f, intensity))
        val pitch = 1f + (profile.pitch - 1f) * amount
        val rate = 1f + (profile.rate - 1f) * amount
        tts.setPitch(pitch)
        tts.setSpeechRate(rate)
        val id = "zira-${UUID.randomUUID()}"
        if (!InteractionGuard.unlocked(app)) { stop(); return }
        val result = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) onError("Android TTS rejected the speech request")
    }

    fun stop() {
        if (ready) tts.stop()
        onState("idle")
    }

    fun shutdown() {
        ready = false
        tts.stop()
        tts.shutdown()
    }
}
