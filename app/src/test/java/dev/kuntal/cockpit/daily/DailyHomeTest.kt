package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Process
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import java.lang.reflect.Proxy

/**
 * Everyday journeys 13, 14 and 15 (docs/teams/home-daily.md) on Home, in the real MainActivity: the media card driving a real player
 * session (the one the phone demo reads: YouTube Music's), Meg's button, and every default tile and shortcut opening what it says.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyHomeTest : DailyBase() {

    @After fun noPlayers() = ShadowMediaSessionManager.reset()

    // ------------------------------------------------------------------ 13: the media card

    @Test fun mediaCardWithNothingPlayingOpensMedia() {
        val d = drive("Home")
        assertTrue("nothing plays: the card says so: ${d.texts()}", d.has("Nothing playing"))
        d.tap("Open Media")
        assertTrue("Open Media opened Media: ${d.texts()}", d.has("Get YouTube Music") || d.has("Open the music player"))
    }

    @Test fun mediaCardPlayPauseNextAndPrevActOnThePlayerAndTheCardFollows() {
        val song = player("Kesariya", "Arijit Singh")
        val d = drive("Home")
        assertTrue("the card shows what the player plays: ${d.texts()}", d.waitFor { d.has("Kesariya") })
        val playing = d.m.region(PLAY_X0, PLAY_Y0, PLAY_X1, PLAY_Y1)

        d.tapAt(PLAY_X, TRANSPORT_Y)
        assertEquals("play/pause asked the player to pause", listOf("pause"), song.transport())
        assertEquals("the player's state shows paused at once", false, media(d)?.playing)
        assertNotEquals("the button changed from pause to play", playing, d.m.region(PLAY_X0, PLAY_Y0, PLAY_X1, PLAY_Y1))
        song.callback().onPlaybackStateChanged(state(PlaybackState.STATE_PAUSED))     // the player answers
        d.settle()
        d.tapAt(PLAY_X, TRANSPORT_Y)
        assertEquals("a second tap asks it to play", listOf("pause", "play"), song.transport())
        song.callback().onPlaybackStateChanged(state(PlaybackState.STATE_PLAYING))
        d.settle()
        assertEquals("and the button is pause again", playing, d.m.region(PLAY_X0, PLAY_Y0, PLAY_X1, PLAY_Y1))

        d.tapAt(NEXT_X, TRANSPORT_Y)
        assertEquals("next asked the player for the next track", "next", song.transport().last())
        song.callback().onMetadataChanged(meta("Raabta", "Arijit Singh"))           // the player moves on
        d.settle()
        assertTrue("the card shows the new track: ${d.texts()}", d.has("Raabta"))
        assertFalse(d.has("Kesariya"))
        d.tapAt(PREV_X, TRANSPORT_Y)
        assertEquals("prev asked the player for the previous track", "previous", song.transport().last())
        assertEquals("Home", d.screen())
    }

    @Test fun mediaCardMediaLinkOpensMediaWhilePlaying() {
        player("Kesariya", "Arijit Singh")
        val d = drive("Home")
        assertTrue(d.waitFor { d.has("Kesariya") })
        d.tap("Media ›")
        assertTrue("Media opened: ${d.texts()}", d.waitFor { !d.has("Edit Home ›") && d.has("Kesariya") })
    }

    // ------------------------------------------------------------------ 14: Meg's button

    @Test fun megButtonOpensMegListeningAndBackClosesHerWithTheScreenUnchanged() {
        speechRecogniser()                                        // the phone and the unit have Google's
        // Home: the Maps and Radio tiles and the shortcuts (the Climate tile follows the live Canbox, which may arrive meanwhile)
        for ((screen, region) in listOf("Home" to intArrayOf(24, 454, 470, 776), "Settings" to intArrayOf(400, 150, 1140, 520))) {
            val d = drive(screen)
            val words = d.screen()
            val under = d.m.region(region[0], region[1], region[2], region[3])
            d.tapAt(megX(d), MEG_Y)
            val ui = Meg.get(app).ui.value
            assertTrue("$screen: Meg opened listening, saw $ui", ui is MegUi.Listening)
            d.m.key(KeyEvent.KEYCODE_BACK); d.settle()
            assertFalse("$screen: BACK closed Meg", Meg.get(app).ui.value.visible)
            assertEquals("$screen: BACK closed only Meg: the screen is the same", words, d.screen())
            if (screen == "Settings") assertTrue("still on Settings, not sent Home", d.has("Night colours"))
            assertEquals("$screen: the screen under her is unchanged", under, d.m.region(region[0], region[1], region[2], region[3]))
            d.m.finish()
        }
    }

    // ------------------------------------------------------------------ 15: every default tile and shortcut

    @Test fun tilesAndShortcutsEachOpenWhatTheySay() {
        val cases = listOf(
            Triple("Maps tile", TILE_X[0] to TILE_Y, "Google Maps"),
            Triple("Radio tile (no radio app: choose another)", TILE_X[1] to TILE_Y, "Big tiles"),
            Triple("Climate tile", TILE_X[2] to TILE_Y, "Odometer"),
            Triple("Trips shortcut", LINK_X[0] to LINK_Y, "Export CSV"),
            Triple("Parking shortcut", LINK_X[1] to LINK_Y, "Exit"),
            Triple("Diagnostics shortcut", LINK_X[2] to LINK_Y, "Command guard"),
            Triple("Sound shortcut", LINK_X[3] to LINK_Y, "Sound is set on the unit"),
        )
        for ((what, at, expect) in cases) {
            val d = drive("Home")
            d.tapAt(at.first, at.second)
            assertTrue("$what opens what it says (\"$expect\"): ${d.texts()}", d.waitFor { d.has(expect) })
            assertNull("$what launched no other app", shadowOf(app).nextStartedActivity?.takeIf { it.action != PERMISSIONS })
            if (expect != "Exit") {                                // Parking may be the rear view (demo reverse): BACK stays there on purpose
                d.m.key(KeyEvent.KEYCODE_BACK); d.settle()
                assertEquals("$what: BACK returns Home", "Home", d.screen())
            }
            d.m.finish()
        }
    }

    @Test fun theDashCamShortcutStartsTheDashCamOrSaysTrulyThatNoneAnswered() {
        val d = drive("Home")
        while (shadowOf(app).nextStartedActivity != null) Unit
        d.tapAt(LINK_X[4], LINK_Y)
        assertEquals("the dash cam (video camera) was started", MediaStore.INTENT_ACTION_VIDEO_CAMERA, shadowOf(app).nextStartedActivity?.action)
        assertFalse("and no notice says it was not", d.waitFor(MonkeyHarness.SETTLE_MS) { d.has(NO_DASHCAM) })
        shadowOf(app).checkActivities(true)                      // a unit without a dash cam app
        d.tapAt(LINK_X[4], LINK_Y)
        assertTrue("the notice says none answered: ${d.texts()}", d.waitFor { d.has(NO_DASHCAM) })
        assertEquals("Home", d.screen())
    }

    @Test fun theRadioTileWithoutDemoDataSaysSoAndOffersToReplaceIt() {
        settings { it.copy(demoData = false) }
        val d = drive("Home")
        assertTrue("the tile says there is no radio app: ${d.texts()}", d.has("No radio app") && d.has("Tap to replace"))
        d.tapAt(TILE_X[1], TILE_Y)
        assertEquals("its tap opens Settings > Home to put something else there", "Settings > Home", d.screen())
    }

    // ------------------------------------------------------------------ helpers

    /** A speech recogniser on the device and the microphone allowed, as on the owner's phone. */
    private fun speechRecogniser() {
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val c = ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService")
        shadowOf(app.packageManager).addServiceIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForService(c, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
    }

    /** Meg's button in the status bar: 22 px left of the first readout (the outside temperature, icon + 6 px + text). */
    private fun megX(d: HomeDriver): Float {
        val temp = d.seen().first { it.y1 <= MonkeyHarness.STATUS_H && it.x0 > 900f && (it.text.endsWith("°") || it.text == "–") }
        return temp.x0 - READOUT_ICON - READOUT_GAP - MEG_W / 2
    }

    private fun media(d: HomeDriver) = ViewModelProvider(d.m.activity)[CockpitViewModel::class.java].data.value.media?.state?.value

    /** A player's session: a real MediaController over a fake session binder that records the transport calls it receives. */
    private class Player(val controller: MediaController, val calls: MutableList<String>) {
        fun transport() = calls.filter { it in setOf("play", "pause", "next", "previous") }
        fun callback(): MediaController.Callback = shadowOf(controller).callbacks.last()
    }

    private fun player(title: String, artist: String): Player {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(ComponentName(app, MediaListener::class.java), true)
        val calls = mutableListOf<String>()
        val iface = Class.forName("android.media.session.ISessionController")
        val binder = Binder()
        val session = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { self, m, args ->
            when (m.name) {
                "asBinder" -> binder
                "equals" -> self === args?.get(0)
                "hashCode" -> System.identityHashCode(self)
                "toString" -> "FakeSession($title)"
                else -> { calls += m.name; defaultOf(m.returnType) }
            }
        }
        val ctor = MediaSession.Token::class.java.declaredConstructors.first { c -> c.parameterTypes.any { it == iface } }
        ctor.isAccessible = true
        val token = ctor.newInstance(*ctor.parameterTypes.map { if (it == iface) session else Process.myUid() }.toTypedArray()) as MediaSession.Token
        val c = MediaController(app, token)
        shadowOf(c).setPackageName("com.google.android.apps.youtube.music")
        shadowOf(c).setMetadata(meta(title, artist))
        shadowOf(c).setPlaybackState(state(PlaybackState.STATE_PLAYING))
        Shadow.extract<ShadowMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(c)
        return Player(c, calls)
    }

    private fun meta(title: String, artist: String) = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
        .putString(MediaMetadata.METADATA_KEY_ARTIST, artist).putLong(MediaMetadata.METADATA_KEY_DURATION, SONG_MS).build()

    private fun state(s: Int) = PlaybackState.Builder().setState(s, POSITION_MS, if (s == PlaybackState.STATE_PLAYING) 1f else 0f)
        .setActions(ACTIONS).build()

    private fun defaultOf(t: Class<*>): Any? = when (t) {
        java.lang.Boolean.TYPE -> false; Integer.TYPE -> 0; java.lang.Long.TYPE -> 0L; java.lang.Float.TYPE -> 0f; else -> null
    }

    private companion object {
        const val PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"
        const val NO_DASHCAM = "No dash cam app found on this unit"
        const val TRANSPORT_Y = 382f
        const val PREV_X = 391f
        const val PLAY_X = 510f
        const val NEXT_X = 630f
        const val PLAY_X0 = 470; const val PLAY_Y0 = 352; const val PLAY_X1 = 552; const val PLAY_Y1 = 412
        const val SONG_MS = 268_000L
        const val POSITION_MS = 30_000L
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO
        const val READOUT_ICON = 22f
        const val READOUT_GAP = 6f + 22f
        const val MEG_W = 76f
        const val MEG_Y = 28f
        const val TILE_Y = 540f
        const val LINK_Y = 720f
        val TILE_X = floatArrayOf(24f + 110, 255f + 110, 485f + 110)
        val LINK_X = floatArrayOf(24f + 63, 162f + 63, 301f + 63, 439f + 63, 578f + 63)
    }
}
