package dev.kuntal.cockpit.daily

import android.media.AudioManager
import dev.kuntal.cockpit.CarWatch
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * The night version driven as whole days through the real MainActivity (docs/teams/findings/night/everyday.md). The router and the place
 * search are [FakeRoads]; nothing leaves the test. On the head unit here, on the S24's window in [EverydayNightPhoneTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class EverydayNightTest : DriveWeekRig() {
    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.9756, 77.6186))
    private val pump = Destination("HP Petrol", "MG Road, Bengaluru", LatLon(12.9756, 77.6126))
    private val roads = FakeRoads(listOf(pump))
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val book get() = ReminderBook.get(app)
    private var lat = 12.9756
    private var lon = 77.6066
    private var wobble = 0

    @Before fun clean() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
        cleanRecords(); StartVolumeOnce.done = true
        book.remove(book.all().map { it.id })
    }
    @After fun over() {
        audio.mode = AudioManager.MODE_NORMAL; StartVolumeOnce.done = false
        maps.nav.stop(); book.remove(book.all().map { it.id })
    }

    /** Cockpit on Maps, the router faked, Meg up. */
    private fun start(): HomeDriver {
        OpenNav::class.java.getDeclaredField("client").apply { isAccessible = true }.set(maps.nav, OpenRoute(pause = {}, get = roads::get))
        return drive("Split").also { it.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS); go(it, 1, 0.0) }
    }

    /** [s] seconds on at [mps] metres a second east (negative: back west), one fix a second. */
    private fun go(d: HomeDriver, s: Int, mps: Double, north: Double = 0.0) = repeat(s) {
        lon += mps / 108_500; lat += north / 111_320
        val still = if (mps == 0.0 && north == 0.0) (wobble++ % 2) * 1e-7 else 0.0
        val kmh = (Math.hypot(mps, north) * 3.6).toFloat()
        gps.simulateLocation(android.location.Location(android.location.LocationManager.GPS_PROVIDER).apply {
            latitude = lat + still; longitude = lon; accuracy = 5f; speed = kmh / 3.6f
            bearing = if (north > 0) 0f else if (north < 0) 180f else if (mps < 0) 270f else 90f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
        })
        d.settle(1_000)
    }

    private fun route(d: HomeDriver) {
        maps.nav.go(toit)
        assertTrue("${maps.nav.state.value}", d.waitReal(5_000) { maps.nav.state.value is NavState.Guiding })
        d.settle(300)
    }
    /** Turned back along the same road with no signal: the way shown is wrong now, and the screen says why it does not change. */
    @Test fun aUTurnWithNoSignalSaysSoAndDoesNotKeepAsking() {
        lite(); gpsOn()
        val d = start()
        route(d)
        go(d, 30, 14.0)
        roads.online = false; roads.asked.clear()
        go(d, 10, -4.0)
        d.waitReal(2_000) { go(d, 1, -4.0); (maps.nav.state.value as NavState.Guiding).offline }
        var told = 0
        repeat(60) { go(d, 1, -4.0); d.waitReal(15) { false }; if (d.texts().any { t -> "No signal" in t }) told++ }
        assertTrue("told on $told of 60 seconds", told > 50)
        assertTrue("asked ${roads.asked.size} times in a minute", roads.asked.size <= 4)
    }

    private val speaking get() = (Meg.current()?.ui?.value as? MegUi.Speaking)?.says.orEmpty()

    // ---- the commute: route, a call in the middle, arrival, the trip and its postcard ----------------------------------------------------

    @Test fun theCommuteInLiteAfterSunset() {
        lite(); gpsOn()
        settings { it.copy(theme = ThemeId("Highway"), themePlan = ThemePlan(night = ThemeId("NeonRain")), nightLook = NightLook.Always) }
        val d = start()
        route(d)
        go(d, 30, 14.0)
        book.add(System.currentTimeMillis() - 1_000, "call Rahul", Lang.En)
        var heard = false
        repeat(20) { go(d, 1, 14.0); heard = heard || "call Rahul" in speaking }
        assertTrue("the reminder on the way", heard)
        repeat(12) { if ("call Rahul" !in speaking) go(d, 1, 6.0) }
        audio.mode = AudioManager.MODE_IN_CALL; go(d, 20, 8.0)
        assertTrue("guided on through the call: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        audio.mode = AudioManager.MODE_NORMAL
        while (lon < toit.at.lon - 0.0001) go(d, 1, 14.0)
        assertTrue("${maps.nav.state.value}", maps.nav.state.value is NavState.Arrived)
        // the trip itself needs the real clock (the GPS source polls on it): what it would be saved with
        assertEquals("the look it is driven in", "NeonRain", stored.let { s ->
            val at = java.time.ZonedDateTime.now()
            ThemeChoices.now(s, ThemeChoices.dark(s, at), at.toLocalDate()).id.id
        })
    }

    // ---- wrong turn, U-turn, a stop -------------------------------------------------------------------------------------------------------

    @Test fun aWrongTurnAUTurnAndAPump() {
        lite(); gpsOn()
        val d = start()
        route(d)
        go(d, 5, 14.0)
        val first = (maps.nav.state.value as NavState.Guiding).route
        go(d, 14, 0.0, north = 14.0)
        assertTrue("a new route after the wrong turn", d.waitReal(3_000) { go(d, 1, 0.0, north = 14.0); (maps.nav.state.value as? NavState.Guiding)?.route !== first })
        maps.nav.stops.add("petrol pump") { }
        assertTrue("${maps.nav.stops.list.value}", d.waitReal(4_000) { go(d, 1, 0.0, north = -10.0); maps.nav.stops.list.value.isNotEmpty() })
        assertTrue("through the pump", d.waitReal(4_000) { go(d, 1, 0.0, north = -10.0); (maps.nav.state.value as NavState.Guiding).route.stops.size == 1 })
        // heading away from it all: the driver turned back
        val before = (maps.nav.state.value as NavState.Guiding).route
        go(d, 12, 0.0, north = 14.0)
        assertTrue("asked again after the U-turn", d.waitReal(3_000) { go(d, 1, 0.0, north = 14.0); (maps.nav.state.value as NavState.Guiding).route !== before })
        assertEquals("the pump stays", listOf(pump.name), maps.nav.stops.list.value.map { it.name })
    }

    // ---- the look ---------------------------------------------------------------------------------------------------------------------------

    private fun postcardOpen(): HomeDriver {
        cleanRecords()
        val at = System.currentTimeMillis() - 7_200_000L
        FileTripStore(File(app.filesDir, "trips.tsv")).add(
            TripRecord(at, at, at + 1_800_000L, 18.0, 36.0, 61.0, null, null, List(360) { TripPoint(36.0, null) }, emptyList(), look = "Vitrail"),
        )
        val d = drive("Trips")
        assertTrue("${d.texts()}", d.waitFor { d.has("Postcard") })
        d.tap("Postcard")
        assertTrue("${d.texts()}", d.waitFor { d.has("Set off") })
        return d
    }

    @Test fun aThemeByVoiceWithAPostcardOpenKeepsTheCard() {
        lite(); settings { it.copy(theme = ThemeId("Highway"), themePlan = ThemePlan(daily = true)) }
        val d = postcardOpen()
        d.tellMeg("switch to starlite theme")
        assertEquals("Starlite", stored.theme.id)
        assertTrue("the card is still there: ${d.texts()}", d.waitFor { d.has("Set off") && d.has("Arrived") })
    }

    // ---- a tunnel, and a day with no network -------------------------------------------------------------------------------------------------

    @Test fun aTunnelInLiteTheDriveGoesOnAfterIt() {
        lite(); gpsOn()
        val d = start()
        route(d)
        go(d, 40, 14.0)
        d.settle(90_000); lon += 90 * 5.0 / 108_500                       // ninety seconds with no sky
        go(d, 20, 14.0)
        assertTrue("${maps.nav.state.value}", maps.nav.state.value.let { it is NavState.Guiding || it is NavState.Arrived })
    }

    @Test fun noNetworkAllDayThenBackTheRouteComesByItself() {
        lite(); gpsOn()
        roads.online = false
        val d = start()
        maps.nav.go(toit); d.waitReal(3_000) { maps.nav.state.value is NavState.Failed }
        assertTrue("${maps.nav.state.value}", maps.nav.state.value is NavState.Failed)
        repeat(8) { go(d, 60, 0.5); d.waitReal(60) { false } }
        roads.online = true
        var after = 0
        while (maps.nav.state.value !is NavState.Guiding && after < 400) { go(d, 10, 0.5); d.waitReal(40) { maps.nav.state.value is NavState.Guiding }; after += 10 }
        assertTrue("no route after $after s of signal: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
    }
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class EverydayNightPhoneTest : EverydayNightTest()
