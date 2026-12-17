package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.SpeakQueue
import dev.kuntal.cockpit.voice.core.SpokenForm
import java.util.Locale

/**
 * Meg's V0 voice: the unit's own TextToSpeech (the offline fallback of docs/VOICE.md 3.6a; V1 puts Eleven v4 Turbo in front of it).
 * Music ducks under her and comes back after. [onDone] runs on a binder thread: hop to the main thread before touching UI state.
 */
class MegSpeaker(
    private val ctx: Context,
    private val cloudVoice: () -> Pair<String, String>? = { null },
    /** Main thread, after each reply the cloud voice was asked for: null when it spoke, else why not (the phone's voice said it). */
    private val onCloud: (String?) -> Unit = {},
) : Mouth {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    @Volatile private var pending: (() -> Unit)? = null
    /** The ElevenLabs voice, when Settings > Meg picked one and a key is stored; the phone's voice otherwise or when it fails. */
    private val cloud = CloudSpeech(attrs)
    private var cloudAgainAt = 0L               // main thread: the cloud voice is skipped until then after it could not be reached
    private var cloudTurn: Any? = null           // main thread: the reply the cloud voice is saying, so a late callback of an old one is ignored
    private class Utterance(val text: String, val lang: Lang, val onDone: () -> Unit)
    // Speech asked for while the engine still starts (the first wake after boot) waited for nothing and was dropped: now it waits.
    private val queue = SpeakQueue<Utterance> { it.onDone() }
    private var engine = 0                      // bumps with every new engine, so a late init callback of an old one is ignored
    /**
     * Built on first use ([prepare] or [speak]), not with the controller: binding the TTS engine at cold start competed with the
     * launcher's first frames for nothing. Null again after [shutdown].
     */
    private var tts: TextToSpeech? = null
    private var language: Locale? = null        // what the engine is set to: setLanguage is an IPC call that reloads the voice

    /** Starts the engine if it is not running, so it is ready by the time she answers. Main thread; cheap when it already runs. */
    override fun prepare() { if (tts == null) tts = create() }

    /** A new engine; again after [shutdown], because the controller outlives the service that shut it down (START_STICKY restart). */
    private fun create(): TextToSpeech {
        val e = ++engine
        queue.restart()
        language = null
        // An engine that never reports back must not hold the turn forever: past the timeout what waits is finished unspoken.
        main.postDelayed({ if (e == engine && queue.isStarting) failed() }, INIT_TIMEOUT_MS)
        return TextToSpeech(ctx.applicationContext) { status ->
            main.post { if (e == engine) { if (status == TextToSpeech.SUCCESS) queue.started(true, ::speakNow) else failed() } }
        }.apply {
            setAudioAttributes(attrs)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit                 // only the end matters
                override fun onDone(id: String?) { finish() }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { finish() }
            })
        }
    }

    /**
     * The engine did not start (at boot the TTS app may still be updating): what waits is finished unspoken, and the engine is
     * dropped so the next reply builds a new one. Keeping the dead one left her mute until the service restarted.
     */
    private fun failed() {
        queue.started(false, ::speakNow)
        tts?.let { runCatching { it.shutdown() } }
        tts = null
        engine++
    }

    /**
     * Main thread. [onDone] runs once, whether she spoke, was stopped, or could not speak. [mood] is acted out by the cloud voice
     * (by default read from the words, [Mood.of]); when it cannot speak, the phone's voice says the same words.
     */
    override fun speak(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) {
        prepare()
        if (text.isBlank()) { onDone(); return }
        val u = Utterance(SpokenForm.of(text), lang, onDone)
        val (key, voiceId) = cloudVoice()?.takeIf { SystemClock.elapsedRealtime() >= cloudAgainAt } ?: return queue.request(u, ::speakNow)
        val turn = Any().also { cloudTurn = it }
        pending = onDone
        am.requestAudioFocus(focus)
        cloud.speak(
            key, voiceId, (mood ?: Mood.of(text)).tagged(u.text),
            onDone = { main.post { onCloud(null); if (cloudTurn === turn) { cloudTurn = null; finish() } } },
            onFail = { why ->
                main.post {
                    // No network: every reply would wait out the connect timeout in silence first, so the phone's voice speaks
                    // for a minute before the cloud voice is tried again. A refused key ("http 401") is the controller's to handle.
                    if (!why.startsWith("http")) cloudAgainAt = SystemClock.elapsedRealtime() + CLOUD_PAUSE_MS
                    onCloud(why)
                    // The phone's voice now owns the turn's onDone (it may finish it at once): clear ours, or a later stop() would
                    // call it a second time.
                    if (cloudTurn === turn) { cloudTurn = null; pending = null; queue.request(u, ::speakNow) }
                }
            },
        )
    }

    /** The next sentence of a streamed reply: the cloud voice fetches its audio while this one plays. */
    override fun prefetch(text: String, lang: Lang, mood: Mood?) {
        if (text.isBlank()) return
        val (key, voiceId) = cloudVoice()?.takeIf { SystemClock.elapsedRealtime() >= cloudAgainAt } ?: return
        cloud.prefetch(key, voiceId, (mood ?: Mood.of(text)).tagged(SpokenForm.of(text)))
    }

    private fun speakNow(u: Utterance) {
        pending = u.onDone
        val e = tts ?: return finish()               // shut down while it waited: nothing to speak with
        // Latin-script Hinglish reads best with the Indian English voice; Devanagari needs the Hindi one.
        val want = if (u.text.any { it in 'ऀ'..'ॿ' }) HINDI else INDIAN_ENGLISH
        if (want != language) { e.language = want; language = want }
        e.setPitch(PITCH); e.setSpeechRate(if (u.lang == Lang.En) 1.0f else HINDI_RATE)
        am.requestAudioFocus(focus)
        // ERROR means no onDone will ever come: without this the turn would stay on screen and "Hey Meg" would never re-arm.
        if (e.speak(u.text, TextToSpeech.QUEUE_FLUSH, null, "meg") != TextToSpeech.SUCCESS) finish()
    }

    override fun stop() { cloudTurn = null; cloud.stop(); queue.drop(); tts?.stop(); finish() }

    /** Safe when no engine was ever built. */
    /** Also finishes what she was saying, so the music is not left ducked and the turn's onDone still comes. */
    override fun shutdown() { cloudTurn = null; cloud.stop(); queue.drop(); tts?.let { it.stop(); it.shutdown() }; tts = null; engine++; finish() }

    private fun finish() {
        am.abandonAudioFocusRequest(focus)
        pending?.let { pending = null; it() }
    }

    private companion object {
        const val PITCH = 1.02f                     // a touch brighter than the stock voice
        const val HINDI_RATE = 0.97f                // Hindi and Hinglish read slightly slower to stay clear
        const val INIT_TIMEOUT_MS = 8_000L
        const val CLOUD_PAUSE_MS = 60_000L
        val HINDI = Locale("hi", "IN")
        val INDIAN_ENGLISH = Locale("en", "IN")
    }
}
