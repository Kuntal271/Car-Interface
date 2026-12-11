package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.voice.core.Lang
import java.util.Locale

/**
 * Meg's V0 voice: the unit's own TextToSpeech (the offline fallback of docs/VOICE.md 3.6a; V1 puts Eleven v4 Turbo in front of it).
 * Music ducks under her and comes back after. [onDone] runs on a binder thread: hop to the main thread before touching UI state.
 */
class MegSpeaker(private val ctx: Context) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    @Volatile private var ready = false
    @Volatile private var pending: (() -> Unit)? = null
    private var tts: TextToSpeech = create()

    /** A new engine; again after [shutdown], because the controller outlives the service that shut it down (START_STICKY restart). */
    private fun create(): TextToSpeech = TextToSpeech(ctx.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }.apply {
        setAudioAttributes(attrs)
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit                 // only the end matters
            override fun onDone(id: String?) { finish() }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { finish() }
        })
    }

    fun speak(text: String, lang: Lang, onDone: () -> Unit) {
        if (dead) { dead = false; tts = create() }
        if (!ready || text.isBlank()) { onDone(); return }
        pending = onDone
        // Latin-script Hinglish reads best with the Indian English voice; Devanagari needs the Hindi one.
        val hasDevanagari = text.any { it in 'ऀ'..'ॿ' }
        tts.language = if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
        tts.setPitch(PITCH); tts.setSpeechRate(if (lang == Lang.En) 1.0f else HINDI_RATE)
        am.requestAudioFocus(focus)
        // ERROR means no onDone will ever come: without this the turn would stay on screen and "Hey Meg" would never re-arm.
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "meg") != TextToSpeech.SUCCESS) finish()
    }

    fun stop() { tts.stop(); finish() }

    fun shutdown() { tts.stop(); tts.shutdown(); ready = false; dead = true }
    private var dead = false

    private fun finish() {
        am.abandonAudioFocusRequest(focus)
        pending?.let { pending = null; it() }
    }

    private companion object {
        const val PITCH = 1.02f                     // a touch brighter than the stock voice
        const val HINDI_RATE = 0.97f                // Hindi and Hinglish read slightly slower to stay clear
    }
}
