package dev.kuntal.cockpit.source

import android.content.ComponentName
import android.content.Context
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
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaReducer
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.PlayerActions
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.SessionAccess
import dev.kuntal.cockpit.data.SessionMapping
import dev.kuntal.cockpit.data.SessionSnapshot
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
}

/**
 * Any app's MediaSession as a [MediaSource]: the one that is playing, else the most recent. Controls go to that player through its
 * transport controls. Call [run] while the app is alive (it follows the session list) and [onForeground] when the app comes to the front.
 */
@Suppress("TooManyFunctions")     // one override per MediaSource control; nothing here to split off
class SessionMediaSource(context: Context) : MediaSource {
    private val watcher = SessionWatcher(context)
    override val state: StateFlow<MediaState?> = watcher.state
    override val needsAccess: Boolean get() = !watcher.access

    suspend fun run() = watcher.run()
    /** Call when the app comes to the front: access is (re)checked then, never on a timer. */
    fun onForeground() = watcher.onForeground()
    override fun current(): MediaState? = watcher.fresh()

    override fun play() = watcher.controller.act { it.play() }
    override fun pause() = watcher.controller.act { it.pause() }
    override fun next() = watcher.controller.act { it.skipToNext() }
    override fun prev() = watcher.controller.act { it.skipToPrevious() }
    /** Ignored for a live stream (no length) or a player that does not offer seeking; clamped to the track otherwise. */
    override fun seekTo(sec: Int) { MediaReducer.seekTarget(state.value, sec)?.let { t -> watcher.controller.act { it.seekTo(t * MS) } } }
    override fun select(index: Int) { watcher.queueId(index)?.let { id -> watcher.controller.act { it.skipToQueueItem(id) } } }

    // The platform session API has no shuffle or repeat control; players built on androidx media (YouTube Music among them) take
    // them as the compat library's custom actions. A player that does not simply ignores them. The session does not report the
    // mode back, so the Repeat button cycles from what was last sent.
    override fun setShuffle(on: Boolean) = custom(PlayerActions.SET_SHUFFLE) { putInt(PlayerActions.ARG_SHUFFLE, PlayerActions.shuffleArg(on)) }
    private var repeatSent = RepeatMode.Off
    override fun cycleRepeat() = setRepeat(MediaReducer.repeatNext(repeatSent))
    override fun setRepeat(mode: RepeatMode) {
        repeatSent = mode
        custom(PlayerActions.SET_REPEAT) { putInt(PlayerActions.ARG_REPEAT, PlayerActions.repeatArg(mode)) }
    }
    override fun like(up: Boolean): Boolean {
        val c = watcher.controller ?: return false
        val offered = c.playbackState?.customActions.orEmpty().map { it.action to it.name.toString() }
        PlayerActions.likeAction(offered, up)?.let { id -> c.act { it.sendCustomAction(id, null) }; return true }
        if (c.ratingType != Rating.RATING_THUMB_UP_DOWN) return false
        c.act { it.setRating(Rating.newThumbRating(up)) }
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
private class SessionWatcher(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(app, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val s = MutableStateFlow<MediaState?>(null)
    val state: StateFlow<MediaState?> = s.asStateFlow()
    private val playing = MutableStateFlow(false)
    private val resumes = Channel<Unit>(Channel.CONFLATED)

    @Volatile var controller: MediaController? = null; private set
    @Volatile var access = true; private set
    private var cache = SessionCache()

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { cache = cache.copy(playback = state); publish() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { cache = cache.copy(meta = MetaInfo.of(metadata)); publish() }
        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) { cache = cache.withQueue(queue); publish() }
        override fun onSessionDestroyed() = pick(null)
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    /** Without the grant the system refuses with SecurityException: ask again at each resume; if it is revoked, drop the player. */
    suspend fun run() = coroutineScope {
        launch { tickWhileWatched() }
        SessionAccess.run(
            register = ::register,
            stillAllowed = { try { manager?.getActiveSessions(listener); true } catch (_: SecurityException) { false } },
            release = ::release,
            onLost = { access = false; publish() },
            onGranted = { access = true },
            awaitResume = { resumes.receive() },
        )
    }

    /** The app came to the front: the only moment the grant can have changed (it is given in Settings). */
    fun onForeground() { resumes.trySend(Unit) }

    /** The id of the queue row the screen shows at [index] (the cached queue is the one on screen). */
    fun queueId(index: Int): Long? = cache.queueIds.getOrNull(index)

    /** [state] with the position moved on to now, from the cache (no IPC). */
    fun fresh(): MediaState? { publish(); return s.value }

    private suspend fun tickWhileWatched() = combine(s.subscriptionCount, playing) { n, p -> n > 0 && p }.distinctUntilChanged().collectLatest { live ->
        if (live) while (true) { publish(); delay(TICK_MS) }
    }

    private fun register(): Boolean = try {
        manager?.addOnActiveSessionsChangedListener(sessions, listener, main)
        pick(manager?.getActiveSessions(listener)); true
    } catch (_: SecurityException) { release(); false }

    private fun release() {
        manager?.removeOnActiveSessionsChangedListener(sessions)
        controller?.unregisterCallback(callback); controller = null
        cache = SessionCache()
    }

    /** A new session list: the playing one, else the first. Reads the chosen player once; its callbacks keep the cache current. */
    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            cache = if (best == null) SessionCache()
            else SessionCache(best.packageName, MetaInfo.of(best.metadata), best.playbackState).withQueue(best.queue)
            best?.registerCallback(callback, main)
        }
        publish()
    }

    private fun publish() {
        val next = if (controller == null) null else SessionMapping.toState(cache.snapshot(SystemClock.elapsedRealtime()))
        playing.value = next?.playing == true
        s.value = next
    }

    private companion object { const val TICK_MS = 1_000L }
}

private const val MAX_QUEUE = 50

/** The metadata fields the screens show; the rest (artwork bitmaps above all) is not kept. */
private data class MetaInfo(val title: String?, val artist: String?, val album: String?, val durationMs: Long) {
    companion object {
        fun of(m: MediaMetadata?): MetaInfo? = m?.let {
            MetaInfo(
                title = it.getString(MediaMetadata.METADATA_KEY_TITLE) ?: it.description.title?.toString(),
                artist = it.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: it.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                album = it.getString(MediaMetadata.METADATA_KEY_ALBUM),
                durationMs = it.getLong(MediaMetadata.METADATA_KEY_DURATION),
            )
        }
    }
}

/** What the player last told us. The queue is mapped once when it changes, not on every position tick. */
private data class SessionCache(
    val pkg: String = "", val meta: MetaInfo? = null, val playback: PlaybackState? = null,
    val queue: List<Pair<String, String>> = emptyList(), val queueIds: List<Long> = emptyList(),
) {
    fun withQueue(items: List<MediaSession.QueueItem>?): SessionCache {
        val q = items.orEmpty().take(MAX_QUEUE)
        val rows = q.map { it.description.title?.toString().orEmpty() to it.description.subtitle?.toString().orEmpty() }
        return copy(queue = rows, queueIds = q.map { it.queueId })
    }

    /** The session as plain values for [SessionMapping], the position moved on to [nowMs]. */
    fun snapshot(nowMs: Long): SessionSnapshot {
        val p = playback
        val playing = p?.state == PlaybackState.STATE_PLAYING
        val pos = if (p == null) 0L else SessionMapping.positionNow(p.position, p.lastPositionUpdateTime, nowMs, p.playbackSpeed, playing)
        return SessionSnapshot(
            pkg = pkg, title = meta?.title, artist = meta?.artist, album = meta?.album, durationMs = meta?.durationMs ?: 0L,
            positionMs = pos, playing = playing, queue = queue,
            activeQueueIndex = p?.let { queueIds.indexOf(it.activeQueueItemId) } ?: -1,
            seekable = p == null || (p.actions and PlaybackState.ACTION_SEEK_TO) != 0L,
        )
    }
}

/** A control sent to a session that went away (player killed, access revoked a moment ago) is dropped, never a crash. */
private fun MediaController?.act(f: (MediaController.TransportControls) -> Unit) {
    val c = this?.transportControls ?: return
    try { f(c) } catch (_: SecurityException) { } catch (_: IllegalStateException) { }
}
