package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.SpeakQueue
import java.util.Locale

/**
 * Meg's V0 voice: the unit's own TextToSpeech (the offline fallback of docs/VOICE.md 3.6a; V1 puts Eleven v4 Turbo in front of it).
 * Music ducks under her and comes back after. [onDone] runs on a binder thread: hop to the main thread before touching UI state.
 */
class MegSpeaker(private val ctx: Context) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    @Volatile private var pending: (() -> Unit)? = null
    private class Utterance(val text: String, val lang: Lang, val onDone: () -> Unit)
    // Speech asked for while the engine still starts (the first wake after boot) waited for nothing and was dropped: now it waits.
    private val queue = SpeakQueue<Utterance> { it.onDone() }
    private var engine = 0                      // bumps with every new engine, so a late init callback of an old one is ignored
    private var dead = false
    private var tts: TextToSpeech = create()

    /** A new engine; again after [shutdown], because the controller outlives the service that shut it down (START_STICKY restart). */
    private fun create(): TextToSpeech {
        val e = ++engine
        queue.restart()
        // An engine that never reports back must not hold the turn forever: past the timeout what waits is finished unspoken.
        main.postDelayed({ if (e == engine && queue.isStarting) queue.started(false, ::speakNow) }, INIT_TIMEOUT_MS)
        return TextToSpeech(ctx.applicationContext) { status ->
            main.post { if (e == engine) queue.started(status == TextToSpeech.SUCCESS, ::speakNow) }
        }.apply {
            setAudioAttributes(attrs)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit                 // only the end matters
                override fun onDone(id: String?) { finish() }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { finish() }
            })
        }
    }

    /** Main thread. [onDone] runs once, whether she spoke, was stopped, or could not speak. */
    fun speak(text: String, lang: Lang, onDone: () -> Unit) {
        if (dead) { dead = false; tts = create() }
        if (text.isBlank()) { onDone(); return }
        queue.request(Utterance(text, lang, onDone), ::speakNow)
    }

    private fun speakNow(u: Utterance) {
        pending = u.onDone
        // Latin-script Hinglish reads best with the Indian English voice; Devanagari needs the Hindi one.
        val hasDevanagari = u.text.any { it in 'ऀ'..'ॿ' }
        tts.language = if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
        tts.setPitch(PITCH); tts.setSpeechRate(if (u.lang == Lang.En) 1.0f else HINDI_RATE)
        am.requestAudioFocus(focus)
        // ERROR means no onDone will ever come: without this the turn would stay on screen and "Hey Meg" would never re-arm.
        if (tts.speak(u.text, TextToSpeech.QUEUE_FLUSH, null, "meg") != TextToSpeech.SUCCESS) finish()
    }

    fun stop() { queue.drop(); tts.stop(); finish() }

    fun shutdown() { queue.drop(); tts.stop(); tts.shutdown(); dead = true; engine++ }

    private fun finish() {
        am.abandonAudioFocusRequest(focus)
        pending?.let { pending = null; it() }
    }

    private companion object {
        const val PITCH = 1.02f                     // a touch brighter than the stock voice
        const val HINDI_RATE = 0.97f                // Hindi and Hinglish read slightly slower to stay clear
        const val INIT_TIMEOUT_MS = 8_000L
    }
}
