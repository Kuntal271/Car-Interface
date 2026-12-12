package dev.kuntal.cockpit.source

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.Handler
import android.os.HandlerThread
import android.service.media.MediaBrowserService
import dev.kuntal.cockpit.data.LibNode
import dev.kuntal.cockpit.data.LibraryMapper
import dev.kuntal.cockpit.data.LibraryState
import dev.kuntal.cockpit.data.MusicLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A music app's library through its MediaBrowserService (the plain android.media.browse API, no compat library): the root's children
 * and one level under them. YouTube Music checks who is asking (Google allowlists Android Auto and its own apps) and may refuse this
 * app; every refusal, error, empty root or silence ends in [LibraryState.Unavailable] and the Media screen simply leaves the panel out.
 *
 * One load per app session: the first [connect] asks, the answer (rows, refusal, not installed) is kept, and later visits to the
 * Media screen cost nothing; [reload] asks again (the app was installed or removed meanwhile). The rows are published once, when every
 * shelf answered or [SETTLE_MS] passed, so the screen is not recomposed per shelf. After the load the connection is dropped (being
 * bound would keep the other app's process alive); a tap on a row reconnects to play it.
 *
 * The browser lives on its own thread (MediaBrowser calls back on the looper it was created on), so the other app's answers are
 * never handled on the UI thread. [close] when the owner goes away.
 */
class MediaLibraryBrowser(context: Context, private val pkg: String) : MusicLibrary, AutoCloseable {
    private val app = context.applicationContext
    private val s = MutableStateFlow<LibraryState>(LibraryState.Connecting)
    override val state: StateFlow<LibraryState> = s.asStateFlow()

    private val thread = HandlerThread("music-library").apply { start() }
    private val handler = Handler(thread.looper)
    // Touched on [thread] only.
    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null
    private var top: List<LibNode> = emptyList()
    private val children = HashMap<String, List<LibNode>>()
    private var settled = false                     // the session's answer is out ([state] is no longer Connecting)
    private var pendingPlay: String? = null         // a tap that is waiting for the connection
    private val settleLate = Runnable { settle() }
    @Volatile private var started = false
    @Volatile private var closed = false

    /** Starts the session's one load; later calls do nothing. */
    fun connect() {
        if (started) return
        started = true
        handler.post { if (!closed) open() }
    }

    /** Forgets the answer and asks again; nothing when no load was ever asked for. */
    fun reload() {
        if (!started) return
        handler.post {
            if (closed) return@post
            drop(); handler.removeCallbacks(settleLate)
            settled = false; top = emptyList(); children.clear(); s.value = LibraryState.Connecting
            open()
        }
    }

    override fun play(mediaId: String) {
        handler.post {
            if (closed) return@post
            val c = controller
            if (c != null) send(c, mediaId) else { pendingPlay = mediaId; if (browser == null) open() }
        }
    }

    override fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        handler.post { drop(); thread.quitSafely() }
    }

    private fun open() {
        val service = app.browseService(pkg)
        if (service == null) { answer(if (app.launchable(pkg)) LibraryState.Unavailable else LibraryState.NotInstalled); return }
        val b = try { MediaBrowser(app, service, connection, null).also { it.connect() } }
        catch (_: IllegalStateException) { fail(); return } catch (_: SecurityException) { fail(); return }
        browser = b
        handler.postDelayed({ if (browser === b && controller == null) fail() }, TIMEOUT_MS)
    }

    private fun send(c: MediaController, mediaId: String) {
        try { c.transportControls.playFromMediaId(mediaId, null) } catch (_: SecurityException) { fail() }
    }

    /** The connection is gone or refused: drop it. Rows already shown stay (a failed reconnect for a tap does not hide them). */
    private fun fail() { drop(); pendingPlay = null; answer(LibraryState.Unavailable) }

    /** Publishes the session's answer, once. */
    private fun answer(st: LibraryState) {
        if (settled || closed) return
        settled = true; handler.removeCallbacks(settleLate)
        s.value = st
    }

    private fun drop() {
        try { browser?.disconnect() } catch (_: IllegalStateException) { /* never connected */ }
        browser = null; controller = null
    }

    private val connection = object : MediaBrowser.ConnectionCallback() {
        override fun onConnected() {
            val b = browser ?: return
            try {
                val root: String? = b.root
                if (root.isNullOrBlank()) { fail(); return }
                val c = MediaController(app, b.sessionToken).also { controller = it }
                pendingPlay?.let { send(c, it) }; pendingPlay = null
                if (!settled) b.subscribe(root, subscription)        // a reconnect for a tap needs no rows
            } catch (_: IllegalStateException) { fail() } catch (_: SecurityException) { fail() }
        }
        override fun onConnectionFailed() = fail()          // refused: not on the app's allowlist, or no such service
        override fun onConnectionSuspended() = fail()       // the other app died or unbound us
    }

    private val subscription = object : MediaBrowser.SubscriptionCallback() {
        override fun onChildrenLoaded(parentId: String, items: MutableList<MediaBrowser.MediaItem>) {
            val b = browser ?: return
            if (settled) return
            val nodes = items.map { it.toNode() }
            if (parentId == b.rootSafe()) {
                top = nodes
                if (nodes.isEmpty()) { fail(); return }
                LibraryMapper.shelves(nodes).filter { !it.playable }.forEach { shelf ->
                    try { b.subscribe(shelf.id, this) } catch (_: IllegalStateException) { children[shelf.id] = emptyList() }
                }
                handler.postDelayed(settleLate, SETTLE_MS)
            } else {
                children[parentId] = nodes
            }
            if (allAnswered(top, children)) settle()
        }
        override fun onError(parentId: String) {
            if (parentId == browser?.rootSafe()) fail() else { children[parentId] = emptyList(); if (allAnswered(top, children)) settle() }
        }
    }

    /** Every shelf answered (or [SETTLE_MS] passed): one publish of what there is, then the connection goes unless a tap waits on it. */
    private fun settle() {
        if (settled || top.isEmpty()) return
        answer(LibraryMapper.state(LibraryMapper.rows(top, children)))
        if (pendingPlay == null) drop()
    }

    private companion object {
        const val TIMEOUT_MS = 8_000L
        /** How long the shelves get to answer after the root did; a slow shelf is then left out. */
        const val SETTLE_MS = 3_000L
    }
}

private fun MediaBrowser.rootSafe(): String? = try { root } catch (_: IllegalStateException) { null }

private fun MediaBrowser.MediaItem.toNode() = LibNode(
    id = mediaId.orEmpty(),
    title = description.title?.toString().orEmpty(),
    subtitle = description.subtitle?.toString().orEmpty(),
    browsable = isBrowsable, playable = isPlayable,
)

private fun allAnswered(top: List<LibNode>, children: Map<String, List<LibNode>>) = LibraryMapper.shelves(top).all { it.playable || it.id in children }

private fun Context.browseService(pkg: String): ComponentName? = try {
    packageManager.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0)
        .firstNotNullOfOrNull { it.serviceInfo }?.let { ComponentName(it.packageName, it.name) }
} catch (_: SecurityException) { null }

private fun Context.launchable(pkg: String): Boolean = try { packageManager.getLaunchIntentForPackage(pkg) != null } catch (_: SecurityException) { false }
