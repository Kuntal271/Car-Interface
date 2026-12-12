package dev.kuntal.cockpit.source

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.MediaState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import org.robolectric.shadows.ShadowSystemClock
import java.lang.reflect.Proxy

/**
 * Robolectric's MediaSessionManager ignores the notification-listener component it is given; the platform (MediaSessionService)
 * refuses with SecurityException unless that component holds notification-listener access. This shadow adds exactly that check,
 * against NotificationManager.isNotificationListenerAccessGranted, so a test can grant and revoke access as Settings would.
 */
@Implements(MediaSessionManager::class)
class ShadowGatedMediaSessionManager : ShadowMediaSessionManager() {
    private fun enforce(listener: ComponentName?) {
        val nm = ApplicationProvider.getApplicationContext<Context>().getSystemService(NotificationManager::class.java)
        if (listener == null || !nm.isNotificationListenerAccessGranted(listener)) throw SecurityException("Missing permission to control media.")
    }

    @Implementation override fun getActiveSessions(listener: ComponentName?): List<MediaController> {
        enforce(listener); return super.getActiveSessions(listener)
    }

    @Implementation override fun addOnActiveSessionsChangedListener(
        l: MediaSessionManager.OnActiveSessionsChangedListener, listener: ComponentName?, handler: android.os.Handler?,
    ) { enforce(listener); super.addOnActiveSessionsChangedListener(l, listener, handler) }
}

/**
 * STRESS-18 on Android: [SessionMediaSource] against the framework's MediaSessionManager / MediaController (Robolectric, SDK 30) and
 * coroutine virtual time. Revoking notification access sends the app nothing; the check at the next resume must notice it (the grant
 * is changed in Settings, so the app is always resumed afterwards). Nothing polls the other process on a timer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [ShadowGatedMediaSessionManager::class])
class SessionMediaSourceAccessTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val listener = ComponentName(ctx, MediaListener::class.java)
    private val notifications get() = shadowOf(ctx.getSystemService(NotificationManager::class.java))
    private val sessions get() = Shadow.extract<ShadowGatedMediaSessionManager>(ctx.getSystemService(MediaSessionManager::class.java))

    private fun access(granted: Boolean) = notifications.setNotificationListenerAccessGranted(listener, granted)

    /** A player's session: a real MediaController over a fake session binder that records the transport calls it receives. */
    private class Player(val controller: MediaController, val calls: MutableList<Pair<String, List<Any?>>>)

    private fun player(title: String, durationMs: Long, actions: Long, pkg: String = "com.example.player"): Player {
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
        shadowOf(c).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist").putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs).build())
        shadowOf(c).setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 30_000, 1f).setActions(actions).build())
        return Player(c, calls)
    }

    private fun defaultOf(t: Class<*>): Any? = when (t) {
        java.lang.Boolean.TYPE -> false; Integer.TYPE -> 0; java.lang.Long.TYPE -> 0L; java.lang.Float.TYPE -> 0f; else -> null
    }

    private val seekable = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SEEK_TO
    private val notSeekable = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE

    @Before fun clean() { ShadowMediaSessionManager.reset() }

    @Test fun `revoked access is noticed at the next resume, and granting it again brings the player back`() = runTest {
        access(true)
        sessions.addController(player("Midnight City", 243_000, seekable).controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()
        assertFalse(source.needsAccess)
        assertEquals("Midnight City", source.state.value?.track?.title)

        access(false)                                       // Settings -> Notification access -> off: the app is not told
        advanceTimeBy(10_000); runCurrent()
        assertNotNull("no timer asks the system (no callback for revocation either)", source.state.value)

        source.onForeground(); runCurrent()                     // back from Settings
        assertTrue("at the resume the screen asks for access again", source.needsAccess)
        assertNull(source.state.value)

        advanceTimeBy(10_000); runCurrent()
        assertTrue("still waiting while access stays off", source.needsAccess)

        access(true)
        source.onForeground(); runCurrent()
        assertFalse("granted again: picked up without a restart", source.needsAccess)
        assertEquals("Midnight City", source.state.value?.track?.title)
    }

    @Test fun `without access from the start the source asks for it, and finds the player once granted`() = runTest {
        access(false)
        sessions.addController(player("Genesis", 235_000, seekable).controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()
        assertTrue(source.needsAccess)
        assertNull(source.state.value)

        access(true)
        advanceTimeBy(60_000); runCurrent()
        assertTrue("no retry loop while the app stays in front", source.needsAccess)
        source.onForeground(); runCurrent()
        assertFalse(source.needsAccess)
        assertEquals("Genesis", source.state.value?.track?.title)
    }

    @Test fun `a player without ACTION_SEEK_TO ignores seeks, a seekable one gets them clamped`() = runTest {
        access(true)
        val radio = player("Live radio", 600_000, notSeekable)
        sessions.addController(radio.controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()

        val st = source.state.value!!
        assertFalse(st.seekable); assertFalse(st.canSeek)
        source.seekTo(60)
        assertTrue("no seek reached the player", radio.calls.none { it.first == "seekTo" })

        // Positive control: same path, a player that lists ACTION_SEEK_TO, does receive the seek (clamped to the track).
        ShadowMediaSessionManager.reset()
        val song = player("Nightcall", 258_000, seekable)
        val other = SessionMediaSource(ctx)
        sessions.addController(song.controller)
        backgroundScope.launch { other.run() }
        runCurrent()
        assertTrue(other.state.value!!.canSeek)
        other.seekTo(60); other.seekTo(9_999)
        assertEquals(listOf(60_000L, 258_000L), song.calls.filter { it.first == "seekTo" }.map { it.second.last() })
    }

    @Test fun `a live stream without a length ignores seeks even when the player lists ACTION_SEEK_TO`() = runTest {
        access(true)
        val live = player("Live set", 0, seekable)
        sessions.addController(live.controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()
        assertFalse(source.state.value!!.canSeek)
        source.seekTo(30)
        assertTrue(live.calls.none { it.first == "seekTo" })
    }

    /** Queue reads that reached the player's process (the fake session binder records them; metadata and state are shadowed). */
    private fun Player.reads() = calls.count { it.first == "getQueue" }

    @Test fun `what is shown comes from the player's callbacks, and a position tick makes no call into the player`() = runTest {
        access(true)
        val song = player("Midnight City", 243_000, seekable)
        sessions.addController(song.controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()
        val seen = mutableListOf<MediaState?>()
        backgroundScope.launch { source.state.collect { seen += it } }       // Home on screen
        runCurrent()
        val before = song.reads()
        // the controller now answers differently, but the player sent no callback: a source that re-reads on its tick would show it
        shadowOf(song.controller).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Re-read").build())
        seconds(5)
        assertEquals("ticks re-read nothing from the player", before, song.reads())
        assertEquals("Midnight City", source.state.value?.track?.title)
        assertTrue("the position still moves on", seen.size >= 5)
        assertTrue(source.state.value!!.positionSec >= 34)

        // the player announces a new track: shown from the callback's own argument
        val cb = callbackOf(song.controller)
        cb.onMetadataChanged(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Genesis")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Justice").putLong(MediaMetadata.METADATA_KEY_DURATION, 235_000).build())
        assertEquals("Genesis", source.state.value?.track?.title)
        assertEquals(235, source.state.value?.track?.durationSec)
        cb.onPlaybackStateChanged(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 12_000, 0f).setActions(seekable).build())
        assertFalse(source.state.value!!.playing); assertEquals(12, source.state.value!!.positionSec)
        assertEquals(before, song.reads())
    }

    @Test fun `paused, or with nobody watching, the source does not tick`() = runTest {
        access(true)
        val song = player("Nightcall", 258_000, seekable)
        sessions.addController(song.controller)
        val source = SessionMediaSource(ctx)
        backgroundScope.launch { source.run() }
        runCurrent()
        var emissions = 0
        val first = source.state.value
        seconds(5)
        assertTrue("nobody collects: the value is not refreshed on a timer", first === source.state.value)
        assertTrue("a reader that needs the position gets it brought up to now", source.current()!!.positionSec >= 30)

        callbackOf(song.controller).onPlaybackStateChanged(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 40_000, 0f).build())
        backgroundScope.launch { source.state.collect { emissions++ } }
        runCurrent()
        val afterSubscribe = emissions
        seconds(30)
        assertEquals("paused: no wake-ups at all", afterSubscribe, emissions)
        assertEquals(40, source.state.first()?.positionSec)
    }

    /** [n] seconds on both clocks: the coroutines' virtual time (the tick) and SystemClock (the position). */
    private fun kotlinx.coroutines.test.TestScope.seconds(n: Int) = repeat(n) {
        ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1)); advanceTimeBy(1_000); runCurrent()
    }

    /** The callback the source registered on the player's controller (Robolectric keeps them). */
    private fun callbackOf(c: MediaController): MediaController.Callback = shadowOf(c).callbacks.single()
}
