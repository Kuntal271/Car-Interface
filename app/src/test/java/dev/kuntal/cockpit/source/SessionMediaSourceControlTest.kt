package dev.kuntal.cockpit.source

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Looper
import android.os.Process
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.MegMedia
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.ui.screens.MediaRoute
import dev.kuntal.cockpit.ui.screens.MusicApp
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.voice.core.MediaOp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import org.robolectric.shadows.ShadowSystemClock
import java.lang.reflect.Proxy
import java.time.Duration

/**
 * The media team's breaks of [SessionMediaSource], each one a test that failed before its fix: controls and shown state that
 * disagreed with the player, a quick double tap, a player dying beside a live one, access granted with nothing playing, covers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [ShadowGatedMediaSessionManager::class])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class SessionMediaSourceControlTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val listener = ComponentName(ctx, MediaListener::class.java)
    private val notifications get() = shadowOf(ctx.getSystemService(NotificationManager::class.java))
    private val sessions get() = Shadow.extract<ShadowGatedMediaSessionManager>(ctx.getSystemService(MediaSessionManager::class.java))
    private fun access(granted: Boolean) = notifications.setNotificationListenerAccessGranted(listener, granted)

    /** A player's session: a real MediaController over a fake session binder that records the transport calls it receives. */
    private class Player(val controller: MediaController, val calls: MutableList<Pair<String, List<Any?>>>)

    private fun player(title: String?, durationMs: Long, actions: Long, pkg: String = "com.example.player", state: Int = PlaybackState.STATE_PLAYING, art: Bitmap? = null): Player {
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val iface = Class.forName("android.media.session.ISessionController")
        val binder = Binder()
        val session = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { self, m, args ->
            when (m.name) {
                "asBinder" -> binder
                "equals" -> self === args?.get(0)
                "hashCode" -> System.identityHashCode(self)
                "toString" -> "FakeSession($title)"
                else -> { calls += m.name to args.orEmpty().toList(); defaultOf(m.returnType) }
            }
        }
        val ctor = MediaSession.Token::class.java.declaredConstructors.first { c -> c.parameterTypes.any { it == iface } }
        ctor.isAccessible = true
        val token = ctor.newInstance(*ctor.parameterTypes.map { if (it == iface) session else Process.myUid() }.toTypedArray()) as MediaSession.Token
        val c = MediaController(ctx, token)
        shadowOf(c).setPackageName(pkg)
        if (title != null) shadowOf(c).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist").putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            .apply { if (art != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art) }.build())
        shadowOf(c).setPlaybackState(PlaybackState.Builder().setState(state, 30_000, 1f).setActions(actions).build())
        return Player(c, calls)
    }

    private fun defaultOf(t: Class<*>): Any? = when (t) {
        java.lang.Boolean.TYPE -> false; Integer.TYPE -> 0; java.lang.Long.TYPE -> 0L; java.lang.Float.TYPE -> 0f; else -> null
    }

    private val seekable = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SEEK_TO
    private val notSeekable = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE

    private val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SEEK_TO

    @Before fun clean() { ShadowMediaSessionManager.reset(); access(true) }

    /** Covers are made in the callback itself here, unless a test gives the thread they are made on. */
    private fun TestScope.started(vararg players: Player, covers: CoroutineDispatcher = Dispatchers.Unconfined): SessionMediaSource {
        players.forEach { sessions.addController(it.controller) }
        val source = SessionMediaSource(ctx, covers)
        backgroundScope.launch { source.run() }
        runCurrent()
        return source
    }
    private fun callbackOf(c: MediaController): MediaController.Callback = shadowOf(c).callbacks.single()
    private fun Player.sent(name: String) = calls.filter { it.first == name }
    private fun state(s: Int, pos: Long = 30_000) = PlaybackState.Builder().setState(s, pos, if (s == PlaybackState.STATE_PLAYING) 1f else 0f).setActions(actions).build()

    @Test fun `a quick double tap on play-pause pauses then plays, it does not pause twice`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song)
        source.toggle(); source.toggle()                   // the player has not answered the first tap yet
        assertEquals(listOf("pause", "play"), song.calls.map { it.first }.filter { it == "pause" || it == "play" })
        assertTrue("the button shows the last ask", source.state.value!!.playing)
    }

    @Test fun `the shown play state follows the tap at once, then the player's answer, and gives up on a player that ignores it`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song)
        source.pause()
        assertFalse("shown paused at once", source.state.value!!.playing)
        callbackOf(song.controller).onPlaybackStateChanged(state(PlaybackState.STATE_PLAYING))      // a late position report
        assertFalse("an answer that is not the ask yet does not flip the button back", source.state.value!!.playing)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3)); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertTrue("the player kept playing: after the hold the screen says so", source.state.value!!.playing)
    }

    @Test fun `buffering shows as playing, so the button offers pause`() = runTest {
        val song = player("Kesariya", 268_000, actions, state = PlaybackState.STATE_BUFFERING)
        val source = started(song)
        assertTrue(source.state.value!!.playing)
        source.toggle()
        assertEquals("pause", song.calls.last { it.first == "pause" || it.first == "play" }.first)
    }

    @Test fun `an error state shows the player's message`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song)
        callbackOf(song.controller).onPlaybackStateChanged(
            PlaybackState.Builder().setState(PlaybackState.STATE_ERROR, 0, 0f).setErrorMessage("No connection").build(),
        )
        assertEquals("No connection", source.state.value!!.error)
        assertFalse(source.state.value!!.playing)
    }

    @Test fun `shuffle turns off again, and the chip shows what was sent`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song)
        source.setShuffle(!source.state.value!!.shuffle)
        assertTrue(source.state.value!!.shuffle)
        source.setShuffle(!source.state.value!!.shuffle)
        assertFalse(source.state.value!!.shuffle)
        val args = song.sent("sendCustomAction").map { it.second.filterIsInstance<android.os.Bundle>().single().getInt("android.support.v4.media.session.action.ARGUMENT_SHUFFLE_MODE") }
        assertEquals(listOf(1, 0), args)
    }

    @Test fun `repeat is shown, and a new player starts from off rather than the last player's mode`() = runTest {
        val a = player("Kesariya", 268_000, actions)
        val source = started(a)
        source.cycleRepeat()
        assertEquals(RepeatMode.All, source.state.value!!.repeat)
        val b = player("Raabta", 200_000, actions, pkg = "com.other")
        sessions.addController(b.controller)                // b plays too: the list changes, b is picked (first playing)
        callbackOf(a.controller).onSessionDestroyed()
        runCurrent()
        assertEquals("Raabta", source.state.value!!.track!!.title)
        assertEquals(RepeatMode.Off, source.state.value!!.repeat)
        source.cycleRepeat()
        assertEquals(RepeatMode.All, source.state.value!!.repeat)
    }

    @Test fun `a player that dies while another is alive hands over to it`() = runTest {
        val a = player("Kesariya", 268_000, actions)
        val b = player("Raabta", 200_000, actions, pkg = "com.other", state = PlaybackState.STATE_PAUSED)
        val source = started(a, b)
        assertEquals("Kesariya", source.state.value!!.track!!.title)
        callbackOf(a.controller).onSessionDestroyed()       // the list callback may come first or not at all
        assertEquals("Raabta", source.state.value?.track?.title)
    }

    @Test fun `a new silent session does not replace the paused song on screen`() = runTest {
        val song = player("Kesariya", 268_000, actions, state = PlaybackState.STATE_PAUSED)
        val source = started(song)
        val voice = player(null, 0, 0, pkg = "com.voice", state = PlaybackState.STATE_NONE)
        sessions.addController(voice.controller)
        runCurrent()
        assertEquals("Kesariya", source.state.value?.track?.title)
    }

    @Test fun `a second listed player that starts takes over the screen and the buttons`() = runTest {
        val a = player("Kesariya", 268_000, actions, state = PlaybackState.STATE_PAUSED)
        val b = player("Raabta", 200_000, actions, pkg = "com.other", state = PlaybackState.STATE_PAUSED)
        val source = started(a, b)
        assertEquals("Kesariya", source.state.value?.track?.title)
        shadowOf(b.controller).setPlaybackState(state(PlaybackState.STATE_PLAYING))      // no list change: only its own callback
        callbackOf(b.controller).onPlaybackStateChanged(b.controller.playbackState)
        assertEquals("Raabta", source.state.value?.track?.title)
        source.pause()
        assertTrue("pause reached the playing app", b.sent("pause").isNotEmpty())
        assertTrue("the paused one got nothing", a.sent("pause").isEmpty())
    }

    @Test fun `a player that starts a moment before the shown one pauses is taken once the shown one stops`() = runTest {
        val a = player("Kesariya", 268_000, actions)
        val b = player("Raabta", 200_000, actions, pkg = "com.other", state = PlaybackState.STATE_PAUSED)
        val source = started(a, b)
        shadowOf(b.controller).setPlaybackState(state(PlaybackState.STATE_PLAYING))
        callbackOf(b.controller).onPlaybackStateChanged(b.controller.playbackState)
        assertEquals("the shown one still plays, so it stays", "Kesariya", source.state.value?.track?.title)
        shadowOf(a.controller).setPlaybackState(state(PlaybackState.STATE_PAUSED))
        callbackOf(a.controller).onPlaybackStateChanged(a.controller.playbackState)
        assertEquals("Raabta", source.state.value?.track?.title)
    }

    @Test fun `a second player that only pauses or stops changes nothing`() = runTest {
        val a = player("Kesariya", 268_000, actions, state = PlaybackState.STATE_PAUSED)
        val b = player("Raabta", 200_000, actions, pkg = "com.other", state = PlaybackState.STATE_NONE)
        val source = started(a, b)
        shadowOf(b.controller).setPlaybackState(state(PlaybackState.STATE_PAUSED))
        callbackOf(b.controller).onPlaybackStateChanged(b.controller.playbackState)
        assertEquals("Kesariya", source.state.value?.track?.title)
    }

    @Test fun `coming back to Cockpit shows the player that started while it was away`() = runTest {
        val a = player("Kesariya", 268_000, actions, state = PlaybackState.STATE_PAUSED)
        val b = player("Raabta", 200_000, actions, pkg = "com.other", state = PlaybackState.STATE_PAUSED)
        val source = started(a, b)
        shadowOf(b.controller).setPlaybackState(state(PlaybackState.STATE_PLAYING))      // no callback heard at all
        source.onForeground(); runCurrent()
        assertEquals("Raabta", source.state.value?.track?.title)
    }

    @Test fun `access given with nothing playing leaves the access card at once`() = runTest {
        access(false)
        val source = started()
        assertTrue(source.accessNeeded.value)
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch { source.accessNeeded.collect { seen += it } }
        runCurrent()
        access(true); source.onForeground(); runCurrent()
        assertFalse(source.accessNeeded.value)
        assertEquals("the screen was told", listOf(true, false), seen)
        assertNull(source.state.value)
    }

    @Test fun `the cover comes with its track and goes with it`() = runTest {
        val big = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
        val song = player("Kesariya", 268_000, actions, art = big)
        val source = started(song)
        val art = source.state.value!!.art
        assertNotNull(art)
        assertEquals(384, art!!.width)
        assertEquals(0xFF336699.toInt(), art.argb[art.argb.size / 2])
        callbackOf(song.controller).onMetadataChanged(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Raabta").build())
        assertNull("a new track without a cover never shows the old one", source.state.value!!.art)
    }

    @Test fun `the same track sent again keeps its cover object, so the screen does not rebuild it`() = runTest {
        val big = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888)
        val song = player("Kesariya", 268_000, actions, art = big)
        val source = started(song)
        val meta = { MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Kesariya").putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 268_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, big).build() }
        callbackOf(song.controller).onMetadataChanged(meta())
        val first = source.state.value!!.art
        callbackOf(song.controller).onMetadataChanged(meta())
        assertTrue(first != null && first === source.state.value!!.art)
    }

    private fun meta(title: String, cover: Bitmap?, rated: Boolean = false) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist")
        .apply { if (cover != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover) }
        .apply { if (rated) putRating(MediaMetadata.METADATA_KEY_USER_RATING, android.media.Rating.newThumbRating(true)) }.build()

    private fun cover(argb: Long) = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(argb.toInt()) }

    @Test fun `the title shows at once and the cover when it is made, off the callback`() = runTest {
        val song = player("Kesariya", 268_000, actions, art = cover(0xFF336699))
        val source = started(song, covers = StandardTestDispatcher(testScheduler, "covers"))
        runCurrent(); idleMain()
        assertNotNull(source.state.value!!.art)
        callbackOf(song.controller).onMetadataChanged(meta("Raabta", cover(0xFF993366)))
        assertEquals("Raabta", source.state.value!!.track!!.title)
        assertNull("never the last song's cover", source.state.value!!.art)
        runCurrent(); idleMain()
        assertEquals(0xFF993366.toInt(), source.state.value!!.art!!.argb[0])
    }

    @Test fun `a cover still being made when the next song comes is never shown`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song, covers = StandardTestDispatcher(testScheduler, "covers"))
        val cb = callbackOf(song.controller)
        cb.onMetadataChanged(meta("Raabta", cover(0xFF993366)))
        cb.onMetadataChanged(meta("Tum Hi Ho", null))
        runCurrent(); idleMain()
        assertEquals("Tum Hi Ho", source.state.value!!.track!!.title)
        assertNull(source.state.value!!.art)
    }

    @Test fun `a like, sent as new metadata, neither blanks the cover nor makes it again`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song, covers = StandardTestDispatcher(testScheduler, "covers"))
        val cb = callbackOf(song.controller)
        val art = cover(0xFF993366)
        cb.onMetadataChanged(meta("Raabta", art))
        cb.onMetadataChanged(meta("Raabta", art, rated = true))          // while the cover is still being made
        runCurrent(); idleMain()
        val first = source.state.value!!.art
        assertNotNull(first); assertTrue(source.state.value!!.liked)
        cb.onMetadataChanged(meta("Raabta", art))
        assertTrue("the same picture, at once", first === source.state.value!!.art)
    }

    private fun idleMain() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `a player that plays without saying a title can be paused and skipped, by Meg and by the button`() = runTest {
        val radio = player(null, 0, actions, pkg = "com.vendor.radio")
        val source = started(radio)
        assertNull("nothing to show of it", source.state.value)
        assertTrue("the Controls tab stays", source.keyFallback)
        assertTrue(MegMedia.media(source, MediaOp.Next)); assertTrue(MegMedia.media(source, MediaOp.Pause))
        assertEquals(1, radio.sent("next").size); assertEquals(1, radio.sent("pause").size)
        callbackOf(radio.controller).onPlaybackStateChanged(state(PlaybackState.STATE_PAUSED))
        source.playPause()
        assertEquals("paused, so the button plays", 1, radio.sent("play").size)
        callbackOf(radio.controller).onPlaybackStateChanged(state(PlaybackState.STATE_PLAYING))
        source.playPause()
        assertEquals("playing, so the button pauses", 2, radio.sent("pause").size)
    }

    @Test fun `a silent player without a title is still nobody to say Playing for`() = runTest {
        val voice = player(null, 0, 0, pkg = "com.voice", state = PlaybackState.STATE_NONE)
        val source = started(voice)
        assertFalse(source.keyFallback)
        assertFalse(MegMedia.media(source, MediaOp.Play))
        assertTrue(voice.sent("play").isEmpty())
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `the Controls tab comes by itself when a player without a title starts while Media is open`() = runTest {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()
        val phone = player(null, 0, actions, pkg = "com.vendor.bluetooth", state = PlaybackState.STATE_NONE)
        val source = started(phone)
        val screen = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val music = MusicApp(installed = true, library = null, onShow = {}, onGet = {})
        screen.get().setContent { DesignCanvas { MediaRoute(source, SystemVolume(null, frozen = true), null, {}, null, {}, {}, music) } }
        fun shown(): List<String> { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); return texts(screen.get()) }
        try {
            shown().let { assertTrue("$it", "Nothing playing" in it && "Controls" !in it) }
            callbackOf(phone.controller).onPlaybackStateChanged(state(PlaybackState.STATE_PLAYING))
            shown().let { assertTrue("there to pause it with: $it", "Controls" in it) }
            callbackOf(phone.controller).onPlaybackStateChanged(state(PlaybackState.STATE_STOPPED))
            shown().let { assertTrue("silent again: $it", "Controls" !in it) }
        } finally { screen.pause().stop().destroy(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
    }

    private fun texts(a: ComponentActivity): List<String> {
        fun views(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } }.orEmpty())
        fun words(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::words)
        return views(a.window.decorView).filterIsInstance<RootForTest>().flatMap { words(it.semanticsOwner.unmergedRootSemanticsNode) }
    }

    @Test fun `the position moving on keeps the queue's rows as they are`() = runTest {
        val song = player("Track 1", 268_000, actions)
        val source = started(song)
        val items = (0 until 40).map { MediaSession.QueueItem(android.media.MediaDescription.Builder().setTitle("Track\n$it").build(), it.toLong()) }
        callbackOf(song.controller).onQueueChanged(items.toMutableList())
        callbackOf(song.controller).onPlaybackStateChanged(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f)
            .setActiveQueueItemId(1).setActions(actions).build())
        val before = source.state.value!!
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        val after = source.current()!!
        assertTrue("${before.positionSec} -> ${after.positionSec}", after.positionSec > before.positionSec)
        assertTrue("the very same rows", before.queue === after.queue)
        assertEquals("Track 2", after.queue[2].title)
    }

    @Test fun `the current track outside the player's queue is shown alone and a tap on it starts nothing else`() = runTest {
        val song = player("Kesariya", 268_000, actions)
        val source = started(song)
        val other = MediaSession.QueueItem(android.media.MediaDescription.Builder().setTitle("Someone else").build(), 7)
        callbackOf(song.controller).onQueueChanged(mutableListOf(other))
        assertEquals(listOf("Kesariya"), source.state.value!!.queue.map { it.title })
        source.select(0)
        assertTrue(song.sent("skipToQueueItem").isEmpty())
    }

    @Test fun `a long queue shows a window around the current track, and a tap there plays that row`() = runTest {
        val song = player("Track 120", 268_000, actions)
        val source = started(song)
        val items = (0 until 300).map { MediaSession.QueueItem(android.media.MediaDescription.Builder().setTitle("Track $it").build(), it.toLong()) }
        callbackOf(song.controller).onQueueChanged(items.toMutableList())
        callbackOf(song.controller).onPlaybackStateChanged(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f)
            .setActiveQueueItemId(120).setActions(actions).build())
        val st = source.state.value!!
        assertEquals(50, st.queue.size)
        assertEquals("Track 120", st.track!!.title)
        source.select(st.index + 1)
        assertEquals(121L, song.sent("skipToQueueItem").single().second.last())
    }

    @Test fun `controls with no player send nothing and show nothing`() = runTest {
        val source = started()
        source.play(); source.setShuffle(true); source.cycleRepeat()
        assertNull(source.state.value)
    }
}
