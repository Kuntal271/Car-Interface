package dev.kuntal.cockpit.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    val app: String? = null,                     // the player app's name ("YouTube Music"), for a real session
    val art: Artwork? = null,                    // the current track's cover, only ever the one sent with this track's metadata
    val error: String? = null,                   // the player's own words when it stopped on an error ("No connection")
    val pkg: String? = null,                     // the player app's package, for a real session
    val ad: Boolean = false,                     // the player says an advertisement is playing
    val canLike: Boolean = false,                // the player takes a thumbs up / down for this song
    val liked: Boolean = false,                  // the player says this song is liked (its rating, or its own "Undo like" button)
) {
    val track: Track? get() = queue.getOrNull(index)
    /** Seeking needs a known length: a live stream (duration 0 / unknown) has nowhere to seek to, and the player does not offer it. */
    val canSeek: Boolean get() = seekable && (track?.durationSec ?: 0) > 0
    val remainingSec: Int get() = ((track?.durationSec ?: 0) - positionSec).coerceAtLeast(0)
    val progress: Double get() = track?.let { if (it.durationSec <= 0) 0.0 else (positionSec.toDouble() / it.durationSec).coerceIn(0.0, 1.0) } ?: 0.0
    val nowPlaying: NowPlaying?
        get() = track?.let { NowPlaying(it.title, it.artist, it.album, source, positionSec, it.durationSec, playing) }
    /** Where the sound comes from, as a person would say it: the player app by name when it is known. */
    val source: String get() = if (demo) "Demo audio" else app?.takeIf { it.isNotBlank() } ?: kind.label
}

/**
 * A cover as plain pixels (ARGB, row by row), so the data layer stays free of Android types. It travels inside the [MediaState] of
 * the track it was sent with: a new track without a cover shows the placeholder, never the last track's picture. Compared by
 * identity: the same cover is the same object for as long as the track lasts.
 */
class Artwork(val width: Int, val height: Int, val argb: IntArray) {
    init { require(width > 0 && height > 0 && argb.size == width * height) { "bad artwork ${width}x$height/${argb.size}" } }

    companion object {
        /** The longest side kept: the Media screen draws the cover at 290 px of the 1280 x 800 canvas (about 390 real pixels). */
        const val MAX_SIDE = 384

        /** [w] x [h] scaled to fit [MAX_SIDE] on its longer side, keeping the shape; never below 1 px. */
        fun fit(w: Int, h: Int): Pair<Int, Int> {
            if (w <= 0 || h <= 0) return 0 to 0
            val big = maxOf(w, h)
            if (big <= MAX_SIDE) return w to h
            return maxOf(1, (w.toLong() * MAX_SIDE / big).toInt()) to maxOf(1, (h.toLong() * MAX_SIDE / big).toInt())
        }
    }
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
    /**
     * Plays what [query] finds in this player's own search ("Kesariya", "lofi beats"), without bringing the player to the front.
     * False when there is no player or it does not offer search (then nothing was sent).
     */
    fun playSearch(query: String): Boolean = false
    /** Thumbs up or down on the current song. False when the player offers neither (then nothing was sent). */
    fun like(up: Boolean): Boolean = false
    /** Takes the like off the current song (the thumbs up tapped again). False when the player offers no way to. */
    fun unlike(): Boolean = false


    /**
     * Play, pause, next and previous still work with no session to talk to (access not given, or a build without the listener):
     * they go out as the system's media keys, which Android hands to the app that played last. True while that is the way. A flow,
     * because a player that says no title changes it while [state] stays null.
     */
    val keysReach: StateFlow<Boolean> get() = AlwaysFalse
    val keyFallback: Boolean get() = keysReach.value
    /** True when this build cannot read other apps' players at all (the phone demo without the listener): no access to ask for. */
    val sessionsUnavailable: Boolean get() = false
    /** The driver sent a control through Cockpit since it started (a tap or Meg): music that carries on must not cut in then. */
    val driverTouched: Boolean get() = false
    /** Some app is playing sound right now, as the system says (needs no session access). */
    fun soundPlaying(): Boolean = false
    /** The play / pause key: a toggle for when the playing state is not known (no session); otherwise as [toggle]. */
    fun playPause() = toggle()

    /** True while the system has not granted this app access to media sessions (the screen explains how). A flow, so the screen
     *  leaves the "allow access" card the moment access is given, even when nothing is playing yet. */
    val accessNeeded: StateFlow<Boolean> get() = AlwaysFalse
    val needsAccess: Boolean get() = accessNeeded.value

    /**
     * [state] with the position brought up to now. A real player's position only ticks while someone collects [state]; a reader of
     * `state.value` that acts on the position (Meg's "skip 30 seconds" while another app is in front) asks here instead.
     */
    fun current(): MediaState? = state.value
}

private val AlwaysFalse: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

/** [sec] forward (negative: back) from where it is; false when the player cannot seek (a live stream). */
fun MediaSource.seekBy(sec: Int): Boolean {
    val s = current()?.takeIf { it.canSeek } ?: return false
    seekTo((s.positionSec + sec).coerceAtLeast(0))
    return true
}

fun MediaSource.toggle() { if (state.value?.playing == true) pause() else play() }

/**
 * Whether a play ([play] true) or a pause / skip would reach a player, so Meg never says "Paused." to nobody: a known session does;
 * without one a media key does for play (Android resumes the app that played last) and, for the others, only while sound plays.
 */
fun MediaSource.reaches(play: Boolean): Boolean = current() != null || (keyFallback && (play || soundPlaying()))

/** What a typed or spoken search may be: one clean line, short enough for any player. Empty means "nothing to search". */
object MediaSearch {
    const val MAX = 100
    fun clean(raw: String): String = LibraryMapper.clean(raw, MAX)
}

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

    /** Past this many seconds into a track, previous restarts it. */
    const val RESTART_SEC = 3

    /** Previous: past 3 s into a track it restarts it, as every player does. */
    fun prev(s: MediaState): MediaState {
        if (s.queue.isEmpty()) return s
        if (s.positionSec > RESTART_SEC) return s.copy(positionSec = 0)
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

    /** Runs [tick] once a second while playing, for as long as the caller's coroutine lives; paused, it sleeps until play (no wake-ups). */
    suspend fun run() { while (true) { s.first { it?.playing == true }; delay(TICK_MS); tick(1) } }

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

    private companion object { const val TICK_MS = 1_000L }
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

    /** The player's own "Undo like" / "Remove like" action among its custom actions: the song is liked, and this takes it off. */
    fun unlikeAction(actions: List<Pair<String, String>>): String? = actions.firstOrNull { (id, label) ->
        val text = "$id $label".lowercase()
        "dislike" !in text && "thumbs_down" !in text && listOf("undo like", "remove like", "unlike", "liked").any { it in text }
    }?.first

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
    /** "3:05", or "1:32:05" from an hour up (a 92-minute episode read "92:05" on Media and "1:32:05" on Home; night M18). */
    fun clock(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        val ss = (s % MIN).toString().padStart(2, '0')
        return if (s < HOUR) "${s / MIN}:$ss" else "${s / HOUR}:${(s / MIN % MIN).toString().padStart(2, '0')}:$ss"
    }
    private const val MIN = 60
    private const val HOUR = 3600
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
    val app: String? = null,
    val art: Artwork? = null,
    val error: String? = null,                               // the player is in its error state, with its message (or "")
    val queueStart: Int = 0,                                 // where [queue] starts in the player's whole queue
    val ad: Boolean = false,                                 // the metadata's advertisement flag
    val canLike: Boolean = false,
    val liked: Boolean = false,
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

    /**
     * Everything another app sends is cleaned the way the library rows are ([LibraryMapper.clean]): one line, no direction
     * overrides, bounded. A 10 000 character title or a newline in an artist name would otherwise reach the 64 sp title as is.
     */
    fun toState(s: SessionSnapshot?): MediaState? {
        val title = s?.title?.let(LibraryMapper::clean)
        if (s == null || title.isNullOrBlank()) return null
        val len = seconds(s.durationMs).let { if (it > MAX_DURATION_SEC) 0 else it }
        val cur = Track(title, LibraryMapper.clean(s.artist.orEmpty()), LibraryMapper.clean(s.album.orEmpty()), len)
        val useQueue = s.activeQueueIndex in s.queue.indices
        val queue = if (useQueue) rows(s, cur) else listOf(cur)
        // a stream without a length can report anything (some send a wall-clock time): never more than the "unknown" bound
        val pos = seconds(s.positionMs).coerceIn(0, if (cur.durationSec > 0) cur.durationSec else MAX_DURATION_SEC)
        return MediaState(
            kind = kindOf(s.pkg), format = null, queue = queue, index = if (useQueue) s.activeQueueIndex else 0,
            positionSec = pos, playing = s.playing, shuffle = s.shuffle, repeat = s.repeat, demo = false, seekable = s.seekable,
            app = s.app?.let(LibraryMapper::clean)?.takeIf { it.isNotEmpty() }, art = s.art, pkg = s.pkg.ifEmpty { null }, ad = s.ad,
            canLike = s.canLike, liked = s.liked,
            error = s.error?.let { LibraryMapper.clean(it).ifEmpty { "The player stopped on an error" } },
        )
    }

    /**
     * The queue's rows, cleaned, with [cur] in its place. The position moves every second and the rows do not: the last ones made are
     * kept and given again while nothing in them changed (cleaning 100 texts a second on the UI thread for one number).
     */
    private fun rows(s: SessionSnapshot, cur: Track): List<Track> {
        last?.let { if (it.at == s.activeQueueIndex && it.cur == cur && it.raw == s.queue) return it.rows }
        val made = s.queue.mapIndexed { i, (t, sub) ->
            if (i == s.activeQueueIndex) cur else Track(LibraryMapper.clean(t), LibraryMapper.clean(sub), "", 0)
        }
        last = Rows(s.queue, s.activeQueueIndex, cur, made)
        return made
    }

    private class Rows(val raw: List<Pair<String, String>>, val at: Int, val cur: Track, val rows: List<Track>)
    /** Whole and never changed once made, so Meg's thread and the screen's can both read it. */
    @Volatile private var last: Rows? = null

    /**
     * The first row of a [max]-row window over a queue of [size] rows that shows the row [active] with a few played ones above it;
     * 0 when the current row is unknown (-1). Always a valid start: 0..size-max.
     */
    fun windowStart(size: Int, active: Int, max: Int): Int {
        if (size <= max || active < 0) return 0
        return (active - HISTORY_ROWS).coerceIn(0, size - max)
    }
    private const val HISTORY_ROWS = 3

    /** Where a playing track is now: the last reported position moved on by the time since, at the reported speed. */
    fun positionNow(reportedMs: Long, reportedAtMs: Long, nowMs: Long, speed: Float, playing: Boolean): Long =
        if (!playing || reportedAtMs <= 0 || !speed.isFinite()) reportedMs
        else (reportedMs + (nowMs - reportedAtMs).coerceAtLeast(0) * speed.toDouble()).coerceIn(0.0, Long.MAX_VALUE.toDouble()).toLong()
}

/**
 * What the play button shows between a tap and the player's answer. A player takes a moment (often a buffering report first) to say
 * it plays; meanwhile the button already shows what was asked, so a second quick tap means "pause" and not "play" again. The ask
 * ends as soon as the player reports that state, and is dropped after [HOLD_MS] whatever happens: a player that ignores the tap is
 * then shown as it really is. Pure, the clock passed in.
 */
object PlayIntent {
    const val HOLD_MS = 2_500L

    /** The playing flag to show: [want] while the ask made at [askedAtMs] is younger than [HOLD_MS], else what the player said. */
    fun shown(reported: Boolean, want: Boolean?, askedAtMs: Long, nowMs: Long): Boolean =
        if (want != null && nowMs - askedAtMs in 0..HOLD_MS) want else reported

    /** The ask still open after the player reported [reported]: none once it got there. */
    fun after(reported: Boolean, want: Boolean?): Boolean? = want?.takeIf { it != reported }
}

/**
 * The life of a media-session watcher whose system grant (notification-listener access) can be given and taken away while the app
 * runs. Pure control flow over the platform steps, so JVM tests can revoke and re-grant at will. Nothing here polls: the grant can
 * only change in Settings, i.e. while this app is not in front, so every question is asked when the app comes back ([awaitResume]).
 *  - [register] subscribes and returns false while access is refused; it is retried at the next resume.
 *  - once registered, every resume asks [stillAllowed]. Revoking access does not tell the app; it only makes the next session query
 *    throw, so without this check the screen kept a stale player.
 *  - on revocation (or when [run]'s coroutine ends) [release] drops the subscription; [onLost] then clears the state (no source,
 *    the screen asks for access again) and the loop goes back to waiting for the grant, so turning it back on picks the player up
 *    again with no restart.
 */
object SessionAccess {
    suspend fun run(
        register: () -> Boolean, stillAllowed: () -> Boolean, release: () -> Unit, onLost: () -> Unit, onGranted: () -> Unit,
        awaitResume: suspend () -> Unit,
    ) {
        while (true) {
            while (!register()) { onLost(); awaitResume() }
            onGranted()
            try { do awaitResume() while (stillAllowed()) } finally { release() }
            onLost()
        }
    }
}
