package dev.kuntal.cockpit

import android.content.Context
import android.media.AudioManager
import dev.kuntal.cockpit.data.CarryOn
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.songPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * "Music carries on" (round four, [CarryOn]): keeps whether music played, and when it was last heard, as the drive goes; at the first
 * start of the next drive (a new process on the unit) it sends one play to the app that played last, through the media source (the
 * session, else a media key), opening nothing. It looks once a second while the switch is on; the start is decided once.
 * Started by CockpitCore beside [GoodStartWatch].
 */
class CarryOnWatch(
    private val store: Store,
    private val feed: Feed,
    private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
) {
    /** Where the last drive's music is kept between processes. */
    interface Store {
        fun read(): CarryOn.Last?
        fun write(last: CarryOn.Last)
    }

    /** What it reads each time it looks. */
    interface Feed {
        val state: VehicleUiState?
        val settings: Settings
        /** The real players (null for the demo's invented one, or none). */
        val media: MediaSource?
        /** Some app's music sounds now (not Meg, not the engine sound). */
        val music: Boolean
        val inCall: Boolean
        val reversing: Boolean
        /** Meg's hello of the day may still come, or she is talking: the music waits. */
        val helloFirst: Boolean
        val volume: Int
        val volumeMax: Int
        fun setVolume(level: Int)
    }

    /** The last drive's, read before this drive writes over it. */
    private val last = store.read()
    private var since = -1L
    private var sentAt = -1L
    private var done = false
    private var kept: Boolean? = null
    private var keptAt = 0L

    fun start(scope: CoroutineScope): Job = scope.launch {
        while (isActive) { tick(); delay(CarWatch.TICK_MS) }
    }

    /** One look: decides at the start, then notes whether music plays now for the next drive. Switched off, it asks Android nothing. */
    fun tick() {
        if (!feed.settings.carryOnMusic) { done = true; return }
        decide()
        keep()
    }

    private fun decide() {
        if (done) return
        val t = elapsed()
        if (sentAt >= 0) { done = CarryOn.after(t - sentAt, feed.music); return }
        val s = feed.state
        since = if (s == null || !running(s)) -1L else if (since < 0) t else since
        val m = feed.media
        val moment = CarryOn.Moment(
            feed.settings.carryOnMusic, last, wall(), if (since < 0) -1L else t - since, fired = false,
            inCall = feed.inCall, playing = feed.music || m?.current()?.playing == true, reversing = feed.reversing,
            touched = m?.driverTouched == true, helloFirst = feed.helloFirst,
        )
        when (CarryOn.step(moment)) {
            CarryOn.Step.Wait -> Unit
            CarryOn.Step.Never -> done = true
            CarryOn.Step.Play -> {
                val v = CarryOn.volume(feed.volume, feed.volumeMax)
                if (v != feed.volume) feed.setVolume(v)
                m?.play()
                sentAt = t
            }
        }
    }

    /** Whether music plays, kept when it changes, and once a minute while it plays (so its time is the drive's end). */
    private fun keep() {
        val on = feed.music || feed.media?.current()?.playing == true
        val now = wall()
        // Silence says nothing about the last drive until this one's start is decided: the process may be started again before that.
        // Nor is music dated by a clock that is not set yet.
        val unsure = if (on) !WallClock.plausible(now) else !done
        if (unsure) return
        if (on == kept && (!on || now - keptAt in 0 until KEEP_EVERY_MS)) return
        kept = on; keptAt = now
        store.write(CarryOn.Last(on, now))
    }

    /** The engine runs, as for the hello ([GoodStartWatch]): rpm, or the GPS as the source (the unit starts with the ignition). */
    private fun running(s: VehicleUiState) = (s.link == Link.Connected || s.link == Link.Simulated) &&
        ((s.sample?.rpm ?: 0.0) > 0 || s.sourceKey == Settings.GPS_KEY)

    companion object {
        private const val KEEP_EVERY_MS = 60_000L
        private const val PREFS = "carry_on"
        private const val PLAYING = "playing"
        private const val AT = "at"

        fun of(
            ctx: Context, state: () -> VehicleUiState?, settings: () -> Settings, data: () -> CockpitData, reversing: () -> Boolean,
        ): CarryOnWatch {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val am = ctx.getSystemService(AudioManager::class.java)
            val store = object : Store {
                override fun read() = if (prefs.contains(AT)) CarryOn.Last(prefs.getBoolean(PLAYING, false), prefs.getLong(AT, 0)) else null
                override fun write(last: CarryOn.Last) { prefs.edit().putBoolean(PLAYING, last.playing).putLong(AT, last.atMs).apply() }
            }
            return CarryOnWatch(store, object : Feed {
                override val state get() = state()
                override val settings get() = settings()
                override val media get() = data().media?.takeIf { it !is MockMediaSource }
                override val music get() = songPlaying(am)
                override val inCall get() = am?.mode == AudioManager.MODE_IN_CALL || am?.mode == AudioManager.MODE_IN_COMMUNICATION
                override val reversing get() = reversing()
                override val helloFirst get() = (settings().goodStart && !GoodStartWatch.doneToday(ctx)) ||
                    Meg.current()?.let { it.host != null && !it.canAnnounce } == true
                override val volume get() = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                override val volumeMax get() = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                override fun setVolume(level: Int) { runCatching { am?.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) } }
            })
        }
    }
}
