package dev.kuntal.cockpit.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.screens.HomeScreen
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.ui.shell.OverlayCtl
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.shell.rememberOverlay
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * QA breaker (team home, round 1): Home, its settings lists, the overlays and the quick panel fed absurd values and abused. Every test
 * here failed when it was written; each one names what the driver would see. Home and the overlay host are hosted on their own in a
 * bare activity (1280 x 800 mdpi, so a design pixel is a window pixel), which lets a test hand them any state; the quick panel tests
 * drive the whole app through [MonkeyHarness].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeBreakTest {
    private val hosts = mutableListOf<ActivityController<ComponentActivity>>()

    @Before fun setUp() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave the main dispatcher asleep
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings(spokenAlerts = false) }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    private val harnesses = mutableListOf<MonkeyHarness>()
    private fun monkey() = MonkeyHarness(0).also { harnesses += it }

    @After fun tearDown() {
        harnesses.forEach { runCatching { it.finish() } }
        hosts.forEach { runCatching { it.pause().stop().destroy() } }
        idle(FRAME)
    }

    // ------------------------------------------------------------------ harness

    private fun idle(ms: Long = SETTLE) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun host(settings: Settings = Settings(), content: @Composable () -> Unit): ComponentActivity {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        hosts += c
        c.get().setContent { DesignCanvas { CompositionLocalProvider(LocalSettings provides settings) { content() } } }
        idle(); draw(c.get())
        return c.get()
    }

    private fun home(
        settings: Settings = Settings(), sample: VehicleSample? = null, content: HomeContent = HomeContent.EMPTY,
    ): ComponentActivity {
        val st: State<VehicleUiState> = mutableStateOf(VehicleUiState(sample = sample))
        return host(settings) { HomeScreen(st, content, onAction = {}) }
    }

    private fun draw(a: ComponentActivity): Bitmap {
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun region(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Long {
        var h = 1L
        for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) h = h * 31 + b.getPixel(x, y)
        return h
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    /** Every text on screen, in tree order (what BasicText reports to accessibility). */
    private fun texts(a: android.app.Activity): List<String> {
        val root = composeView(a.window.decorView) as RootForTest
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    /** The text just before [label] (a value and its unit sit side by side in one BaselineRow / ValueUnit). */
    private fun valueBefore(t: List<String>, label: String): String = t[t.indexOf(label).also { check(it > 0) { "no $label in $t" } } - 1]

    private fun sample(rpm: Double? = 850.0, fuel: Double? = 60.0, map: Double? = 100.0, baro: Double? = 100.0) =
        VehicleSample(tsMs = 0, rpm = rpm, speedKmh = 0.0, coolantC = 90.0, mapKpa = map, baroKpa = baro, fuelPct = fuel, loadPct = 20.0, batteryV = 14.1)

    // ------------------------------------------------------------------ Settings > Home lists Home cannot hold

    @Test fun homeWithAFourthBigTileInSettingsDoesNotCrash() {
        val layout = HomeLayout(tiles = HomeLayout.DEFAULT_TILES + HomeTile.Service)
        home(Settings(home = layout))               // HomeScreen indexes TILE_X[3]
    }

    @Test fun homeWithASixthShortcutInSettingsDoesNotCrash() {
        val layout = HomeLayout(links = HomeLayout.DEFAULT_LINKS + HomeLink.Apps.name)
        home(Settings(home = layout))               // LINK_X[5]
    }

    @Test fun homeWithAThirdReadingInSettingsDoesNotCrash() {
        val layout = HomeLayout(vitals = HomeLayout.DEFAULT_VITALS + HomeVital.Battery)
        home(Settings(home = layout))               // VITAL_X[2], in the static and in the live layer
    }

    @Test fun settingsStoreHealsAnOversizedHomeLayoutBeforeHomeSeesIt() {
        val store = SettingsStore.get(ApplicationProvider.getApplicationContext())
        store.update { it.copy(home = HomeLayout(tiles = List(7) { HomeTile.Radio }, links = List(9) { "Trips" }, vitals = List(4) { HomeVital.Oil })) }
        val h = store.flow.value.home
        assertEquals("tiles", 3, h.tiles.size)
        assertEquals("shortcuts", 5, h.links.size)
        assertEquals("readings", 2, h.vitals.size)
    }

    @Test fun emptyHomeListsFallBackToTheDefaultsInsteadOfLeavingHoles() {
        val a = home(Settings(home = HomeLayout(tiles = emptyList(), links = emptyList(), vitals = emptyList())))
        val t = texts(a)
        // HomeLayout promises "a damaged value can never leave a hole on Home"
        assertTrue("the Maps tile is shown: $t", "Maps" in t)
        assertTrue("the Trips shortcut is shown: $t", "Trips" in t)
        assertTrue("the Coolant reading is shown: $t", "Coolant" in t)
    }

    @Test fun anUnknownShortcutIdFallsBackToTheDefaultForItsSlot() {
        val links = listOf("NoSuchScreen", HomeLink.Parking.name, HomeLink.Diagnose.name, HomeLink.Sound.name, HomeLink.DashCam.name)
        val t = texts(home(Settings(home = HomeLayout(links = links))))
        assertTrue("slot 1 shows its default (Trips), not a hole: $t", "Trips" in t)
    }

    // ------------------------------------------------------------------ absurd telemetry

    @Test fun rpmThatIsNotANumberShowsADashNotZero() {
        val t = texts(home(sample = sample(rpm = Double.NaN)))
        assertEquals(Fmt.DASH, valueBefore(t, "rpm"))
    }

    @Test fun rpmThatIsUnknownShowsADashNotZero() {
        // the speed beside it says "–" for the same missing sample; "0 rpm" reads as a stalled engine
        val t = texts(home(sample = sample(rpm = null)))
        assertEquals(Fmt.DASH, valueBefore(t, "rpm"))
    }

    @Test fun aHugeRpmNeverShowsAsANegativeNumber() {
        val t = texts(home(sample = sample(rpm = 1e12)))
        val shown = valueBefore(t, "rpm")
        assertFalse("rpm shown as $shown", shown.startsWith("-"))
    }

    @Test fun boostThatIsUnknownShowsADashNotZero() {
        val t = texts(home(sample = sample(map = null, baro = null)))
        val unit = dev.kuntal.cockpit.data.Units.label(Settings().pressureUnit)
        assertEquals(Fmt.DASH, valueBefore(t, unit))
    }

    @Test fun rangeIsADashWhenTheFuelLevelIsNotANumber() {
        val t = texts(home(sample = sample(fuel = Double.NaN)))
        assertEquals("the fuel % itself is a dash", Fmt.DASH, valueBefore(t, "%"))
        assertTrue("no made-up range: $t", t.none { it.contains("0 km range") })
    }

    @Test fun rangeIsNeverNegative() {
        for (fuel in listOf(-10.0, 1e300)) {
            val t = texts(home(sample = sample(fuel = fuel)))
            val range = t.firstOrNull { it.endsWith("range") }.orEmpty()
            assertFalse("fuel $fuel shows \"$range\"", range.contains("-"))
        }
    }

    @Test fun mediaTimesNeverShowANegativeClock() {
        val m = NowPlaying("Song", "Artist", "Album", "Bluetooth audio", elapsedSec = -5, durationSec = -100, playing = true)
        val t = texts(home(content = HomeContent.EMPTY.copy(media = m)))
        assertTrue("clock texts: ${t.filter { ':' in it }}", t.none { Regex("""\d:-|^-\d+:""").containsMatchIn(it) })
    }

    // ------------------------------------------------------------------ absurd tile content

    @Test fun aLongTileValueStaysInsideItsTile() {
        val plain = draw(home())
        val long = HomeContent.EMPTY.copy(maps = Shortcut("W".repeat(500), "unit".repeat(50), "Maps", "Opens your maps"))
        val wide = draw(home(content = long))
        // the Radio tile next to it (x 255..474) and the Speed card on the right (x 728..1144) must not change
        assertEquals("Radio tile", region(plain, 270, 500, 470, 560), region(wide, 270, 500, 470, 560))
        assertEquals("right column", region(plain, 740, 524, 1140, 560), region(wide, 740, 524, 1140, 560))
    }

    // ------------------------------------------------------------------ overlays arriving many at once

    private fun overlays(): Pair<OverlayCtl, MutableState<VehicleUiState>> {
        var ctl: OverlayCtl? = null
        val st = mutableStateOf(VehicleUiState())
        host {
            val canbox: State<CanboxState?> = androidx.compose.runtime.remember { mutableStateOf(null) }
            val vol = androidx.compose.runtime.remember { SystemVolume(null, frozen = false) }
            ctl = rememberOverlay(st, canbox, demo = false, volume = vol, screen = Dest.Home, quickOpen = false, forced = null, settings = Settings())
        }
        return ctl!! to st
    }

    @Test fun anIncomingCallIsNotLostUnderABurstOfNotices() {
        val (ctl, _) = overlays()
        OverlayBus.post(Overlay.IncomingCall("Aarav", "A"))
        repeat(9) { OverlayBus.post(Overlay.Notice("notice $it")) }
        idle()
        assertEquals(Overlay.IncomingCall("Aarav", "A"), ctl.current.value)
    }

    @Test fun aSafetyBannerIsNotLostUnderABurstOfVolumeToasts() {
        val (ctl, _) = overlays()
        OverlayBus.post(Overlay.DoorMoving("Driver door", 40))
        repeat(9) { OverlayBus.post(Overlay.Volume(it, 15)) }
        idle()
        assertEquals(Overlay.DoorMoving("Driver door", 40), ctl.banner.value)
    }

    @Test fun lowFuelStillWarnsAfterOneSampleThatWasNotANumber() {
        val (ctl, st) = overlays()
        for (f in listOf(40.0, Double.NaN, 5.0)) { st.value = VehicleUiState(sample = sample(fuel = f)); idle(FRAME * 4) }
        assertTrue("low fuel shown, got ${ctl.current.value}", ctl.current.value is Overlay.LowFuel)
    }

    // ------------------------------------------------------------------ the quick panel in the whole app

    /**
     * Over an automatic night look (Sunset, Lights) the tile flips the colours only until that look changes by itself and leaves the
     * owner's setting alone; over Always / Never it changes the stored look, which a process restart keeps.
     */
    @Test fun nightChosenInTheQuickPanelAgreesWithSettings() {
        val m = monkey()
        m.start("Settings")
        val day = m.region(400, 420, 1140, 770)
        val store = dev.kuntal.cockpit.SettingsStore.get(m.activity)
        val look = store.flow.value.nightLook
        openQuick(m)
        m.tapDesign(QUICK_X0 + QUICK_STEP * 0, QUICK_Y1); m.idle(SETTLE)   // Night: first tile of the second row
        m.key(android.view.KeyEvent.KEYCODE_BACK); m.idle(SETTLE)   // close the panel
        m.idle(NOTICE_GONE_MS)                                      // the tile's "Night colours until ..." notice has gone
        val dimmed = m.region(400, 420, 1140, 770)
        check(dimmed != day) { "Night did not change the colours: the tile coordinates are off" }
        val stored = look == dev.kuntal.cockpit.data.NightLook.Always || look == dev.kuntal.cockpit.data.NightLook.Never
        if (!stored) {
            assertEquals("the stored night look is unchanged", look, store.flow.value.nightLook)
            openQuick(m)                                            // the same tile again: back to the automatic colours
            m.tapDesign(QUICK_X0 + QUICK_STEP * 0, QUICK_Y1); m.idle(SETTLE)
            m.key(android.view.KeyEvent.KEYCODE_BACK); m.idle(SETTLE + NOTICE_GONE_MS)
            assertNotEquals("a second tap returns to the automatic colours", dimmed, m.region(400, 420, 1140, 770))
        } else {
            m.processDeath()
            assertEquals("a stored night look survives a restart", dimmed, m.region(400, 420, 1140, 770))
        }
        m.finish()
    }

    @Test fun aDockTapWithTheQuickPanelOpenOpensThatScreen() {
        val m = monkey()
        m.start("Settings")
        m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP); m.idle(SETTLE)   // Drive, panel closed
        val drive = texts(m.activity).toSet()
        m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * 7); m.idle(SETTLE)   // back to Settings
        openQuick(m)
        m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP); m.idle(SETTLE)
        val after = texts(m.activity).toSet()
        // Dock's own callback closes the panel *and* goes (CockpitApp: `Dock(screen) { quick = false; go(it) }`), but the panel's
        // full-screen scrim takes the tap first, so the dock never gets it.
        val driveLabels = setOf("km/h", "Gear", "Top speed", "Trip A")
        check(drive.containsAll(driveLabels)) { "Drive's labels changed: $drive" }
        assertTrue("on Drive after one dock tap, saw $after", after.containsAll(driveLabels))
        m.finish()
    }

    private fun openQuick(m: MonkeyHarness) {
        repeat(3) {
            m.tapDesign(600f, 28f); m.idle(SETTLE)                 // the status bar opens the quick panel
            if ("Brightness" in texts(m.activity)) return
            println("QA: status bar tap #${it + 1} did not open the quick panel")
        }
        error("the quick panel never opened")
    }

    private companion object {
        const val SETTLE = 400L
        const val NOTICE_GONE_MS = 3_000L
        const val FRAME = 16L
        const val QUICK_X0 = 542f + 67f
        const val QUICK_STEP = 147.5f
        const val QUICK_Y1 = 92f + 144f + 66f
    }
}
