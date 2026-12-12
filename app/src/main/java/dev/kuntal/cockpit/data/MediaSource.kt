package dev.kuntal.cockpit.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/*
 * Media: the now-playing model and its controls. The real player is any app's MediaSession (source/SessionMediaSource, plan 3.7),
 * mapped by [SessionMapping]; with Demo data on, [MockMediaSource] plays a labelled demo queue through the pure [MediaReducer].
 */

data class Track(val title: String, val artist: String, val album: String, val durationSec: Int)
enum class RepeatMode { Off, All, One }
enum class MediaKind(val label: String) { Bluetooth("Bluetooth"), Usb("USB"), Radio("Radio"), Streaming("Streaming") }

data class MediaState(
    val kind: MediaKind = MediaKind.Bluetooth,
    val format: String? = null,                  // "FLAC · 44.1 kHz", when the player says
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val positionSec: Int = 0,
    val playing: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val demo: Boolean = false,
    val seekable: Boolean = true,                // false when the player does not offer seeking (many live streams)
) {
    val track: Track? get() = queue.getOrNull(index)
    /** Seeking needs a known length: a live stream (duration 0 / unknown) has nowhere to seek to, and the player does not offer it. */
    val canSeek: Boolean get() = seekable && (track?.durationSec ?: 0) > 0
    val remainingSec: Int get() = ((track?.durationSec ?: 0) - positionSec).coerceAtLeast(0)
    val progress: Double get() = track?.let { if (it.durationSec <= 0) 0.0 else (positionSec.toDouble() / it.durationSec).coerceIn(0.0, 1.0) } ?: 0.0
    val nowPlaying: NowPlaying?
        get() = track?.let { NowPlaying(it.title, it.artist, it.album, if (demo) "Demo audio" else kind.label, positionSec, it.durationSec, playing) }
}

@Suppress("TooManyFunctions")     // one function per player control the screens and Meg use
interface MediaSource {
    val state: StateFlow<MediaState?>             // null = nothing to show (no player known)
    fun play(); fun pause(); fun next(); fun prev()
    fun seekTo(sec: Int)
    fun select(index: Int)
    fun setShuffle(on: Boolean)
    fun cycleRepeat()
    fun setKind(kind: MediaKind)
    /** Sets repeat to [mode] (the Repeat button only cycles). */
    fun setRepeat(mode: RepeatMode) = Unit
    /** Thumbs up or down on the current song. False when the player offers neither (then nothing was sent). */
    fun like(up: Boolean): Boolean = false


    /** True when the system has not granted this app access to media sessions yet (the screen explains how). */
    val needsAccess: Boolean get() = false
}

/** [sec] forward (negative: back) from where it is; false when the player cannot seek (a live stream). */
fun MediaSource.seekBy(sec: Int): Boolean {
    val s = state.value?.takeIf { it.canSeek } ?: return false
    seekTo((s.positionSec + sec).coerceAtLeast(0))
    return true
}

fun MediaSource.toggle() { if (state.value?.playing == true) pause() else play() }

/** All media rules as pure functions of the state, so the mock, the tests and any future real player share them. */
object MediaReducer {
    fun advance(s: MediaState, dtSec: Int): MediaState {
        if (!s.playing || s.track == null || dtSec <= 0) return s
        var cur = s
        var left = dtSec
        var empty = 0                                   // tracks in a row that ended without using any time (zero length)
        while (left > 0 && cur.playing) {
            val remaining = cur.remainingSec
            when {
                left < remaining -> { cur = cur.copy(positionSec = cur.positionSec + left); left = 0 }
                // zero-length tracks (a live stream in the queue) on repeat, or a shuffle cycling among them, would loop forever
                remaining <= 0 && ++empty > s.queue.size -> left = 0
                else -> { empty = if (remaining > 0) 0 else empty; left -= remaining; cur = ended(cur) }
            }
        }
        return cur
    }

    /** The current track ran out: repeat one restarts it, otherwise the next one starts; the last track stops (or wraps on repeat all). */
    fun ended(s: MediaState): MediaState = when {
        s.repeat == RepeatMode.One -> s.copy(positionSec = 0)
        s.queue.size > 1 && (s.shuffle || s.index < s.queue.size - 1 || s.repeat == RepeatMode.All) -> next(s)
        else -> s.copy(positionSec = 0, playing = false)
    }

    fun next(s: MediaState): MediaState {
        if (s.queue.isEmpty()) return s
        val i = if (s.shuffle && s.queue.size > 1) shuffled(s) else (s.index + 1) % s.queue.size
        return s.copy(index = i, positionSec = 0)
    }

    /** Previous: past 3 s into a track it restarts it, as every player does. */
    fun prev(s: MediaState): MediaState {
        if (s.queue.isEmpty()) return s
        if (s.positionSec > 3) return s.copy(positionSec = 0)
        return s.copy(index = (s.index - 1 + s.queue.size) % s.queue.size, positionSec = 0)
    }

    /** Ignored without a known length: coercing into 0..0 used to throw a live stream back to its start. */
    fun seek(s: MediaState, sec: Int): MediaState = seekTarget(s, sec)?.let { s.copy(positionSec = it) } ?: s

    /** Where a seek to [sec] lands, in seconds, or null when [s] cannot seek ([MediaState.canSeek]). */
    fun seekTarget(s: MediaState?, sec: Int): Int? = s?.takeIf { it.canSeek }?.track?.let { sec.coerceIn(0, it.durationSec) }
    fun select(s: MediaState, i: Int): MediaState = if (i in s.queue.indices) s.copy(index = i, positionSec = 0, playing = true) else s

    fun repeatNext(r: RepeatMode) = when (r) { RepeatMode.Off -> RepeatMode.All; RepeatMode.All -> RepeatMode.One; RepeatMode.One -> RepeatMode.Off }

    /** Deterministic "random" next index (never the current one): same queue, same position, same answer. */
    private fun shuffled(s: MediaState): Int {
        val r = Random(s.index * 7919L + s.queue.size).nextInt(s.queue.size - 1)
        return if (r >= s.index) r + 1 else r
    }
}

/** The demo library. Fictional listing, shown only with the Demo data marker. */
object DemoLibrary {
    val QUEUE = listOf(
        Track("Midnight City", "M83", "Hurry Up, We're Dreaming", 243),
        Track("Genesis", "Justice", "Cross", 235),
        Track("Nightcall", "Kavinsky", "OutRun", 258),
        Track("Resonance", "HOME", "Odyssey", 212),
        Track("A Real Hero", "College & Electric Youth", "Drive OST", 270),
        Track("Tech Noir", "Gunship", "Gunship", 322),
        Track("Sunset", "The Midnight", "Endless Summer", 251),
        Track("Neon Lights", "Dance With The Dead", "Loved to Death", 228),
        Track("Turbo Killer", "Carpenter Brut", "Trilogy", 298),
        Track("The Chase", "Com Truise", "Galactic Melt", 244),
        Track("Miami Disco", "Perturbator", "Dangerous Days", 301),
        Track("Rooftops", "Lost Frequencies", "Less Is More", 218),
    )
    fun state(playing: Boolean = true, positionSec: Int = 0, kind: MediaKind = MediaKind.Bluetooth) =
        MediaState(kind = kind, format = formatOf(kind), queue = QUEUE, index = 0, positionSec = positionSec, playing = playing, demo = true)

    fun formatOf(kind: MediaKind): String? = when (kind) {
        MediaKind.Bluetooth -> "FLAC \u00B7 44.1 kHz"; MediaKind.Usb -> "MP3 \u00B7 320 kbps"; MediaKind.Streaming -> "AAC \u00B7 256 kbps"; MediaKind.Radio -> null
    }
}

/** A player that plays nothing: a deterministic in-memory state machine. [tick] advances time by whole seconds (the app calls it once a second). */
class MockMediaSource(initial: MediaState = DemoLibrary.state(playing = true, positionSec = 92)) : MediaSource {
    private val s = MutableStateFlow<MediaState?>(initial)
    override val state: StateFlow<MediaState?> = s.asStateFlow()

    private fun edit(f: (MediaState) -> MediaState) = s.update { it?.let(f) }
    fun tick(dtSec: Int = 1) = edit { MediaReducer.advance(it, dtSec) }

    /** Runs [tick] once a second for as long as the caller's coroutine lives. */
    suspend fun run() { while (true) { delay(1_000); tick(1) } }

    override fun play() = edit { it.copy(playing = it.track != null) }
    override fun pause() = edit { it.copy(playing = false) }
    override fun next() = edit { MediaReducer.next(it) }
    override fun prev() = edit { MediaReducer.prev(it) }
    override fun seekTo(sec: Int) = edit { MediaReducer.seek(it, sec) }
    override fun select(index: Int) = edit { MediaReducer.select(it, index) }
    override fun setShuffle(on: Boolean) = edit { it.copy(shuffle = on) }
    override fun cycleRepeat() = edit { it.copy(repeat = MediaReducer.repeatNext(it.repeat)) }
    override fun setRepeat(mode: RepeatMode) = edit { it.copy(repeat = mode) }
    // The demo has no library to keep a like in; a thumbs down skips, as YouTube Music does.
    override fun like(up: Boolean): Boolean {
        if (!up) next()
        return true
    }
    override fun setKind(kind: MediaKind) = edit { it.copy(kind = kind, format = DemoLibrary.formatOf(kind)) }
}

/**
 * What the platform session API lacks, sent the way the androidx (compat / media3) session library on the player side understands it:
 * shuffle and repeat as its custom actions, and like / dislike as the player's own custom action when it offers one (YouTube Music
 * lists thumbs up / down for Android Auto) or a thumb rating. Pure, so the choice is a JVM test.
 */
object PlayerActions {
    const val SET_SHUFFLE = "android.support.v4.media.session.action.SET_SHUFFLE_MODE"
    const val ARG_SHUFFLE = "android.support.v4.media.session.action.ARGUMENT_SHUFFLE_MODE"
    const val SET_REPEAT = "android.support.v4.media.session.action.SET_REPEAT_MODE"
    const val ARG_REPEAT = "android.support.v4.media.session.action.ARGUMENT_REPEAT_MODE"
    private const val SHUFFLE_NONE = 0
    private const val SHUFFLE_ALL = 1
    private const val REPEAT_NONE = 0
    private const val REPEAT_ONE = 1
    private const val REPEAT_ALL = 2

    fun shuffleArg(on: Boolean) = if (on) SHUFFLE_ALL else SHUFFLE_NONE
    fun repeatArg(mode: RepeatMode) = when (mode) { RepeatMode.Off -> REPEAT_NONE; RepeatMode.One -> REPEAT_ONE; RepeatMode.All -> REPEAT_ALL }

    /**
     * The player's own like ([up]) or dislike action among its custom actions, given as (action id, label) pairs; null when it offers
     * none. A "remove like" / "undo" action is never taken for a like.
     */
    fun likeAction(actions: List<Pair<String, String>>, up: Boolean): String? {
        val words = if (up) listOf("thumbs_up", "thumb_up", "thumbsup", "thumbs up", "like", "favorite", "favourite", "heart")
        else listOf("thumbs_down", "thumb_down", "thumbsdown", "thumbs down", "dislike")
        return actions.firstOrNull { (id, label) ->
            val text = "$id $label".lowercase()
            words.any { it in text } && (up.not() || "dislike" !in text) && listOf("remove", "undo", "un-like", "unlike").none { it in text }
        }?.first
    }
}

/** m:ss, and the "remaining" form with a real minus sign. */
object MediaFmt {
    fun clock(sec: Int): String = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
    fun remaining(sec: Int): String = "\u2212" + clock(sec)
}

/** One media session as plain values (the Android adapter fills it), so the mapping below runs in JVM tests. Times in ms. */
data class SessionSnapshot(
    val pkg: String,
    val title: String?, val artist: String?, val album: String?,
    val durationMs: Long, val positionMs: Long, val playing: Boolean,
    val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.Off,
    val queue: List<Pair<String, String>> = emptyList(),     // (title, subtitle) of the player's queue, if it shares one
    val activeQueueIndex: Int = -1,
    val seekable: Boolean = true,                            // the player lists ACTION_SEEK_TO
)

/** A real player's session as the app's [MediaState]. Null when there is nothing to show (no title). */
object SessionMapping {
    private const val MS_PER_SEC = 1000L
    /** Longer than this is a player's "unknown" (some send Long.MAX_VALUE), shown as a stream without a length: 100 hours. */
    const val MAX_DURATION_SEC = 360_000

    /** Milliseconds to whole seconds, clamped to 0..Int.MAX_VALUE (a plain toInt() wrapped Long.MAX_VALUE to a random length). */
    private fun seconds(ms: Long): Int = (ms / MS_PER_SEC).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    fun kindOf(pkg: String): MediaKind = when {
        "bluetooth" in pkg || "bt" in pkg.split('.') -> MediaKind.Bluetooth
        "radio" in pkg || "fm" in pkg.split('.') -> MediaKind.Radio
        "usb" in pkg -> MediaKind.Usb
        else -> MediaKind.Streaming
    }

    fun toState(s: SessionSnapshot?): MediaState? {
        if (s == null || s.title.isNullOrBlank()) return null
        val cur = Track(s.title, s.artist.orEmpty(), s.album.orEmpty(), seconds(s.durationMs).let { if (it > MAX_DURATION_SEC) 0 else it })
        val useQueue = s.activeQueueIndex in s.queue.indices
        val queue = if (useQueue) s.queue.mapIndexed { i, (t, sub) -> if (i == s.activeQueueIndex) cur else Track(t, sub, "", 0) } else listOf(cur)
        val pos = seconds(s.positionMs).let { if (cur.durationSec > 0) it.coerceIn(0, cur.durationSec) else it.coerceAtLeast(0) }
        return MediaState(
            kind = kindOf(s.pkg), format = null, queue = queue, index = if (useQueue) s.activeQueueIndex else 0,
            positionSec = pos, playing = s.playing, shuffle = s.shuffle, repeat = s.repeat, demo = false, seekable = s.seekable,
        )
    }

    /** Where a playing track is now: the last reported position moved on by the time since, at the reported speed. */
    fun positionNow(reportedMs: Long, reportedAtMs: Long, nowMs: Long, speed: Float, playing: Boolean): Long =
        if (!playing || reportedAtMs <= 0 || !speed.isFinite()) reportedMs
        else (reportedMs + (nowMs - reportedAtMs).coerceAtLeast(0) * speed.toDouble()).coerceIn(0.0, Long.MAX_VALUE.toDouble()).toLong()
}

/**
 * The life of a media-session watcher whose system grant (notification-listener access) can be given and taken away while the app
 * runs. Pure control flow over the four platform steps, so JVM tests can revoke and re-grant at will:
 *  - [register] subscribes and returns false while access is refused; it is retried every [tickMs] until it works.
 *  - once registered, [onTick] runs every [tickMs], and every [checkEvery] ticks [stillAllowed] asks the system again. Revoking access
 *    does not tell the app; it only makes the next session query throw, so without this check the screen kept a stale player. A
 *    SecurityException out of [onTick] counts as the same answer.
 *  - on revocation (or when [run]'s coroutine ends) [release] drops the subscription; [onLost] then clears the state (no source,
 *    the screen asks for access again) and the loop goes back to waiting for the grant, so turning it back on (on resume or
 *    later) picks the player up again with no restart.
 */
object SessionAccess {
    const val CHECK_EVERY = 5

    suspend fun run(
        register: () -> Boolean, stillAllowed: () -> Boolean, onTick: () -> Unit, release: () -> Unit, onLost: () -> Unit,
        onGranted: () -> Unit, tickMs: Long = 1_000L, checkEvery: Int = CHECK_EVERY,
    ) {
        while (true) {
            while (!register()) { onLost(); delay(tickMs) }
            onGranted()
            try { serve(stillAllowed, onTick, tickMs, checkEvery) } finally { release() }
            onLost()
        }
    }

    /** Ticks until the grant is gone (the periodic check says so, or a tick runs into it with a SecurityException). */
    private suspend fun serve(stillAllowed: () -> Boolean, onTick: () -> Unit, tickMs: Long, checkEvery: Int) {
        var tick = 0
        while (++tick % checkEvery != 0 || stillAllowed()) {
            delay(tickMs)
            try { onTick() } catch (_: SecurityException) { return }
        }
    }
}
