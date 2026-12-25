package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.Context
import dev.kuntal.cockpit.CarWatch
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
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

/**
 * The week, round five: stops by touch and by voice on a real route of our map, through the real MainActivity
 * (docs/teams/findings/drive.md). On the head unit here, on the S24's window in [DriveWeekFivePhoneTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class DriveWeekFiveTest : DriveWeekRig() {
    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.9756, 77.6406))
    private val pump = Destination("HP Petrol", "MG Road, Bengaluru", LatLon(12.9756, 77.6186))
    private val roads = FakeRoads(listOf(pump))
    private val book get() = ReminderBook.get(app)
    private val stops get() = maps.nav.stops.list.value.map { it.name }

    @Before fun clean() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
        cleanRecords(); StartVolumeOnce.done = true
        book.remove(book.all().map { it.id })
    }
    @After fun over() { StartVolumeOnce.done = false; maps.nav.stop(); book.remove(book.all().map { it.id }) }

    /** Toit picked by touch ("Where to?"), guiding on our map from MG Road. */
    private fun byTouch(full: Boolean): HomeDriver {
        if (!full) lite()
        gpsOn()
        val client = OpenRoute(pause = {}, get = roads::get)
        fun put(on: Any) = on.javaClass.getDeclaredField("client").apply { isAccessible = true }.set(on, client)
        put(maps.nav)
        // the place search holds the client too: without this "navigate to HP Petrol" found no internet and went to Google Maps
        put(OpenNav::class.java.getDeclaredField("finder").apply { isAccessible = true }.get(maps.nav))
        val d = drive("Split")
        d.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS)
        fix(36f, 12.9756, 77.6070); d.settle(1_000)
        maps.nav.go(toit)
        assertTrue("${maps.nav.state.value}", d.waitReal(5_000) { maps.nav.state.value is NavState.Guiding })
        d.settle(500)
        return d
    }

    private fun said(d: HomeDriver, words: String): String {
        Meg.get(app).inject(words)
        d.waitReal(4_000) { Meg.get(app).ui.value is MegUi.Speaking }
        return (Meg.get(app).ui.value as? MegUi.Speaking)?.says.orEmpty().also { Meg.get(app).cancel(); d.settle(300) }
    }

    private fun addPump(d: HomeDriver) {
        maps.nav.stops.add("petrol pump") { }
        assertTrue("$stops", d.waitReal(5_000) { stops.isNotEmpty() && (maps.nav.state.value as? NavState.Guiding)?.rerouting == false })
        d.settle(500)
    }

    @Test fun addAPetrolPumpWorksOnATripPickedByTouch() = pumpByVoice(full = true)
    @Test fun addAPetrolPumpWorksOnATripPickedByTouchInLite() = pumpByVoice(full = false)
    private fun pumpByVoice(full: Boolean) {
        val d = byTouch(full)
        val says = said(d, "add a petrol pump")
        assertFalse("our map is guiding to Toit: $says", "no trip" in says.lowercase())
        assertTrue("she said \"$says\"", d.waitReal(3_000) { stops == listOf(pump.name) })
    }

    /** The control: the same trip asked of her. */
    @Test fun addAPetrolPumpWorksOnATripSheStarted() {
        val d = byTouch(full = true)
        Meg.get(app).inject("navigate to HP Petrol")
        assertTrue(d.waitReal(4_000) { Meg.get(app).ui.value is MegUi.Speaking })
        Meg.get(app).cancel(); d.settle(500)
        val says = said(d, "add a petrol pump")
        assertTrue("she said \"$says\"", "Added HP Petrol" in says)
        assertEquals(listOf(pump.name), stops)
    }

    @Test fun theCrossTakesTheStopOffAndTheDriveGoesOn() {
        val d = byTouch(full = false)
        addPump(d)
        assertTrue("${d.texts()}", d.has(pump.name))
        val chip = requireNotNull(d.find(pump.name))
        d.tapAt(CROSS_X, (chip.y0 + chip.y1) / 2f)
        assertTrue("$stops", d.waitReal(3_000) { stops.isEmpty() })
        d.settle(500)
        assertFalse("${Meg.get(app).ui.value}; ${d.texts()}", d.has(pump.name))
        assertTrue(maps.nav.state.value is NavState.Guiding)
    }

    /** She started the trip, the stop is behind her; "remove the stop" has nothing to take off. */
    @Test fun removeTheStopWithNoneLeftSaysThereIsNone() {
        val d = byTouch(full = true)
        Meg.get(app).inject("navigate to HP Petrol")
        assertTrue(d.waitReal(4_000) { Meg.get(app).ui.value is MegUi.Speaking })
        Meg.get(app).cancel(); d.settle(500)
        val says = said(d, "remove the stop")
        assertFalse("taking a stop off is built: $says", "isn't ready" in says)
        assertFalse("nothing was taken off: $says", "Done" in says)
    }

    /** At the pump, engine running: the stop is the next "turn", close by for as long as the car stands there. */
    @Test fun aReminderDueWhileStandingAtTheStopIsSaidThere() {
        val d = byTouch(full = false)
        addPump(d)
        repeat(3) { fix(18f, 12.9756, 77.6178 + it * 0.00003); d.settle(1_000) }                  // about 80 m before it
        book.add(System.currentTimeMillis() - 1_000, "call Rahul", Lang.En)
        val said = mutableSetOf<String>()
        repeat(150) { i -> fix(0f, 12.9756, 77.61786 + i % 2 * 0.000001); d.settle(2_000); said += told() }
        assertTrue("five minutes at a standstill, and not a word: $said", said.any { "call Rahul" in it })
    }

    private fun told(): List<String> {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return shadowOf(nm).allNotifications.map { it.extras.getCharSequence("android.text").toString() } +
            listOfNotNull((Meg.current()?.ui?.value as? MegUi.Speaking)?.says)
    }

    private companion object { const val CROSS_X = 24f + 16 + 300 - 28 }
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class DriveWeekFivePhoneTest : DriveWeekFiveTest()
