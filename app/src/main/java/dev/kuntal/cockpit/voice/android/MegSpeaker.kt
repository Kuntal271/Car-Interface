package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.voice.core.CloudVoice
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.SpeakQueue
import dev.kuntal.cockpit.voice.core.SpokenForm
import java.util.Locale

/**
 * Meg's V0 voice: the unit's own TextToSpeech (the offline fallback of docs/VOICE.md 3.6a), with a cloud voice in front of it ([CloudSpeech]).
 * Music ducks under her and comes back after. [onDone] runs on a binder thread: hop to the main thread before touching UI state.
 */
class MegSpeaker(
    private val ctx: Context,
    /** The key and voice to speak with now, or null for the phone's voice ([MegVoiceChoice.cloudVoice]). */
    private val cloudVoice: () -> Pair<String, CloudVoice>? = { null },
    /** Main thread, after each reply the cloud voice was asked for: null when it spoke, else why not (the phone's voice said it). */
    private val onCloud: (String?) -> Unit = {},
) : Mouth {
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    // Audio focus is the shared arbiter's (team media, data/AudioArbiter.kt): one hold for Meg and the turn prompts, so the music
    // ducks once, a prompt waits for the end of her sentence (or cuts in when the turn is now), and other apps' focus changes
    // reach her (a call stops her, Google Maps' voice makes her quieter).
    private val audio = dev.kuntal.cockpit.source.CockpitAudio.of(ctx).also { a ->
        // another app speaks over her (Google Maps' voice): quieter now on the cloud voice, from the next sentence on the phone's
        a.onDuck = { d -> duck = d; cloud.volume = if (d) DUCKED else 1f }
    }
    private var part: dev.kuntal.cockpit.data.AudioArbiter.Part? = null     // main thread: the sentence the arbiter plays for her
    private var duck = false
    @Volatile private var pending: (() -> Unit)? = null
    /** The online voice, when Settings > Meg picked one and the build has the key; the phone's voice otherwise or when it fails. */
    private val cloud = CloudSpeech(attrs)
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

    private var indian: Boolean? = null         // the engine has the Indian English voice Hinglish is read with; null: not asked yet

    /** The online voice reads it; the phone's needs its Indian English voice, asked of the engine once it runs. */
    override val hinglish: Boolean
        get() {
            indian?.let { if (it) return true }
            if (cloudVoice() != null) return true
            prepare()
            if (indian == null && !queue.isStarting) indian = tts?.let { it.isLanguageAvailable(INDIAN_ENGLISH) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }
            return indian == true
        }

    /** A new engine; again after [shutdown], because the controller outlives the service that shut it down (START_STICKY restart). */
    private fun create(): TextToSpeech {
        val e = ++engine
        queue.restart()
        language = null; indian = null
        // An engine that never reports back must not hold the turn forever: past the timeout what waits is finished unspoken.
        main.postDelayed({ if (e == engine && queue.isStarting) failed() }, INIT_TIMEOUT_MS)
        return TextToSpeech(ctx.applicationContext) { status ->
            main.post { if (e == engine) { if (status == TextToSpeech.SUCCESS) queue.started(true, ::speakNow) else failed() } }
        }.apply {
            setAudioAttributes(attrs)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit                 // only the end matters
                override fun onDone(id: String?) { main.post { finish() } }        // the arbiter lives on the main thread
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { finish() } }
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
        val (key, voice) = cloudVoice() ?: return queue.request(u, ::speakNow)
        pending = onDone
        val say = CloudSpeech.Say(u.text, voice, mood ?: Mood.of(text))
        fun cloudSay() {
            val turn = Any().also { cloudTurn = it }
            cloud.speak(
                key, say,
                onDone = { main.post { onCloud(null); if (cloudTurn === turn) { cloudTurn = null; finish() } } },
                onFail = { why ->
                    main.post {
                        onCloud(why)                        // decides how long the cloud voice rests (MegVoiceChoice.said)
                        // The phone's voice now owns the turn's onDone (it may finish it at once): clear ours, or a later stop() would
                        // call it a second time.
                        if (cloudTurn === turn) {
                            cloudTurn = null; pending = null
                            part?.let { part = null; audio.done(it) }           // the cloud's part is over: the phone's voice asks anew
                            queue.request(u, ::speakNow)
                        }
                    }
                },
            )
        }
        arbiterSay(play = { cloudSay() }, cut = { cloudTurn = null; cloud.stop(cut = true) })
    }

    /** One sentence through the arbiter: [play] when it is her turn to speak, [cut] to stop the sound (it may be played again). */
    private fun arbiterSay(play: () -> Unit, cut: () -> Unit) {
        val p = dev.kuntal.cockpit.data.AudioArbiter.Part(dev.kuntal.cockpit.data.Voice.Meg, play = play, cut = cut, gone = { finish() })
        part = p
        audio.say(p)
    }

    /** The next sentence of a streamed reply: the cloud voice fetches its audio while this one plays. */
    override fun prefetch(text: String, lang: Lang, mood: Mood?) {
        if (text.isBlank()) return
        val (key, voice) = cloudVoice() ?: return
        cloud.prefetch(key, CloudSpeech.Say(SpokenForm.of(text), voice, mood ?: Mood.of(text)))
    }

    private fun speakNow(u: Utterance) {
        pending = u.onDone
        val e = tts ?: return finish()               // shut down while it waited: nothing to speak with
        // Latin-script Hinglish reads best with the Indian English voice; Devanagari needs the Hindi one.
        val want = if (u.text.any { it in 'ऀ'..'ॿ' }) HINDI else INDIAN_ENGLISH
        if (want != language) { e.language = want; language = want }
        e.setPitch(PITCH); e.setSpeechRate(if (u.lang == Lang.En) 1.0f else HINDI_RATE)
        arbiterSay(play = {
            val vol = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (duck) DUCKED else 1f) }
            // ERROR means no onDone will ever come: without this the turn would stay on screen and "Hey Meg" would never re-arm.
            if (e.speak(u.text, TextToSpeech.QUEUE_FLUSH, vol, "meg") != TextToSpeech.SUCCESS) finish()
        }, cut = { e.stop() })                      // stop() reports onStop, not onDone: the sentence is not over, it plays again
    }


    override fun stop() { cloudTurn = null; cloud.stop(); queue.drop(); tts?.stop(); part = null; audio.drop(dev.kuntal.cockpit.data.Voice.Meg); finish() }

    /** Safe when no engine was ever built. */
    /** Also finishes what she was saying, so the music is not left ducked and the turn's onDone still comes. */
    override fun shutdown() {
        cloudTurn = null; cloud.stop(); queue.drop(); tts?.let { it.stop(); it.shutdown() }; tts = null; engine++
        part = null; audio.drop(dev.kuntal.cockpit.data.Voice.Meg); audio.onDuck = {}; finish()   // the arbiter keeps nothing of her
    }

    private fun finish() {
        part?.let { part = null; audio.done(it) }
        pending?.let { pending = null; it() }
    }

    private companion object {
        const val DUCKED = 0.35f                    // her volume while Google Maps (or another app) speaks over her
        const val PITCH = 1.02f                     // a touch brighter than the stock voice
        const val HINDI_RATE = 0.97f                // Hindi and Hinglish read slightly slower to stay clear
        const val INIT_TIMEOUT_MS = 8_000L
        val HINDI = Locale("hi", "IN")
        val INDIAN_ENGLISH = Locale("en", "IN")
    }
}
