package dev.kuntal.cockpit.daily

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import dev.kuntal.cockpit.CarWatch
import dev.kuntal.cockpit.LocationShareActivity
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.data.TypingLock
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Whole days as the owner would live them, through the real MainActivity (docs/teams/findings/night/everyday.md). The router and the
 * place search are [FakeRoads]; nothing leaves the test. On the head unit here, on the S24's window in [EverydayFiveDaysPhoneTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class EverydayFiveDaysTest : DriveWeekRig() {
    private val office = Destination("Office", "Indiranagar", LatLon(12.9756, 77.6406))
    private val pump = Destination("HP Petrol", "MG Road, Bengaluru", LatLon(12.9756, 77.6186))
    private val roads = FakeRoads(listOf(pump))
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val book get() = ReminderBook.get(app)
    private var lon = 77.6066
    private val ui get() = Meg.current()?.ui?.value
    private val route get() = maps.nav.state.value

    @Before fun clean() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
        cleanRecords(); StartVolumeOnce.done = true
        val music = "com.google.android.apps.youtube.music"
        shadowOf(app.packageManager).installPackage(
            PackageInfo().apply { packageName = music; applicationInfo = ApplicationInfo().apply { packageName = music } },
        )
        val main = ComponentName(music, "$music.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        book.remove(book.all().map { it.id })
    }
    @After fun over() {
        audio.mode = AudioManager.MODE_NORMAL; StartVolumeOnce.done = false
        maps.nav.stop(); book.remove(book.all().map { it.id }); shadowOf(app).checkActivities(false)
    }

    private fun go(d: HomeDriver, s: Int, kmh: Float) = repeat(s) {
        lon += kmh / 3.6 / 108_500 + 1e-8
        fix(kmh, 12.9756, lon); d.settle(1_000)
    }

    /** What she answers to [words], waited for on the real clock. */
    private fun says(d: HomeDriver, words: String): String {
        Meg.get(app).inject(words)
        d.waitReal(6_000) { ui !is MegUi.Working && ui != MegUi.Idle }
        return when (val u = ui) { is MegUi.Speaking -> u.says; is MegUi.Asking -> u.says; else -> "" }
    }
    private fun done(d: HomeDriver) { Meg.get(app).cancel(); d.settle(400) }
    private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    private fun faked() = OpenNav::class.java.getDeclaredField("client").apply { isAccessible = true }.set(maps.nav, OpenRoute(pause = {}, get = roads::get))
    private fun guided(d: HomeDriver, to: Destination) {
        maps.nav.go(to)
        assertTrue("$route", d.waitReal(5_000) { route is NavState.Guiding })
        d.settle(300)
    }

    // ---- 1: the first start ever ---------------------------------------------------------------------------------------------------------

    @Test fun theFirstStartWithNothingAllowed() {
        settings { dev.kuntal.cockpit.data.Settings() }
        val d = drive("Home")
        d.settle(MainActivity.MEG_START_DELAY_MS + 1_000)
        assertEquals("no system question over the first screen", emptyList<Intent>(), started().filter { "PERMISSIONS" in it.action.orEmpty() })
        val line = d.texts().first { "to set up" in it }
        d.tap(line); d.settle(500)
        assertTrue("${d.texts()}", d.has("Ready to drive"))
        d.tap("Media", inDock = true); d.settle(500)
        assertTrue("something to start with on an empty Media: ${d.texts()}", d.has("Something to start with"))
        d.tap("Drive", inDock = true); d.tap("Home", inDock = true); d.settle(500)
        val asks = says(d, "accident ho gaya")
        assertTrue("in the driver's language: $asks", "112" in asks && "kijiye" in asks)
        started()
        val then = says(d, "haan")
        assertTrue("the dialer, ringing nobody: $then", started().any { it.action == Intent.ACTION_DIAL && it.dataString == "tel:112" })
        assertTrue("and she says what is left to do: $then", "Call dabaiye" in then)
        done(d)
        assertEquals("Pata nahi: abhi GPS fix nahi hai.", says(d, "main kahan hoon")); done(d)
    }

    // ---- 2: a friend's pin on the way to work ---------------------------------------------------------------------------------------------

    private fun friendsPin(): LocationShareActivity = Robolectric.buildActivity(
        LocationShareActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=12.9800,77.6300(Asha's place)")),
    ).setup().get().also { shadowOf(Looper.getMainLooper()).idle() }

    @Test fun aFriendsPinWithNoRouteOnStartsTheRouteThere() {
        gpsOn()
        faked()
        val d = drive("Split"); go(d, 2, 0f)
        val a = friendsPin()
        a.javaClass.getDeclaredMethod("go", dev.kuntal.cockpit.data.SharedPin.Read.Pin::class.java).apply { isAccessible = true }
            .invoke(a, dev.kuntal.cockpit.data.SharedPin.Read.Pin(LatLon(12.98, 77.63), "Asha's place"))
        assertTrue("$route", d.waitReal(4_000) { (route as? NavState.Guiding)?.route?.to?.name == "Asha's place" })
        assertTrue(a.isFinishing)
        assertTrue("${d.texts()}", d.waitFor { d.has("Asha's place") })
    }

    /** On the way to the office: the pin goes on the route as a stop, and only "Go there" would end the drive. */
    @Test fun aFriendsPinOnTheWayToWorkIsAddedAsAStop() {
        gpsOn()
        faked()
        val d = drive("Split"); go(d, 2, 0f)
        val name = "Asha's place"
        val pin = dev.kuntal.cockpit.data.SharedPin.Read.Pin(LatLon(12.98, 77.63), name)
        assertEquals("with no drive on, as before", listOf("Go", "Not now"), pinButtons(friendsPin()))
        guided(d, office); go(d, 2, 20f)
        val a = friendsPin()
        assertEquals(listOf("Add as a stop", "Go there", "Not now"), pinButtons(a))
        assertTrue(dev.kuntal.cockpit.settings.screenText(a.window.decorView).toString(), "Go there ends the drive to Office" in dev.kuntal.cockpit.settings.screenText(a.window.decorView))
        a.javaClass.getDeclaredMethod("addStop", pin.javaClass).apply { isAccessible = true }.invoke(a, pin)
        assertTrue("$route", d.waitReal(4_000) { (route as? NavState.Guiding)?.route?.stops?.any { it.place.name == name } == true })
        assertEquals("the drive still ends at the office", office, (route as NavState.Guiding).route.to)
        assertTrue(a.isFinishing)
        assertTrue("and the map is shown", started().any { it.component?.className == MainActivity::class.java.name && it.getStringExtra("screen") == "Split" })
    }

    private fun pinButtons(a: LocationShareActivity): List<String> {
        val v = a.window.decorView
        repeat(5) {                                      // nothing draws by itself here: a few frames, as a screen has
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(64, 40, android.graphics.Bitmap.Config.ARGB_8888)))
        }
        return dev.kuntal.cockpit.settings.screenText(a.window.decorView).filter { it in listOf("Go", "Go there", "Add as a stop", "Not now") }
    }

    // ---- 3: Lite in a rented car, half of it with no internet --------------------------------------------------------------------------------

    @Test fun liteWithNoInternetForHalfTheDay() {
        lite(); gpsOn(); faked()
        val d = drive("Split"); go(d, 2, 0f)
        roads.online = false
        maps.nav.go(office); d.waitReal(3_000) { route is NavState.Failed }
        assertTrue("$route", route is NavState.Failed)
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { "internet" in it.lowercase() || "signal" in it.lowercase() } })
        assertTrue(says(d, "main kahan hoon").let { "12.9756" in it }); done(d)
        assertTrue(says(d, "gaadi kharab ho gayi").let { "mechanic" in it.lowercase() }); done(d)
        go(d, 5, 40f)
        d.tap("Media", inDock = true); d.settle(500); go(d, 2, 40f)
        d.tap("Search"); go(d, 2, 40f)
        assertTrue("typing is locked, and it says so: ${d.texts()}", d.texts().any { it == TypingLock.SAY })
        go(d, 4, 0f)
        assertFalse("and open again at a stop: ${d.texts()}", d.texts().any { it == TypingLock.SAY })
        roads.online = true
        shadowOf(Looper.getMainLooper()).idle()
        maps.nav.retry()
        assertTrue("$route", d.waitReal(4_000) { route is NavState.Guiding })
    }

    // ---- 4: everything wants the speaker ------------------------------------------------------------------------------------------------------

    @Test fun aReminderACallATurnAndMegInTwentySeconds() {
        lite(); gpsOn(); faked()
        val d = drive("Split"); d.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS); go(d, 2, 0f)
        guided(d, office); go(d, 5, 40f)
        val heard = mutableListOf<String>()
        fun hear() { (ui as? MegUi.Speaking)?.says?.let { if (heard.lastOrNull() != it) heard += it } ?: heard.add("") }
        Meg.get(app).inject("what time is it"); d.waitReal(3_000) { ui is MegUi.Speaking }; hear()
        book.add(System.currentTimeMillis() - 1_000, "call Rahul", Lang.En)
        repeat(4) { go(d, 1, 40f); hear() }
        audio.mode = AudioManager.MODE_IN_CALL
        repeat(12) { go(d, 1, 40f); hear() }
        assertFalse("nothing of hers in the call: $heard", ui is MegUi.Speaking)
        audio.mode = AudioManager.MODE_NORMAL
        repeat(40) { go(d, 1, 40f); hear() }
        assertEquals("the reminder, once: $heard", 1, heard.count { "call Rahul" in it })
        assertTrue("$route", route is NavState.Guiding)
    }

    // ---- 5: a week of starts, the look after sunset, the process killed twice --------------------------------------------------------------------

    @Test fun aWeekOfLooksAndTwoRestarts() {
        lite(); gpsOn(); faked()
        settings { it.copy(nightLook = NightLook.Always, themePlan = ThemePlan(night = ThemeId("NeonRain"), daily = true)) }
        val d = drive("Home"); go(d, 2, 0f)
        assertEquals("This is the Neon Rain theme.", says(d, "which theme is this")); done(d)
        assertTrue(says(d, "switch to starlite theme").startsWith("Starlite")); done(d)
        assertEquals("what she said is what is on", "This is the Starlite theme.", says(d, "which theme is this")); done(d)
        assertTrue("the day's looks go on", stored.themePlan.daily)
        book.add(System.currentTimeMillis() + 3 * 3_600_000L, "pay the insurance", Lang.En)
        guided(d, office)
        maps.nav.stops.add("petrol pump") { }
        assertTrue(d.waitReal(4_000) { (route as? NavState.Guiding)?.route?.stops?.size == 1 })
        repeat(2) {
            ReminderBook::class.java.getDeclaredField("one").apply { isAccessible = true }.set(null, null)
            val again = OpenNav(OpenRoute(pause = {}, get = roads::get), app.getSharedPreferences("opennav", android.content.Context.MODE_PRIVATE),
                kotlinx.coroutines.flow.MutableStateFlow(null), routeFile = java.io.File(app.filesDir, "nav-route.json"))
            assertEquals("the route after a kill", office.name, (again.state.value as? NavState.Guiding)?.route?.to?.name)
            assertEquals("and its stop", listOf(pump.name), again.stops.list.value.map { it.name })
            again.close()
            assertEquals("and the reminder", listOf<String?>("pay the insurance"), book.all().map { it.text })
        }
    }
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class EverydayFiveDaysPhoneTest : EverydayFiveDaysTest()
