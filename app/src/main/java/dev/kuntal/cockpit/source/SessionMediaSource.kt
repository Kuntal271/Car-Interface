package dev.kuntal.cockpit.source

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.Rating
import android.os.Bundle
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaReducer
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.PlayerActions
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.SessionAccess
import dev.kuntal.cockpit.data.SessionMapping
import dev.kuntal.cockpit.data.SessionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Exists only so the owner can grant this app notification-listener access, which is what Android requires before it lists other
 * apps' media sessions. It reads no notifications. Grant: Settings -> Apps -> Special access -> Notification access, or
 * `adb shell cmd notification allow_listener dev.kuntal.cockpit/dev.kuntal.cockpit.source.MediaListener`.
 */
class MediaListener : NotificationListenerService()

/**
 * Any app's MediaSession as a [MediaSource]: the one that is playing, else the most recent. Controls go to that player through its
 * transport controls. Call [run] while the app is alive: it watches the session list and moves the position on once a second.
 */
@Suppress("TooManyFunctions")     // one override per MediaSource control; nothing here to split off
class SessionMediaSource(context: Context) : MediaSource {
    private val watcher = SessionWatcher(context)
    override val state: StateFlow<MediaState?> = watcher.state
    override val needsAccess: Boolean get() = !watcher.access

    suspend fun run() = watcher.run()

    override fun play() = watcher.controller.act { it.play() }
    override fun pause() = watcher.controller.act { it.pause() }
    override fun next() = watcher.controller.act { it.skipToNext() }
    override fun prev() = watcher.controller.act { it.skipToPrevious() }
    /** Ignored for a live stream (no length) or a player that does not offer seeking; clamped to the track otherwise. */
    override fun seekTo(sec: Int) { MediaReducer.seekTarget(state.value, sec)?.let { t -> watcher.controller.act { it.seekTo(t * MS) } } }
    override fun select(index: Int) {
        val c = watcher.controller
        c?.queue?.getOrNull(index)?.let { q -> c.act { it.skipToQueueItem(q.queueId) } }
    }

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

/** Follows the active sessions and keeps [state] in step with the chosen one. Needs the notification-listener grant. */
private class SessionWatcher(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(app, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val s = MutableStateFlow<MediaState?>(null)
    val state: StateFlow<MediaState?> = s.asStateFlow()

    @Volatile var controller: MediaController? = null; private set
    @Volatile var access = true; private set

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) = refresh()
        override fun onSessionDestroyed() = pick(null)
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    /** Without the grant the system refuses with SecurityException: wait for it; if it is revoked later, drop the player and wait again. */
    suspend fun run() = SessionAccess.run(
        register = ::register,
        stillAllowed = { try { manager?.getActiveSessions(listener); true } catch (_: SecurityException) { false } },
        onTick = { if (controller?.playbackState?.state == PlaybackState.STATE_PLAYING) refresh() },
        release = ::release,
        onLost = { access = false; s.value = null },
        onGranted = { access = true },
        tickMs = TICK_MS,
    )

    private fun register(): Boolean = try {
        manager?.addOnActiveSessionsChangedListener(sessions, listener, main)
        pick(manager?.getActiveSessions(listener)); true
    } catch (_: SecurityException) { release(); false }

    private fun release() {
        manager?.removeOnActiveSessionsChangedListener(sessions)
        controller?.unregisterCallback(callback); controller = null
    }

    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, main)
        }
        refresh()
    }

    private fun refresh() { s.value = SessionMapping.toState(controller?.let(::snapshotOf)) }

    private companion object { const val TICK_MS = 1_000L }
}

private const val MAX_QUEUE = 50

/** A control sent to a session that went away (player killed, access revoked a moment ago) is dropped, never a crash. */
private fun MediaController?.act(f: (MediaController.TransportControls) -> Unit) {
    val c = this?.transportControls ?: return
    try { f(c) } catch (_: SecurityException) { } catch (_: IllegalStateException) { }
}

/** The session as plain values for [SessionMapping]. */
private fun snapshotOf(c: MediaController): SessionSnapshot {
    val m = c.metadata
    val p = c.playbackState
    val playing = p?.state == PlaybackState.STATE_PLAYING
    val now = SystemClock.elapsedRealtime()
    val pos = if (p == null) 0L else SessionMapping.positionNow(p.position, p.lastPositionUpdateTime, now, p.playbackSpeed, playing)
    val q = c.queue.orEmpty().take(MAX_QUEUE)
    return SessionSnapshot(
        pkg = c.packageName,
        title = m?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: m?.description?.title?.toString(),
        artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
        album = m?.getString(MediaMetadata.METADATA_KEY_ALBUM),
        durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
        positionMs = pos, playing = playing,
        queue = q.map { it.description.title?.toString().orEmpty() to it.description.subtitle?.toString().orEmpty() },
        activeQueueIndex = p?.activeQueueItemId?.let { id -> q.indexOfFirst { it.queueId == id } } ?: -1,
        seekable = p == null || (p.actions and PlaybackState.ACTION_SEEK_TO) != 0L,
    )
}
