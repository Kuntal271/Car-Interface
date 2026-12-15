package dev.kuntal.cockpit.ui.shell

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.OverlayQueue
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * QA breaker #1, round 2 (team home): the lane overlays, the quick panel, Meg and the notice pill fought each other in the whole app.
 * Every test here failed when it was written; each names what the driver sees. Overlays are posted through [OverlayBus], the way any
 * part of the app posts them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ShellBreakR2Test {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val harnesses = mutableListOf<MonkeyHarness>()

    @Before fun setUp() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave the main dispatcher asleep
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ctx).update { Settings(spokenAlerts = false) }
        Meg.get(ctx).cancel()
        OverlayBus.drain()
    }

    @After fun tearDown() {
        org.robolectric.Shadows.shadowOf(ctx).checkActivities(false)
        harnesses.forEach { runCatching { it.finish() } }
        Meg.get(ctx).cancel()
        OverlayBus.drain()
    }

    private fun monkey(screen: String): MonkeyHarness = MonkeyHarness(0).also { harnesses += it; it.start(screen) }

    // ------------------------------------------------------------------ BACK: the topmost layer goes first

    @Test fun backClosesTheQuickPanelBeforeTheChooserUnderIt() {
        val m = monkey("Home")
        openChooser(m)
        val chooser = m.detail()
        openQuick(m)
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)
        // HomeSettings.kt:66 registers its BackHandler after CockpitApp's, so it wins even with the quick panel drawn over the chooser:
        // BACK closes the chooser the driver cannot see and leaves the panel up.
        assertFalse("BACK left the quick panel open (it closed the chooser under it instead)", "Brightness" in texts(m))
        assertEquals("the chooser under the panel is still open", chooser, m.detail())
    }

    @Test fun backClosesMegBeforeTheChooserUnderIt() {
        val m = monkey("Home")
        openChooser(m)
        val chooser = m.detail()
        Meg.get(m.activity).begin(); m.idle(SETTLE)
        check(Meg.get(m.activity).ui.value.visible) { "Meg did not open" }
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)
        assertFalse("BACK left Meg listening (it closed the chooser under her instead)", Meg.get(m.activity).ui.value.visible)
        assertEquals("the chooser under Meg is still open", chooser, m.detail())
    }

    // ------------------------------------------------------------------ quick panel

    @Test fun editHomeInTheQuickPanelOpensSettingsHomeEvenFromSettings() {
        val m = monkey("Settings")                                   // Settings > Display
        check("Original layout" !in texts(m)) { "Settings opened on its Home page already" }
        openQuick(m)
        m.tapDesign(EDIT_HOME_X, EDIT_HOME_Y); m.idle(SETTLE)
        // CockpitApp sets settingsPage = Home, but SettingsScreen keeps `rememberSaveable { mutableStateOf(startPage) }` (SettingsScreen.kt:84)
        // and ignores a new startPage while it is on screen: the tile only closes the panel.
        val t = texts(m)
        assertFalse("the quick panel closed", "Brightness" in t)
        assertTrue("Edit Home shows Settings > Home, saw $t", t.containsAll(listOf("Big tiles", "Shortcuts", "Readings", "Original layout")))
    }

    @Test fun aTapBesideTheQuickPanelOnParkingNeverPressesExit() {
        val m = monkey("Parking")
        check(PARKING_LABELS.any { it in texts(m) }) { "not on Parking: ${texts(m)}" }
        openQuick(m)
        // The backdrop stops at the dock (x 1168) "so a dock tap goes to its screen", but Parking has no dock: Parking's own Exit
        // button (x 898..1256, y 712..776) is under the uncovered strip, so the tap meant to close the panel leaves Parking.
        m.tapDesign(EXIT_STRIP_X, EXIT_STRIP_Y); m.idle(SETTLE)
        if ("Brightness" in texts(m)) { m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE) }
        val t = texts(m)
        assertTrue("a tap with the quick panel open pressed Parking's Exit underneath: now on $t", PARKING_LABELS.any { it in t })
    }

    // ------------------------------------------------------------------ the notice pill over the lanes

    @Test fun theNoticePillNeverCoversTheCoolantOkButton() {
        val m = monkey("Settings")
        openQuick(m)
        org.robolectric.Shadows.shadowOf(ctx).checkActivities(true)   // no app answers an intent, as on a unit without a dash cam app
        m.tapDesign(DASHCAM_TILE_X, DASHCAM_TILE_Y); m.idle(SETTLE)   // a notice, posted through the overlay bus (2.5 s of real time)
        check(NOTICE in texts(m)) { "no notice from the Dash cam tile: ${texts(m)}" }
        OverlayBus.post(Overlay.LowFuel(8, null))                    // a bottom banner: the pill rises to y 620...
        OverlayBus.post(Overlay.CoolantHigh(112))                    // ...which is where the coolant card's OK button is (500..780, 620..700)
        m.idle(MonkeyHarness.FRAME_MS * 4)
        val t = texts(m)
        check(NOTICE in t && "OK" in t && "Coolant high" in t) { "set-up failed: $t" }
        val withPill = m.region(OK_X0, OK_Y0, OK_X1, OK_Y1)
        m.idle(PILL_GONE_REAL_MS)                                    // the notice's 2.5 s on the queue's (virtual) clock...
        pumpRealTime(m, PILL_GONE_REAL_MS)                           // ...and the host's expiry wait, a real-time delay in the test runtime
        check(NOTICE !in texts(m)) { "the notice never went" }
        check("OK" in texts(m)) { "the coolant card went: ${texts(m)}" }
        assertEquals("the notice pill was drawn over the coolant card's OK button", m.region(OK_X0, OK_Y0, OK_X1, OK_Y1), withPill)
    }

    // ------------------------------------------------------------------ Meg over a safety banner

    @Test fun megNeverCoversTheSafetyBanner() {
        val m = monkey("Settings")
        OverlayBus.post(Overlay.DoorMoving("Driver door", 40)); m.idle(SETTLE)
        check("Driver door open" in texts(m)) { "no door banner: ${texts(m)}" }
        val banner = m.region(BANNER_X0, BANNER_Y0, BANNER_X1, BANNER_Y1)  // text part only: the icon blinks
        Meg.get(m.activity).begin(); m.idle(SETTLE)
        check(Meg.get(m.activity).ui.value.visible) { "Meg did not open" }
        // MegLayer is drawn after OverlayLayer (CockpitApp.kt:464) and its scrim spans x 0..1168, y 0..800 at 60 %: the door banner
        // that "is never hidden behind another overlay" is dimmed for as long as Meg listens.
        assertEquals("Meg's scrim dims the open-door banner", banner, m.region(BANNER_X0, BANNER_Y0, BANNER_X1, BANNER_Y1))
    }

    // ------------------------------------------------------------------ dismiss of a card that already left

    @Test fun aButtonOnACallThatAlreadyLeftNeverDeclinesTheNextCall() {
        val q = OverlayQueue()
        val first = Overlay.IncomingCall("Aarav", "A")
        val second = Overlay.IncomingCall("Mom", "M")
        q.show(first, 0)
        q.show(second, 100)                                          // the first call ended; the next one rings in the same lane
        // A Decline tap queued on the first card arrives now (the lambda captured `first`). OverlayCtl.dismiss promises to act "on the
        // overlay whose button was tapped (never on whatever else happens to be on top by then)", but OverlayQueue.dismiss matches the
        // kind only (Overlays.kt:85), so the new caller is declined.
        q.dismiss(first, 120)
        assertEquals("the second call is still ringing", second, q.visible(120))
    }

    // ------------------------------------------------------------------ helpers

    private fun MonkeyHarness.detail() = region(400, 150, 1140, 640)

    private fun openChooser(m: MonkeyHarness) {
        m.tapDesign(644f, 640f); m.idle(SETTLE)                      // Home > "Edit Home"
        val page = m.detail()
        check("Original layout" in texts(m)) { "Edit Home did not open Settings > Home: ${texts(m)}" }
        m.tapDesign(522f, 230f); m.idle(SETTLE)                      // big tile 1: the chooser
        check(page != m.detail()) { "the chooser did not open" }
    }

    private fun openQuick(m: MonkeyHarness) {
        repeat(3) {
            m.tapDesign(600f, 28f); m.idle(SETTLE)
            if ("Brightness" in texts(m)) return
        }
        error("the quick panel never opened")
    }

    private fun pumpRealTime(m: MonkeyHarness, ms: Long) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { Thread.sleep(40); m.idle(MonkeyHarness.FRAME_MS) }
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun texts(m: MonkeyHarness): List<String> {
        val root = composeView(m.activity.window.decorView) as RootForTest
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    private companion object {
        const val SETTLE = 400L
        const val EDIT_HOME_X = 310f + 104f
        const val EDIT_HOME_Y = 304f + 32f
        const val DASHCAM_TILE_X = 542f + 147.5f * 2 + 67f
        const val DASHCAM_TILE_Y = 92f + 144f + 66f
        const val EXIT_STRIP_X = 1210f
        const val EXIT_STRIP_Y = 744f
        val PARKING_LABELS = listOf("Rear sensors", "Front sensors", "All sensors", "Waiting for Canbox")   // the last: no sensor data yet
        const val NOTICE = "No dash cam app found on this unit"
        const val OK_X0 = 540; const val OK_Y0 = 630; const val OK_X1 = 740; const val OK_Y1 = 690
        const val PILL_GONE_REAL_MS = 4_000L
        const val BANNER_X0 = 110; const val BANNER_Y0 = 70; const val BANNER_X1 = 1130; const val BANNER_Y1 = 134
    }
}
