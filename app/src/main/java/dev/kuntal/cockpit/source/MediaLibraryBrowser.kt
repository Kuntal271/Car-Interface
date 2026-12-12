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
 * The browser lives on its own thread (MediaBrowser calls back on the looper it was created on), so the other app's answers are
 * never handled on the UI thread. [connect] once, [close] when the screen goes away.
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
    @Volatile private var closed = false

    fun connect() {
        handler.post { if (!closed) open() }
    }

    override fun play(mediaId: String) {
        handler.post {
            try { controller?.transportControls?.playFromMediaId(mediaId, null) } catch (_: SecurityException) { s.value = LibraryState.Unavailable }
        }
    }

    override fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        handler.post {
            try { browser?.disconnect() } catch (_: IllegalStateException) { /* never connected */ }
            browser = null; controller = null
            thread.quitSafely()
        }
    }

    private fun open() {
        val service = findService()
        if (service == null) { s.value = if (installed()) LibraryState.Unavailable else LibraryState.NotInstalled; return }
        try {
            browser = MediaBrowser(app, service, connection, null).also { it.connect() }
        } catch (_: IllegalStateException) { fail(); return } catch (_: SecurityException) { fail(); return }
        handler.postDelayed({ if (s.value == LibraryState.Connecting) fail() }, TIMEOUT_MS)
    }

    private fun findService(): ComponentName? = try {
        app.packageManager.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0)
            .firstNotNullOfOrNull { it.serviceInfo }?.let { ComponentName(it.packageName, it.name) }
    } catch (_: SecurityException) { null }

    private fun installed(): Boolean = try { app.packageManager.getLaunchIntentForPackage(pkg) != null } catch (_: SecurityException) { false }

    private fun fail() {
        s.value = LibraryState.Unavailable
        try { browser?.disconnect() } catch (_: IllegalStateException) { /* already gone */ }
        browser = null; controller = null
    }

    private val connection = object : MediaBrowser.ConnectionCallback() {
        override fun onConnected() {
            val b = browser ?: return
            try {
                val root: String? = b.root
                if (root.isNullOrBlank()) { fail(); return }
                controller = MediaController(app, b.sessionToken)
                b.subscribe(root, subscription)
            } catch (_: IllegalStateException) { fail() } catch (_: SecurityException) { fail() }
        }
        override fun onConnectionFailed() = fail()          // refused: not on the app's allowlist, or no such service
        override fun onConnectionSuspended() = fail()       // the other app died or unbound us
    }

    private val subscription = object : MediaBrowser.SubscriptionCallback() {
        override fun onChildrenLoaded(parentId: String, items: MutableList<MediaBrowser.MediaItem>) {
            val b = browser ?: return
            val nodes = items.map { it.toNode() }
            if (parentId == b.rootSafe()) {
                top = nodes
                if (nodes.isEmpty()) { fail(); return }
                LibraryMapper.shelves(nodes).filter { !it.playable }.forEach { shelf ->
                    try { b.subscribe(shelf.id, this) } catch (_: IllegalStateException) { children[shelf.id] = emptyList() }
                }
            } else {
                children[parentId] = nodes
            }
            publish()
        }
        override fun onError(parentId: String) {
            if (parentId == browser?.rootSafe()) fail() else { children[parentId] = emptyList(); publish() }
        }
    }

    private fun publish() {
        if (closed) return
        val shelves = LibraryMapper.shelves(top).filter { !it.playable }
        val rows = LibraryMapper.rows(top, children)
        val next = LibraryMapper.state(rows)
        // While shelves are still loading, an empty first answer is not yet a refusal.
        if (next == LibraryState.Unavailable && shelves.any { it.id !in children }) return
        s.value = next
    }

    private fun MediaBrowser.rootSafe(): String? = try { root } catch (_: IllegalStateException) { null }

    private fun MediaBrowser.MediaItem.toNode() = LibNode(
        id = mediaId.orEmpty(),
        title = description.title?.toString().orEmpty(),
        subtitle = description.subtitle?.toString().orEmpty(),
        browsable = isBrowsable, playable = isPlayable,
    )

    private companion object { const val TIMEOUT_MS = 8_000L }
}
