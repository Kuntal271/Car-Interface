package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.media.session.MediaSessionManager
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import java.io.File

/**
 * The everyday-drive tester's findings 6, 7 and 9 (docs/teams/findings/drive.md, claude/team-qa-drive), each through the real
 * MainActivity as the tester wrote it: Home asks for music access instead of saying "Nothing playing", knows a route is running, and
 * counts the first fill-up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekHomeTest : DriveWeekRig() {
    private val listener get() = ComponentName(app, MediaListener::class.java)
    private fun access(on: Boolean) = shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, on)
    private fun plays(p: dev.kuntal.cockpit.source.FakePlayer) =
        Shadow.extract<ShadowGatedMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(p.controller)

    @Before fun clean() { ShadowMediaSessionManager.reset(); cleanRecords() }
    @After fun quiet() = ShadowMediaSessionManager.reset()

    /** 6. The first morning: a song plays from the phone's own app, and Cockpit has not been given notification access yet. */
    @Test fun withoutAccessHomeDoesNotSayNothingIsPlaying() {
        lite()
        access(false)
        plays(dev.kuntal.cockpit.source.FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state()))
        val d = drive("Home")
        d.settle(1_500)
        assertFalse("a song is playing; Cockpit only may not see it: ${d.texts()}", d.has("Nothing playing"))
        assertTrue("it says what is missing: ${d.texts()}", d.has("Allow music access"))
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        d.tap("Allow access")
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue("Android's notification-access page: $opened", opened.any { "NOTIFICATION_LISTENER" in (it.action ?: "") })
    }

    /** 7. On the way to Toit, a look at Home: its Maps tile is the only sign of the map there. */
    @Test fun homeKnowsThatARouteIsRunning() {
        gpsOn()
        val d = drive("Home")
        fix(40f); startGuiding(); fix(40f); d.settle(1_500)
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertFalse("on the way to Toit, Home asks where to: ${d.texts()}", d.has("Where to?"))
        assertTrue("the tile names the place: ${d.texts()}", d.texts().any { "Toit" in it })
    }

    /** Design's review: Lite's header greets, and no longer repeats what the Speed and Trip A cards show. */
    @Test fun liteHomeGreetsInsteadOfRepeatingTheCards() {
        lite()
        val d = drive("Home")
        d.settle(1_000)
        assertFalse("${d.texts()}", d.has("No GPS yet \u00B7 Trip A"))
        val hello = dev.kuntal.cockpit.ui.screens.HomeParts.greeting(java.time.LocalTime.now().hour)
        assertTrue("$hello: ${d.texts()}", d.has(hello))
    }

    /** 9. First fuel stop: 30 L logged, Lite's Home. */
    @Test fun theFirstFillUpIsNotNoFillUps() {
        lite()
        val now = System.currentTimeMillis()
        FileFuelLog(File(app.filesDir, "fuel.tsv")).add(FuelFill(now - 60_000, now - 60_000, 30.0, 3_200))
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Mileage") && !d.has("Loading") })
        d.settle(1_000)
        assertFalse("30 L was logged a minute ago: ${d.texts()}", d.has("No fill-ups yet"))
        assertTrue("${d.texts()}", d.has("1 fill-up logged"))
    }
}
