package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Something that reads a line out loud: the phone's TextToSpeech on the unit, a list in tests. Main thread. */
interface NavSpeaker {
    fun say(text: String)
    /**
     * [text] through Cockpit's audio arbiter: [urgent] (the turn is now) cuts into Meg, otherwise it waits for her sentence; [fresh]
     * false by then and it is dropped unsaid. Speakers without an arbiter just say it.
     */
    fun say(text: String, urgent: Boolean, fresh: () -> Boolean) = say(text)
    /** Whether a Hindi voice is on the unit to say Hinglish directions with; false until known. */
    val hindi: Boolean get() = false
    /** True while lines cannot be spoken: no speech engine on the unit, or one that does not answer. */
    val failed: StateFlow<Boolean> get() = NEVER_FAILED
    /** The lines from now on are Hinglish ([hinglish]) or English: the voice to say them with. */
    fun lang(hinglish: Boolean) = Unit
    fun stop()
    fun shutdown()
}

private val NEVER_FAILED: StateFlow<Boolean> = MutableStateFlow(false)

/**
 * The open navigation's voice: every navigation state goes through [NavPrompts], and what it says is read out unless the driver
 * muted it. The prompts keep counting while muted, so unmuting does not blurt out a band that went by in silence. The mute is kept
 * in [prefs] so it survives a restart. Main thread.
 */
class NavVoice(
    private val prefs: SharedPreferences?,
    private val speaker: NavSpeaker,
    private val speedMps: () -> Double?,
    private val miles: () -> Boolean,
    private val directions: () -> dev.kuntal.cockpit.data.DirectionsLang = { dev.kuntal.cockpit.data.DirectionsLang.AsISpeak },
) {
    private val prompts = NavPrompts().also { p ->
        p.hinglish = { dev.kuntal.cockpit.data.NavHinglish.wanted(directions(), dev.kuntal.cockpit.data.DriverLang.last, speaker.hindi) }
    }

    /** Whether the lines are Hinglish now (the driver's language, with a Hindi voice on the unit). */
    val hinglish: Boolean get() = prompts.hinglish()
    private var lines = 0
    private val _muted = MutableStateFlow(read())
    val muted: StateFlow<Boolean> = _muted
    /** The directions cannot be spoken now ([NavSpeaker.failed]): the map says so. */
    val failed: StateFlow<Boolean> get() = speaker.failed

    /** The navigator's [dev.kuntal.cockpit.data.ArrivalTime], so the time said matches the time shown. */
    var arrival: dev.kuntal.cockpit.data.ArrivalTime = dev.kuntal.cockpit.data.ArrivalTime.ROUTER
        set(v) { field = v; prompts.arrival = { s -> v.shown(s, System.currentTimeMillis()) } }

    /** Our route starts while Google Maps' own could not be ended: said with the opening line, as a line after it would cut it off. */
    var googleToo = false

    fun on(state: NavState) {
        val turn = prompts.on(state, speedMps(), miles()) ?: return
        val too = if (hinglish) dev.kuntal.cockpit.data.NavHinglish.GOOGLE_TOO else NavPrompts.GOOGLE_TOO
        val line = if (googleToo) "$turn. $too" else turn
        googleToo = false
        speaker.lang(prompts.hinglish())
        val step = prompts.step
        // stale once the car is on another step (it talked past the turn) or another line came: never said late
        val gen = ++lines
        if (!_muted.value) speaker.say(line, urgent = prompts.lastWasNow, fresh = { gen == lines && prompts.step == step })
    }

    /** A line of the drive that no navigation state carries (a stop reached, item 14): said like a turn line, unless muted. */
    fun tell(line: String) {
        speaker.lang(prompts.hinglish())
        val gen = ++lines
        if (!_muted.value) speaker.say(line, urgent = false, fresh = { gen == lines })
    }

    fun toggle() {
        val m = !_muted.value
        _muted.value = m
        prefs?.edit()?.putBoolean(KEY_MUTED, m)?.apply()
        if (m) speaker.stop()                       // the driver pressed mute because it is talking: stop mid-sentence
    }

    fun shutdown() = speaker.shutdown()

    /** An older build may have left another type under the key: that reads as not muted rather than crashing the launcher. */
    private fun read() = try { prefs?.getBoolean(KEY_MUTED, false) ?: false } catch (_: ClassCastException) { false }

    companion object {
        const val KEY_MUTED = "nav.voice.muted"
    }
}

/**
 * The phone's own TextToSpeech, with the navigation-guidance audio usage so the car's audio routes it like any sat-nav, and transient
 * focus that lets music duck under it and come back. Built on the first line, not at start: most drives never use our navigation.
 * A newer line cuts off an older one (QUEUE_FLUSH): the car has moved on, the older one is stale. Nothing is said during a call.
 */
class TtsNavSpeaker(private val ctx: Context) : NavSpeaker {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    // Focus is the shared arbiter's (team media, data/AudioArbiter.kt): one hold with Meg, a prompt waits for her sentence or cuts
    // in when the turn is now, a stale one is dropped, and Google Maps' voice makes it quieter.
    private val audio = CockpitAudio.of(ctx)
    /** One line to say. [retried]: the engine would not take it, and it waits for the new one built in its place. */
    private class Line(val text: String, val fresh: () -> Boolean) {
        var part: dev.kuntal.cockpit.data.AudioArbiter.Part? = null
        var retried = false
    }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var engine = 0                          // bumps with every engine, so a late start callback of a shut one is ignored
    private var waiting: Line? = null               // the line asked for while the engine still starts
    private var spoken: Locale? = null              // what the engine is set to: setting it again is several calls into its process
    private val _failed = MutableStateFlow(false)
    override val failed: StateFlow<Boolean> = _failed
    // The id of the line being said. The focus is given back only when the latest line ends, not when a newer one cut an old one off.
    private val latest = AtomicInteger()

    private val inCall get() = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION

    override fun say(text: String) = say(text, urgent = false, fresh = { true })

    override fun say(text: String, urgent: Boolean, fresh: () -> Boolean) {
        if (inCall) return
        val line = Line(text, fresh)
        val p = dev.kuntal.cockpit.data.AudioArbiter.Part(
            dev.kuntal.cockpit.data.Voice.Nav, urgent, fresh, play = { sayNow(line) }, cut = { waiting = null; tts?.stop() },
        )
        line.part = p
        audio.say(p)
    }

    private fun sayNow(line: Line) {
        val e = tts ?: create().also { tts = it }
        if (!ready) { waiting = line; return }
        speak(e, line)
    }

    private fun create(): TextToSpeech {
        val gen = ++engine
        spoken = null
        // One that never reports back (its app is being updated, or hangs as it starts) has failed: the line waiting for it held the
        // audio, so Meg was silent and the music low for the rest of the route.
        main.postDelayed({ if (gen == engine && !ready) started(gen, TextToSpeech.ERROR) }, START_MS)
        return TextToSpeech(ctx.applicationContext) { status -> main.post { started(gen, status) } }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) = ended(id)
                override fun onStop(id: String?, interrupted: Boolean) = ended(id)
                @Deprecated("Deprecated in Java") override fun onError(id: String?) = ended(id)
            })
        }
    }

    private fun started(gen: Int, status: Int) {
        val e = tts?.takeIf { gen == engine } ?: return      // shut down before it was ready
        ready = status == TextToSpeech.SUCCESS
        val line = waiting
        waiting = null
        if (ready) {
            e.setAudioAttributes(attrs)
            // a Hindi voice for Hinglish directions, when the engine has one installed; else they stay English
            hindiOk = runCatching { e.isLanguageAvailable(HINDI) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            // a start takes seconds: a turn that went by meanwhile is not said late
            if (line != null) { if (line.fresh()) speak(e, line) else line.part?.let(audio::done) }
        } else {
            runCatching { e.shutdown() }                     // no engine (none installed, or it crashed): the next line tries again
            tts = null
            _failed.value = true
            // The line that waited for it cannot be said: it is over, so Meg and the music are not held behind it (drive finding 34).
            line?.part?.let(audio::done)
        }
    }

    @Volatile private var hindiOk = false
    @Volatile private var inHindi = false
    override val hindi: Boolean get() = hindiOk
    override fun lang(hinglish: Boolean) { inHindi = hinglish }

    private fun speak(e: TextToSpeech, line: Line) {
        // Asked again as it is about to sound: a call may have started while the line waited behind Meg, another app or the engine.
        if (inCall) { line.part?.let(audio::done); return }
        val want = if (inHindi && hindiOk) HINDI else ctx.resources.configuration.locales[0]
        // remembered only when the engine took it: a voice installed later is picked up by the next line
        if (want != spoken) spoken = want.takeIf { l -> runCatching { e.setLanguage(l) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false) }
        val id = latest.incrementAndGet().toString()
        speaking = id to line.part
        val vol = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (audio.ducked) DUCKED else 1f) }
        val taken = e.speak(line.text, TextToSpeech.QUEUE_FLUSH, vol, id) == TextToSpeech.SUCCESS
        _failed.value = !taken && line.retried
        if (!taken && !line.retried) {
            // Its app was updated or stopped: Android does not bind it again, and it refuses every line from now on. A new engine
            // says this line, still the arbiter's playing part, once; if that one refuses too, the line is over.
            line.retried = true
            runCatching { e.shutdown() }
            ready = false
            waiting = line
            tts = create()
            return
        }
        if (!taken) ended(id)
        // An engine that dies mid-line calls nothing back: the line is over by this time whatever happened (finding 34).
        guard?.let(main::removeCallbacks)
        guard = Runnable { ended(id) }.also { main.postDelayed(it, LINE_MS + line.text.length * PER_CHAR_MS) }
    }

    /** Ends the line being said if the engine never says it did ([speak]); taken down with the next line, [stop] and [shutdown]. */
    private var guard: Runnable? = null

    /** Any thread (TextToSpeech calls back on a binder thread); giving focus back is safe from there. */
    private fun ended(id: String?) {
        val (sid, p) = speaking
        if (id == sid && id == latest.get().toString()) main.post { p?.let(audio::done) }      // the arbiter is main-thread
    }

    /** The utterance id being said and the arbiter's part it belongs to (a part played again after a pause gets a new id). */
    @Volatile private var speaking: Pair<String, dev.kuntal.cockpit.data.AudioArbiter.Part?> = "" to null

    override fun stop() {
        guard?.let(main::removeCallbacks)
        guard = null
        waiting = null
        tts?.stop()
        audio.drop(dev.kuntal.cockpit.data.Voice.Nav)
    }

    private companion object {
        const val DUCKED = 0.35f
        val HINDI: Locale = Locale("hi", "IN")
        const val START_MS = 8_000L                    // as Meg's engine gets (MegSpeaker)
        const val LINE_MS = 8_000L                     // the longest a direction takes, with room: about 2.5 words a second
        const val PER_CHAR_MS = 120L
    }

    /** Safe when no engine was ever built. */
    override fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
        engine++
    }
}
