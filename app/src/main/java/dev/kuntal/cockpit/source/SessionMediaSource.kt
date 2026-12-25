package dev.kuntal.cockpit.source

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.Rating
import android.os.Bundle
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.kuntal.cockpit.data.Artwork
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaReducer
import dev.kuntal.cockpit.data.MediaSearch
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.PlayIntent
import dev.kuntal.cockpit.data.PlayerActions
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.SessionAccess
import dev.kuntal.cockpit.data.SessionMapping
import dev.kuntal.cockpit.data.SessionSnapshot
import dev.kuntal.cockpit.data.toggle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The grant Android requires before it lists other apps' media sessions; with it, this app also reads the one notification Google
 * Maps keeps up while it navigates, for the split screen's turn card ([NavWatch]). Every other notification is ignored, and nothing
 * is stored. Grant: Settings -> Apps -> Special access -> Notification access, or
 * `adb shell cmd notification allow_listener dev.kuntal.cockpit/dev.kuntal.cockpit.source.MediaListener`.
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        NavWatch.clear()
        runCatching { activeNotifications }.getOrNull().orEmpty().forEach { NavWatch.posted(it, this) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) { sbn?.let { NavWatch.posted(it, this) } }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { sbn?.let(NavWatch::removed) }
    override fun onListenerDisconnected() = NavWatch.clear()

    companion object {
        /** Settings' page for this one listener (Android 11+), so the driver lands on the switch itself; the list before that. */
        fun accessPage(ctx: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, MediaListener::class.java).flattenToString())
            } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

        /** The list page, for a unit whose Settings has no page for one listener (the caller tries [accessPage] first). */
        fun accessListPage(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}

/**
 * Any app's MediaSession as a [MediaSource]: the one that is playing, else the most recent. Controls go to that player through its
 * transport controls. Call [run] while the app is alive (it follows the session list) and [onForeground] when the app comes to the front.
 */
@Suppress("TooManyFunctions")     // one override per MediaSource control; nothing here to split off
class SessionMediaSource(
    context: Context,
    /** Where a cover is scaled: never the main thread, which draws the map and the gauges meanwhile. */
    covers: CoroutineDispatcher = Dispatchers.Default,
) : MediaSource {
    private val watcher = SessionWatcher(context, covers)
    override val state: StateFlow<MediaState?> = watcher.state
    override val accessNeeded: StateFlow<Boolean> = watcher.accessNeeded

    suspend fun run() = watcher.run()
    /** Call when the app comes to the front: access is (re)checked then, never on a timer. */
    fun onForeground() = watcher.onForeground()
    override fun current(): MediaState? = watcher.fresh()
    /** A control went to the player from Cockpit (a tap or Meg) since the app started: the music is the driver's now (CarryOn). */
    @Volatile override var driverTouched = false
        private set

    // The button shows the ask at once (see PlayIntent), so a quick second tap undoes the first instead of repeating it. With no
    // session to send to, the same control goes out as a media key.
    override fun play() { driverTouched = true; if (watcher.intend(want = true)) watcher.controller.act { it.play() } else key(KeyEvent.KEYCODE_MEDIA_PLAY) }
    override fun pause() {
        driverTouched = true
        if (watcher.intend(want = false)) watcher.controller.act { it.pause() } else key(KeyEvent.KEYCODE_MEDIA_PAUSE)
    }
    override fun next() { driverTouched = true; watcher.controller?.act { it.skipToNext() } ?: key(KeyEvent.KEYCODE_MEDIA_NEXT) }
    override fun prev() { driverTouched = true; watcher.controller?.act { it.skipToPrevious() } ?: key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }

    override fun playPause() {
        driverTouched = true
        when {
            watcher.controller == null -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            state.value != null -> toggle()
            watcher.shownGoing -> pause()               // a player without a title: nothing is shown of it, but it says whether it plays
            else -> play()
        }
    }
    override val keysReach: StateFlow<Boolean> = watcher.keysReach
    override val sessionsUnavailable: Boolean get() = !watcher.declared
    // Media audio from a player only: isMusicActive also counts Meg's own voice and the turn prompts, so while she answered a
    // "pause" with no session to see, the pause was claimed done to nobody.
    // Cockpit's own engine sound (media + sonification) is not a player's music either (night M27)
    // (the player's own word counts too: Bluetooth audio may be no playing track of this unit's)
    override fun soundPlaying(): Boolean = watcher.going || dev.kuntal.cockpit.voice.android.songPlaying(audio)

    private val audio = context.getSystemService(AudioManager::class.java)
    /** A media key press (down and up), as a headset or steering-wheel button sends it. */
    private fun key(code: Int) {
        val a = audio ?: return
        runCatching { a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
    }
    /** Ignored for a live stream (no length) or a player that does not offer seeking; clamped to the track otherwise. */
    override fun seekTo(sec: Int) { driverTouched = true; MediaReducer.seekTarget(state.value, sec)?.let { t -> watcher.controller.act { it.seekTo(t * MS) } } }
    override fun select(index: Int) { driverTouched = true; watcher.queueId(index)?.let { id -> watcher.controller.act { it.skipToQueueItem(id) } } }

    // The platform session API has no shuffle or repeat control; players built on androidx media (YouTube Music among them) take
    // them as the compat library's custom actions. A player that does not simply ignores them. The session does not report the
    // modes back, so what is shown is what was last sent to this player (off for a player just picked up), and the chips toggle
    // and cycle from that, never from a value left over from another player.
    override fun setShuffle(on: Boolean) { driverTouched = true;
        if (!watcher.intend(shuffle = on)) return
        custom(PlayerActions.SET_SHUFFLE) { putInt(PlayerActions.ARG_SHUFFLE, PlayerActions.shuffleArg(on)) }
    }
    override fun cycleRepeat() = setRepeat(MediaReducer.repeatNext(watcher.repeat))
    override fun setRepeat(mode: RepeatMode) { driverTouched = true;
        if (!watcher.intend(repeat = mode)) return
        custom(PlayerActions.SET_REPEAT) { putInt(PlayerActions.ARG_REPEAT, PlayerActions.repeatArg(mode)) }
    }
    override fun like(up: Boolean): Boolean {
        driverTouched = true
        val c = watcher.controller ?: return false
        val offered = c.playbackState?.customActions.orEmpty().map { it.action to it.name.toString() }
        PlayerActions.likeAction(offered, up)?.let { id -> c.act { it.sendCustomAction(id, null) }; return true }
        if (c.ratingType != Rating.RATING_THUMB_UP_DOWN) return false
        c.act { it.setRating(Rating.newThumbRating(up)) }
        return true
    }
    override fun playSearch(query: String): Boolean {
        driverTouched = true
        val q = MediaSearch.clean(query).takeIf { it.isNotEmpty() } ?: return false
        val c = watcher.controller ?: return false
        if ((c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_PLAY_FROM_SEARCH == 0L) return false
        c.act { it.playFromSearch(q, Bundle()) }
        return true
    }
    override fun unlike(): Boolean {
        driverTouched = true
        val c = watcher.controller ?: return false
        val offered = c.playbackState?.customActions.orEmpty().map { it.action to it.name.toString() }
        PlayerActions.unlikeAction(offered)?.let { id -> c.act { it.sendCustomAction(id, null) }; return true }
        if (c.ratingType != Rating.RATING_THUMB_UP_DOWN) return false
        c.act { it.setRating(Rating.newUnratedRating(Rating.RATING_THUMB_UP_DOWN)) }
        return true
    }
    private fun custom(action: String, args: Bundle.() -> Unit) = watcher.controller.act { it.sendCustomAction(action, Bundle().apply(args)) }
    override fun setKind(kind: MediaKind) = Unit           // a real player is what it is; the tabs only label it

    private companion object { const val MS = 1000L }
}

/**
 * Follows the active sessions and keeps [state] in step with the chosen one. Needs the notification-listener grant.
 *
 * Everything shown comes from the player's own callbacks, cached as they arrive (metadata, queue, playback state), so showing it costs
 * no call into the other process. The only timer is the position tick: once a second, computed from the cached playback state, and
 * only while something plays AND someone collects [state] (Home or Media on screen). Main thread only.
 */
private class SessionWatcher(context: Context, coverMaker: CoroutineDispatcher) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(app, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val s = MutableStateFlow<MediaState?>(null)
    val state: StateFlow<MediaState?> = s.asStateFlow()
    private val keys = MutableStateFlow(true)
    /**
     * With no session, or with one that plays (or is paused) and says no title: Bluetooth audio with no track data, a simple radio. The
     * screen has nothing to show of it, yet it must be possible to stop. One that is silent and nameless would only swallow a "play".
     */
    val keysReach: StateFlow<Boolean> = keys.asStateFlow()
    private val playing = MutableStateFlow(false)
    private val resumes = Channel<Unit>(Channel.CONFLATED)
    private val needed = MutableStateFlow(false)
    val accessNeeded: StateFlow<Boolean> = needed.asStateFlow()

    @Volatile var controller: MediaController? = null; private set
    @Volatile private var cache = SessionCache()          // written on main only; Meg reads it from her own thread
    val repeat: RepeatMode get() = cache.repeat
    /** What the player last said ([PlaybackState]); null with no player. */
    val playState: Int? get() = cache.playback?.state
    val going: Boolean get() = playState.let { it == PlaybackState.STATE_PLAYING || it in GOING }
    /** [going], or what was just asked of it and not answered yet. */
    val shownGoing: Boolean get() = cache.snapshot(SystemClock.elapsedRealtime()).playing
    private val covers = Covers(coverMaker) { change -> cache = cache.copy(meta = change(cache.meta)); publish() }
    private val holdOver = Runnable { publish() }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val reported = state?.state == PlaybackState.STATE_PLAYING || state?.state in GOING
            cache = cache.copy(playback = state, want = PlayIntent.after(reported, cache.want)); publish()
            // the new app often starts a moment before this one pauses: its PLAYING was heard while this one still played
            if (!reported && others.anyPlaying()) pick(listed)
        }
        override fun onMetadataChanged(metadata: MediaMetadata?) = covers.take(metadata, cache.meta)
        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) { cache = cache.withQueue(queue); publish() }
        // this player is gone, others may not be: ask for the list again rather than showing nothing until the next change
        override fun onSessionDestroyed() {
            val alive = try { manager?.getActiveSessions(listener) } catch (_: SecurityException) { null }
            pick(alive?.filter { it.sessionToken != controller?.sessionToken })
        }
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    /** The build declares the listener (the phone demo without -PdemoListener removes it, and then there is no access to ask for). */
    val declared: Boolean = try { app.packageManager.getServiceInfo(listener, 0); true }
    catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }

    /** Without the grant the system refuses with SecurityException: ask again at each resume; if it is revoked, drop the player. */
    suspend fun run() = coroutineScope {
        if (!declared) return@coroutineScope          // nothing to register with, nothing to ask for: controls go out as media keys
        launch { tickWhileWatched() }
        SessionAccess.run(
            register = ::register,
            // the list fetched on return is used: a player that started while Cockpit was away is shown
            stillAllowed = { try { pick(manager?.getActiveSessions(listener)); true } catch (_: SecurityException) { false } },
            release = ::release,
            onLost = { needed.value = true; publish() },
            onGranted = { needed.value = false },
            awaitResume = { resumes.receive() },
        )
    }

    /** The app came to the front: the only moment the grant can have changed (it is given in Settings). */
    fun onForeground() { resumes.trySend(Unit) }

    /**
     * The id of the queue row the screen shows at [index]: the rows are a window of the player's queue around the current track, as
     * last published. Null when the screen shows the current track alone (the player's queue did not include it): row 0 is then
     * that track, not the queue's first item, and tapping it must not start a different song.
     */
    fun queueId(index: Int): Long? = shownStart?.let { cache.queueIds.getOrNull(it + index) }
    private var shownStart: Int? = null

    /**
     * A control about to be sent to the current player, shown at once. A play ([want] true) or pause shows until the player answers
     * or [PlayIntent.HOLD_MS] passes; shuffle and repeat are kept as the player's shown modes (it never reports them). False with no
     * player: then nothing is sent.
     */
    fun intend(want: Boolean? = null, shuffle: Boolean = cache.shuffle, repeat: RepeatMode = cache.repeat): Boolean {
        if (controller == null) return false
        cache = cache.copy(shuffle = shuffle, repeat = repeat)
        if (want != null) {
            cache = cache.copy(want = want, askedAt = SystemClock.elapsedRealtime())
            main.removeCallbacks(holdOver); main.postDelayed(holdOver, PlayIntent.HOLD_MS + 1)
        }
        publish(); return true
    }

    /** [state] with the position moved on to now, from the cache (no IPC). */
    fun fresh(): MediaState? {
        if (Looper.myLooper() == Looper.getMainLooper()) { publish(); return s.value }
        // Meg asks from her own thread: the same answer from the last thing the player said, without writing shared state
        val c = cache
        return if (controller == null) null else SessionMapping.toState(c.snapshot(SystemClock.elapsedRealtime()))
    }

    private suspend fun tickWhileWatched() = combine(s.subscriptionCount, playing) { n, p -> n > 0 && p }.distinctUntilChanged().collectLatest { live ->
        if (live) while (true) { publish(); delay(TICK_MS) }
    }

    private fun register(): Boolean = try {
        manager?.addOnActiveSessionsChangedListener(sessions, listener, main)
        pick(manager?.getActiveSessions(listener)); true
    } catch (_: SecurityException) { release(); false }

    private fun release() {
        main.removeCallbacks(holdOver); covers.stop()
        s.value = null; playing.value = false; shownStart = null      // nothing of a player this source no longer follows stays shown
        manager?.removeOnActiveSessionsChangedListener(sessions)
        controller?.unregisterCallback(callback); controller = null
        others.clear(); listed = emptyList()
        cache = SessionCache(); keys.value = true
    }

    /** The listed players besides the shown one: one starting while the shown one neither plays nor is about to takes over. */
    private var listed: List<MediaController> = emptyList()
    private val others = OtherPlayers(main) {
        val shown = cache.playback?.state
        if (shown != PlaybackState.STATE_PLAYING && shown !in GOING) pick(listed)
    }

    /** A new session list: the playing one, else the first. Reads the chosen player once; its callbacks keep the cache current. */
    private fun pick(list: List<MediaController>?) {
        others.clear(); listed = list.orEmpty()
        // Playing wins; else the player already shown stays while it is still listed (a new silent session, a voice note or a
        // podcast app opening, must not replace a paused song); else one with a title; else the first.
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull { it.sessionToken == controller?.sessionToken }
            ?: list?.firstOrNull { runCatching { it.metadata?.description?.title }.getOrNull() != null }
            ?: list?.firstOrNull()
        val other = best?.sessionToken != controller?.sessionToken
        if (other) {
            controller?.unregisterCallback(callback)
            controller = best
            cache = if (best == null) SessionCache()
            else SessionCache(
                best.packageName, null, best.playbackState, app = app.labelOf(best.packageName),
                thumbs = runCatching { best.ratingType == Rating.RATING_THUMB_UP_DOWN }.getOrDefault(false),
            ).withQueue(best.queue)
            best?.registerCallback(callback, main)
        }
        others.watch(listed.filter { it.sessionToken != controller?.sessionToken })
        if (other) covers.take(best?.metadata, null) else publish()
    }

    private fun publish() {
        val snap = if (controller == null) null else cache.snapshot(SystemClock.elapsedRealtime())
        shownStart = snap?.takeIf { it.activeQueueIndex >= 0 }?.queueStart
        val next = SessionMapping.toState(snap)
        playing.value = next?.playing == true
        s.value = next
        keys.value = controller == null || (next == null && (going || playState == PlaybackState.STATE_PAUSED))
    }

    private companion object { const val TICK_MS = 1_000L }
}

/** Queue rows shown: a window around the current track (YouTube Music's radio queues run to hundreds, history first). */
private const val MAX_QUEUE = 50
/** Queue rows kept from the player's last queue callback, so the window can follow the track without asking again. */
private const val MAX_KEPT = 500

/** States on the way to sound: shown as playing. */
/** Callbacks on the players not shown that hear only their play state (no metadata is read); [onStart] when one starts playing. */
private class OtherPlayers(private val main: Handler, private val onStart: () -> Unit) {
    private val watched = mutableListOf<Pair<MediaController, MediaController.Callback>>()

    fun watch(list: List<MediaController>) = list.forEach { c ->
        val cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) { if (state?.state == PlaybackState.STATE_PLAYING) onStart() }
        }
        c.registerCallback(cb, main); watched += c to cb
    }
    fun clear() { watched.forEach { (c, cb) -> c.unregisterCallback(cb) }; watched.clear() }
    fun anyPlaying(): Boolean = watched.any { (c, _) -> runCatching { c.playbackState?.state }.getOrNull() == PlaybackState.STATE_PLAYING }
}

private val GOING = setOf(
    PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING, PlaybackState.STATE_SKIPPING_TO_NEXT,
    PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
)

/**
 * A player's metadata as it comes: its words are shown at once, its cover when it is made, off the main thread ([maker]): copying,
 * scaling and reading back a cover inside the callback dropped a frame at every song on a slow unit. [show] changes what is shown, on
 * the main thread, where all of this is called too.
 */
private class Covers(private val maker: CoroutineDispatcher, private val show: ((MetaInfo?) -> MetaInfo?) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var making: Job? = null

    fun stop() { making?.cancel(); making = null }

    /**
     * [m] in place of [had]. A player sends metadata again and again for one track (YouTube Music: on every like, queue or state
     * change): the same song with a cover of the same size keeps the one made, or being made, so the screen does not rebuild its image.
     * Another song never shows the last one's cover, not even for a moment.
     */
    fun take(m: MediaMetadata?, had: MetaInfo?) {
        val sent = m?.let(MetaInfo::coverOf)
        val info = m?.let(MetaInfo::textOf)?.copy(artSize = sent?.let { it.width to it.height })
        val same = had?.takeIf { sent != null && it.sameSong(info) }
        val made = same != null && same.artSize == info?.artSize && (same.art != null || making?.isActive == true)
        show { info?.copy(art = same?.art) }
        if (made) return
        stop()
        if (sent != null) making = scope.launch {
            val art = withContext(maker) { MetaInfo.artworkOf(sent) }
            if (art != null) show { now -> if (now != null && now.sameSong(info) && now.artSize == info?.artSize) now.copy(art = art) else now }
        }
    }
}

/**
 * The metadata fields the screens show, and the cover as small plain pixels ([Artwork]); the player's own bitmap is not kept. Read
 * once per metadata callback (a new track, or the same track with its cover added), never on the position tick.
 */
private data class MetaInfo(
    val title: String?, val artist: String?, val album: String?, val durationMs: Long,
    val art: Artwork? = null, val artSize: Pair<Int, Int>? = null,       // the size the player sent the cover at
    val ad: Boolean = false,
    /** The metadata's own rating says liked (a thumbs-up USER_RATING). */
    val rated: Boolean = false,
) {
    fun sameSong(o: MetaInfo?) = o != null && title == o.title && artist == o.artist && album == o.album

    companion object {
        fun textOf(m: MediaMetadata) = MetaInfo(
            title = m.text(MediaMetadata.METADATA_KEY_TITLE) ?: m.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m.description.title?.toString(),
            artist = m.text(MediaMetadata.METADATA_KEY_ARTIST) ?: m.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: m.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: m.description.subtitle?.toString(),
            album = m.text(MediaMetadata.METADATA_KEY_ALBUM),
            durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION),
            // the compat library's advertisement flag (no platform constant): 1 while an ad plays
            ad = runCatching { m.getLong(KEY_ADVERTISEMENT) == 1L }.getOrDefault(false),
            rated = runCatching { m.getRating(MediaMetadata.METADATA_KEY_USER_RATING) }.getOrNull()
                ?.takeIf { it.isRated && it.ratingStyle == Rating.RATING_THUMB_UP_DOWN }?.isThumbUp == true,
        )
        private const val KEY_ADVERTISEMENT = "android.media.metadata.ADVERTISEMENT"

        fun coverOf(m: MediaMetadata): Bitmap? =
            listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                .firstNotNullOfOrNull { k -> runCatching { m.getBitmap(k) }.getOrNull() }
                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

        /** A key's text, or null when it is missing or blank (some players send "" for a field they do not have). */
        private fun MediaMetadata.text(key: String): String? = getText(key)?.toString()?.takeIf { it.isNotBlank() }

        /** The cover the player sent (album art, else the track's art, else its display icon), scaled down; null when unreadable. */
        fun artworkOf(sent: Bitmap): Artwork? {
            var copy: Bitmap? = null
            var small: Bitmap? = null
            return try {
                // a cover from another process can be a HARDWARE bitmap (Android 12+), whose pixels cannot be read: copy it first
                val b = if (sent.config == Bitmap.Config.HARDWARE) (sent.copy(Bitmap.Config.ARGB_8888, false) ?: return null).also { copy = it } else sent
                val (w, h) = Artwork.fit(b.width, b.height)
                val px = IntArray(w * h)
                val s = if (w == b.width && h == b.height) b else Bitmap.createScaledBitmap(b, w, h, true).also { small = it }
                s.getPixels(px, 0, w, 0, 0, w, h)
                Artwork(w, h, px)
            } catch (_: IllegalArgumentException) { null } catch (_: IllegalStateException) { null } catch (_: OutOfMemoryError) { null }
            finally {                               // only bitmaps made here; the player's own is never touched
                small?.takeIf { it !== sent && it !== copy }?.recycle()
                copy?.takeIf { it !== sent }?.recycle()
            }
        }
    }
}

/** What the player last told us. The queue is mapped once when it changes, not on every position tick. */
private data class SessionCache(
    val pkg: String = "", val meta: MetaInfo? = null, val playback: PlaybackState? = null,
    val queue: List<Pair<String, String>> = emptyList(), val queueIds: List<Long> = emptyList(),
    val app: String? = null,
    val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.Off,      // as last sent to this player (it does not say)
    val want: Boolean? = null, val askedAt: Long = 0L,                           // a play / pause the player has not answered yet
    val thumbs: Boolean = false,                                                 // the player takes a thumbs rating (read once, at pick)
) {
    fun withQueue(items: List<MediaSession.QueueItem>?): SessionCache {
        val q = items.orEmpty().take(MAX_KEPT)
        val rows = q.map { it.description.title?.toString().orEmpty() to it.description.subtitle?.toString().orEmpty() }
        return copy(queue = rows, queueIds = q.map { it.queueId })
    }

    /** The session as plain values for [SessionMapping], the position moved on to [nowMs]. */
    fun snapshot(nowMs: Long): SessionSnapshot {
        val p = playback
        val playing = p?.state == PlaybackState.STATE_PLAYING
        val pos = if (p == null) 0L else SessionMapping.positionNow(p.position, p.lastPositionUpdateTime, nowMs, p.playbackSpeed, playing)
        // buffering at a track change or on a weak signal is still "playing" to the driver: the button offers pause, not play
        val shownPlaying = playing || p?.state in GOING
        val error = if (p?.state == PlaybackState.STATE_ERROR) p.errorMessage?.toString().orEmpty() else null
        val active = p?.let { queueIds.indexOf(it.activeQueueItemId) } ?: -1
        val offered = p?.customActions.orEmpty().map { it.action to it.name.toString() }
        val start = SessionMapping.windowStart(queue.size, active, MAX_QUEUE)
        val end = minOf(queue.size, start + MAX_QUEUE)
        return SessionSnapshot(
            pkg = pkg, title = meta?.title, artist = meta?.artist, album = meta?.album, durationMs = meta?.durationMs ?: 0L,
            positionMs = pos, playing = PlayIntent.shown(shownPlaying, want, askedAt, nowMs), queue = queue.subList(start, end),
            activeQueueIndex = if (active < 0) -1 else active - start, queueStart = start,
            seekable = p == null || (p.actions and PlaybackState.ACTION_SEEK_TO) != 0L,
            shuffle = shuffle, repeat = repeat, app = app, art = meta?.art, error = error, ad = meta?.ad == true,
            canLike = thumbs || PlayerActions.likeAction(offered, true) != null || PlayerActions.unlikeAction(offered) != null,
            liked = meta?.rated == true || PlayerActions.unlikeAction(offered) != null,
        )
    }
}

/** The app's name as the launcher shows it ("YouTube Music"); null when the package cannot be read. */
private fun Context.labelOf(pkg: String): String? = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString().takeIf { it.isNotBlank() && it != pkg }
} catch (_: android.content.pm.PackageManager.NameNotFoundException) { null } catch (_: SecurityException) { null }

/** A control sent to a session that went away (player killed, access revoked a moment ago) is dropped, never a crash. Unit when sent. */
private fun MediaController?.act(f: (MediaController.TransportControls) -> Unit): Unit? {
    val c = this?.transportControls ?: return null
    try { f(c) } catch (_: SecurityException) { } catch (_: IllegalStateException) { }
    return Unit
}
