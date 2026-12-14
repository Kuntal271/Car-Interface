package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicInteger

/** Something that reads a line out loud: the phone's TextToSpeech on the unit, a list in tests. Main thread. */
interface NavSpeaker {
    fun say(text: String)
    fun stop()
    fun shutdown()
}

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
) {
    private val prompts = NavPrompts()
    private val _muted = MutableStateFlow(read())
    val muted: StateFlow<Boolean> = _muted

    fun on(state: NavState) {
        val line = prompts.on(state, speedMps(), miles()) ?: return
        if (!_muted.value) speaker.say(line)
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
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var engine = 0                          // bumps with every engine, so a late start callback of a shut one is ignored
    private var waiting: String? = null             // the line asked for while the engine still starts
    // The id of the line being said. The focus is given back only when the latest line ends, not when a newer one cut an old one off.
    private val latest = AtomicInteger()

    override fun say(text: String) {
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION) return
        val e = tts ?: create().also { tts = it }
        if (!ready) { waiting = text; return }
        speak(e, text)
    }

    private fun create(): TextToSpeech {
        val gen = ++engine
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
        if (ready) {
            e.setAudioAttributes(attrs)
            e.language = ctx.resources.configuration.locales[0]
            waiting?.let { speak(e, it) }
        } else {
            e.shutdown()                                     // no engine (none installed, or it crashed): the next line tries again
            tts = null
        }
        waiting = null
    }

    private fun speak(e: TextToSpeech, text: String) {
        val id = latest.incrementAndGet().toString()
        am.requestAudioFocus(focus)
        if (e.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) ended(id)
    }

    /** Any thread (TextToSpeech calls back on a binder thread); giving focus back is safe from there. */
    private fun ended(id: String?) {
        if (id == latest.get().toString()) am.abandonAudioFocusRequest(focus)
    }

    override fun stop() {
        waiting = null
        tts?.stop()
        am.abandonAudioFocusRequest(focus)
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
