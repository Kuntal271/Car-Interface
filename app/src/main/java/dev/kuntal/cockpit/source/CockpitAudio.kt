package dev.kuntal.cockpit.source

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.FocusPort
import dev.kuntal.cockpit.data.Later
import dev.kuntal.cockpit.data.OtherApp
import dev.kuntal.cockpit.data.Voice

/**
 * The one [AudioArbiter] for Cockpit's voices in this process, over the platform's audio focus: Meg (USAGE_ASSISTANT) and the
 * turn prompts (USAGE_ASSISTANCE_NAVIGATION_GUIDANCE) share one focus holder and one listener, so the music ducks once while either
 * speaks and other apps' focus changes reach both. Main thread. Holds nothing while both voices are quiet: no thread, no focus.
 */
class CockpitAudio private constructor(private val app: Context) {
    private val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())

    // One listener for both voices: the focus stack knows Cockpit as one client, so a second request (Meg joining a prompt) keeps
    // the focus already held instead of stacking a new entry that would duck the music a second time.
    private val listener = AudioManager.OnAudioFocusChangeListener { change -> main.post { other(change)?.let(arbiter::other) } }

    private fun request(usage: Int): AudioFocusRequest {
        val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        // Speech must not be ducked by the system behind our back (it would be missed): the duck comes to us, and we lower it ourselves
        return AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(listener, main).build()
    }

    private val megFocus = request(AudioAttributes.USAGE_ASSISTANT)
    private val navFocus = request(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    private var held: AudioFocusRequest? = null

    private val port = object : FocusPort {
        override fun request(voice: Voice): Boolean {
            val r = if (voice == Voice.Meg) megFocus else navFocus
            val ok = runCatching { am.requestAudioFocus(r) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (ok) held = r
            return ok
        }
        override fun abandon() { held?.let { runCatching { am.abandonAudioFocusRequest(it) } }; held = null }
    }

    val arbiter = AudioArbiter(port, Later { ms, run -> val r = Runnable(run); main.postDelayed(r, ms); { main.removeCallbacks(r) } })

    companion object {
        @Volatile private var one: CockpitAudio? = null

        /** The process's arbiter (created on first use, on the main thread). */
        fun of(ctx: Context): AudioArbiter {
            val app = ctx.applicationContext
            // A new application (each Robolectric test has its own) gets a new arbiter: nothing of the old one's audio is reused.
            return synchronized(this) { one?.takeIf { it.app === app } ?: CockpitAudio(app).also { one = it } }.arbiter
        }

        /** The platform's focus change as the arbiter's; null for what it does not act on. */
        fun other(change: Int): OtherApp? = when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> OtherApp.Gain
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> OtherApp.Duck
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> OtherApp.Pause
            AudioManager.AUDIOFOCUS_LOSS -> OtherApp.Lost
            else -> null
        }

        /** Tests: a fresh arbiter for the next test (nothing in it runs on its own). */
        internal fun reset() { one = null }
    }
}
