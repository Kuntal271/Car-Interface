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
 * Music ducks under her and comes back after. A line asked for while another still sounds waits for it ("Looking up Airport", then the
 * route's answer): each [Utterance] keeps its own sound and its own end, so the end of one never ends the other. Main thread, the
 * callbacks too.
 */
class MegSpeaker(
    private val ctx: Context,
    /** The key and voice to speak with now, or null for the phone's voice ([MegVoiceChoice.cloudVoice]). */
    private val cloudVoice: () -> Pair<String, CloudVoice>? = { null },
    /** Main thread, after each reply the cloud voice was asked for: null when it spoke, else why not (the phone's voice said it). */
    private val onCloud: (String?) -> Unit = {},
    cloudOf: (AudioAttributes) -> CloudSpeech = { CloudSpeech(it) },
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
    private var duck = false
    private val open = mutableListOf<Utterance>()               // asked for and not over yet, oldest first
    /** The online voice, when Settings > Meg picked one and the build has the key; the phone's voice otherwise or when it fails. */
    private val cloud = cloudOf(attrs)
    private var cloudTurn: Any? = null           // main thread: the reply the cloud voice is saying, so a late callback of an old one is ignored
    private var phoneSays: Pair<String, Utterance>? = null       // what the phone's voice is saying, by its id: a late end of a cut one is ignored
    private var ids = 0

    /** One line of hers, from [speak] until its [onDone] ran, on whichever voice says it. */
    private inner class Utterance(val text: String, val lang: Lang, val onDone: () -> Unit) {
        private var part: dev.kuntal.cockpit.data.AudioArbiter.Part? = null         // while the arbiter has it
        private var retried = false

        /** Over, heard or not: the next one may sound, then [onDone]. Once, however many ends are reported. */
        fun finish() {
            if (!open.remove(this)) return
            release()
            onDone()
        }

        /** Through the arbiter: [play] when it is her turn to speak, [cut] to stop the sound (it may be played again). */
        fun arbitrate(play: () -> Unit, cut: () -> Unit) {
            val p = dev.kuntal.cockpit.data.AudioArbiter.Part(dev.kuntal.cockpit.data.Voice.Meg, play = play, cut = cut, gone = { finish() })
            part = p
            audio.say(p)
        }

        private fun release() { part?.let { part = null; audio.done(it) } }

        /** The phone's voice says it: it asks the arbiter anew. */
        fun toPhone() { release(); queue.request(this, ::speakNow) }

        /** The cloud voice failed: the phone's says it, unless a newer line waits already ("Looking up" after the answer is wrong). */
        fun unsaid() { if (open.lastOrNull() === this) toPhone() else finish() }

        /** Its turn on the phone's voice. */
        fun sayOnPhone() {
            if (!queue.isStarting) {
                if (tts?.let(::taken) == true) return
                // Refused: no onDone will ever come, and without an end the turn would stay on screen and "Hey Meg" never re-arm. The
                // engine's app was updated or stopped, and Android does not bind it again: a new engine says it, once.
                if (retried) { finish(); return }
                retried = true
                failed()
            }
            prepare()
            // it waits for the engine first, then gives the audio back: what plays next may need the same engine
            val was = part
            part = null
            queue.request(this, ::speakNow)
            was?.let(audio::done)
        }

        private fun taken(e: TextToSpeech): Boolean {
            // Latin-script Hinglish reads best with the Indian English voice; Devanagari needs the Hindi one.
            val want = if (text.any { it in 'ऀ'..'ॿ' }) HINDI else INDIAN_ENGLISH
            if (want != language) { e.language = want; language = want }
            e.setPitch(PITCH); e.setSpeechRate(if (lang == Lang.En) 1.0f else HINDI_RATE)
            val vol = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (duck) DUCKED else 1f) }
            val id = "meg${++ids}"
            phoneSays = id to this
            return e.speak(text, TextToSpeech.QUEUE_FLUSH, vol, id) == TextToSpeech.SUCCESS
        }
    }
    // Speech asked for while the engine still starts (the first wake after boot) waited for nothing and was dropped: now it waits.
    private val queue = SpeakQueue<Utterance> { it.finish() }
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
                override fun onDone(id: String?) { main.post { ended(id) } }       // the arbiter lives on the main thread
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { ended(id) } }
            })
        }
    }

    private fun ended(id: String?) { phoneSays?.takeIf { it.first == id }?.let { phoneSays = null; it.second.finish() } }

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
        open += u
        val (key, voice) = cloudVoice() ?: return queue.request(u, ::speakNow)
        val say = CloudSpeech.Say(u.text, voice, mood ?: Mood.of(text))
        fun cloudSay() {
            val turn = Any().also { cloudTurn = it }
            cloud.speak(
                key, say,
                onDone = { main.post { onCloud(null); if (cloudTurn === turn) { cloudTurn = null; u.finish() } } },
                onFail = { why ->
                    main.post {
                        onCloud(why)                        // decides how long the cloud voice rests (MegVoiceChoice.said)
                        if (cloudTurn === turn) { cloudTurn = null; u.unsaid() }
                    }
                },
            )
        }
        // the cloud voice may have failed on the line before, while this one waited: it does not wait for the same failure
        u.arbitrate(play = { if (cloudVoice() == null) u.toPhone() else cloudSay() }, cut = { cloudTurn = null; cloud.stop(cut = true) })
    }

    /** The next sentence of a streamed reply: the cloud voice fetches its audio while this one plays. */
    override fun prefetch(text: String, lang: Lang, mood: Mood?) {
        if (text.isBlank()) return
        val (key, voice) = cloudVoice() ?: return
        cloud.prefetch(key, CloudSpeech.Say(SpokenForm.of(text), voice, mood ?: Mood.of(text)))
    }

    /** The engine runs: [u] waits for its turn with the arbiter. */
    private fun speakNow(u: Utterance) {
        // stop() reports onStop, not onDone: the sentence is not over, it plays again
        u.arbitrate(play = { u.sayOnPhone() }, cut = { phoneSays = null; tts?.stop() })
    }

    /** Silence, then every line's end: the one that sounded and those that waited behind it. */
    override fun stop() {
        val all = open.toList()
        open.clear()                                 // over already: what the queue and the arbiter drop below does not end them twice
        cloudTurn = null; phoneSays = null
        cloud.stop(); queue.drop(); tts?.stop()
        audio.drop(dev.kuntal.cockpit.data.Voice.Meg)
        all.forEach { it.onDone() }
    }

    /** Also finishes what she was saying, so the music is not left ducked and the turn's onDone still comes. Safe when no engine was built. */
    override fun shutdown() {
        audio.onDuck = {}                            // the arbiter keeps nothing of her
        stop()
        tts?.shutdown(); tts = null; engine++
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
