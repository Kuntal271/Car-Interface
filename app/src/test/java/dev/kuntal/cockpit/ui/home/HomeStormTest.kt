package dev.kuntal.cockpit.ui.home

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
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
import org.junit.Assert.assertEquals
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
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * QA breaker (team home, round 1): storms on Home, the dock, the status bar, the quick panel, Settings > Home and the overlay host that
 * did NOT break anything when they were written. Kept as regression guards: each fails on any exception, hang or wedge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeStormTest {
    private val store get() = SettingsStore.get(ApplicationProvider.getApplicationContext())

    @Before fun setUp() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave the main dispatcher asleep
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false) }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    private fun MonkeyHarness.assertClean() {
        probe("end")
        finish()
        assertTrue("failures: ${failures.map { "${it.phase}#${it.step} ${it.action}: ${it.signature}" }}", failures.isEmpty())
    }

    private fun MonkeyHarness.statusBarTap() = tapDesign(rnd.nextFloat() * 950f, rnd.nextFloat() * 50f + 3f, rnd.nextLong(0, 80))
    private fun MonkeyHarness.dockTap() = tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * rnd.nextInt(MonkeyHarness.DOCK_SLOTS), rnd.nextLong(0, 80))
    private fun MonkeyHarness.quickTile() {
        val i = rnd.nextInt(8)
        tapDesign(542f + 147.5f * (i % 4) + 67f, 92f + 144f * (i / 4) + 66f, rnd.nextLong(0, 80))
    }
    private fun MonkeyHarness.slider() {
        val y = if (rnd.nextBoolean()) 159f else 265f
        drag(px(48f + rnd.nextFloat() * 470f, y), px(rnd.nextFloat() * 700f - 100f, y + rnd.nextFloat() * 200f - 100f), rnd.nextInt(1, 8), rnd.nextLong(1, 16))
    }

    @Test fun quickPanelStatusBarAndDockStorm() {
        val m = MonkeyHarness(11)
        m.start("Home")
        m.phase("quick storm")
        repeat(400) {
            val r = m.rnd.nextInt(100)
            when {
                r < 25 -> m.act("status bar") { m.statusBarTap() }
                r < 45 -> m.act("dock") { m.dockTap() }
                r < 60 -> m.act("quick tile") { m.quickTile() }
                r < 68 -> m.act("slider") { m.slider() }
                r < 80 -> m.act("BACK") { m.key(KeyEvent.KEYCODE_BACK) }
                r < 88 -> m.act("tap") { m.tapDesign(m.rnd.nextFloat() * 1280f, m.rnd.nextFloat() * 800f, m.rnd.nextLong(0, 80)) }
                r < 92 -> m.act("dock storm") { repeat(m.rnd.nextInt(5, 20)) { m.dockTap(); m.idle(m.rnd.nextLong(0, 16)) } }
                r < 95 -> m.act("recreate") { m.recreate() }
                r < 97 -> m.act("process death") { m.processDeath() }
                else -> m.act("stop/start") { m.stopStart() }
            }
            m.act("idle") { m.idle(m.rnd.nextLong(0, 120)) }
        }
        m.assertClean()
    }

    @Test fun backSpamWithQuickPanelAndMegOpen() {
        val m = MonkeyHarness(3)
        m.start("Home")
        m.phase("back spam")
        repeat(20) {
            m.act("open quick") { m.tapDesign(600f, 28f); m.idle(60) }
            m.act("Meg") { dev.kuntal.cockpit.voice.android.Meg.get(m.activity).begin() }
            m.act("dock") { m.dockTap() }
            m.act("BACK x10") { repeat(10) { m.key(KeyEvent.KEYCODE_BACK); m.idle(m.rnd.nextLong(0, 30)) } }
        }
        m.assertClean()
    }

    @Test fun homeTapScrollStormWithDuplicateAndUninstalledShortcuts() {
        store.update {
            it.copy(home = HomeLayout.parse("SideBySide,SideBySide,DriveScore", "app:com.gone.app,app:com.gone.app,Phone,SideBySide,app:x.y", "Battery,Battery"))
        }
        val m = MonkeyHarness(5)
        m.start("Home")
        m.phase("home storm")
        repeat(300) {
            val r = m.rnd.nextInt(100)
            when {
                r < 50 -> m.act("tap home") { m.tapDesign(m.rnd.nextFloat() * 1168f, 56f + m.rnd.nextFloat() * 744f, m.rnd.nextLong(0, 120)) }
                r < 60 -> m.act("long press") { m.tapDesign(m.rnd.nextFloat() * 1168f, 56f + m.rnd.nextFloat() * 744f, 800) }
                r < 75 -> m.act("drag") {
                    m.drag(m.px(m.rnd.nextFloat() * 1168f, m.rnd.nextFloat() * 800f), m.px(m.rnd.nextFloat() * 1168f, m.rnd.nextFloat() * 800f), m.rnd.nextInt(1, 10), m.rnd.nextLong(1, 16))
                }
                r < 85 -> m.act("BACK") { m.key(KeyEvent.KEYCODE_BACK) }
                r < 90 -> m.act("multi") { m.multiTouch(m.rnd.nextInt(2, 5), m.rnd.nextBoolean()) }
                else -> m.act("dock home") { m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0) }
            }
            m.act("idle") { m.idle(m.rnd.nextLong(0, 120)) }
        }
        m.assertClean()
    }

    @Test fun anUninstalledAppShortcutOpensSettingsHomeWhenTapped() {
        store.update { it.copy(home = HomeLayout.parse(null, "app:com.gone.app,Parking,Diagnose,Sound,DashCam", null)) }
        val m = MonkeyHarness(0)
        m.start("Home")
        m.tapDesign(24f + 63f, 666f + 55f); m.idle(200)
        val t = texts(m.activity)
        m.finish()
        // round 1 (PM #15): the shortcut says "Not installed" (HomeScreenTest), and a tap opens Settings > Home to choose another
        assertTrue(t.toString(), "Big tiles" in t)
    }

    @Test fun settingsHomePageChooserStorm() {
        store.update { it.copy(home = HomeLayout.parse("Maps,Maps,Maps", "app:com.gone.app,app:com.gone.app,Trips,Trips,app:a.b", "Oil,Oil")) }
        val m = MonkeyHarness(9)
        m.start("Settings", mapOf("page" to "Home"))
        m.phase("chooser storm")
        repeat(300) {
            val r = m.rnd.nextInt(100)
            when {
                r < 30 -> m.act("slot pill") {
                    when (m.rnd.nextInt(3)) {
                        0 -> m.tapDesign(412f + 232 * m.rnd.nextInt(3) + 110, 230f)
                        1 -> m.tapDesign(412f + 142 * m.rnd.nextInt(5) + 66, 354f)
                        else -> m.tapDesign(412f + 232 * m.rnd.nextInt(2) + 110, 478f)
                    }
                }
                r < 65 -> m.act("chooser option") { m.tapDesign(412f + 24 + m.rnd.nextFloat() * 708f, 164f + m.rnd.nextFloat() * 592f, m.rnd.nextLong(0, 80)) }
                r < 75 -> m.act("chooser scroll") { m.drag(m.px(760f, 600f), m.px(760f, 150f + m.rnd.nextFloat() * 600f), m.rnd.nextInt(2, 10), m.rnd.nextLong(1, 16)) }
                r < 80 -> m.act("close") { m.tapDesign(388f + 712, 80f + 40) }
                r < 83 -> m.act("original layout") { m.tapDesign(412f + 130, 618f) }
                r < 88 -> m.act("BACK") { m.key(KeyEvent.KEYCODE_BACK) }
                r < 92 -> m.act("recreate") { m.recreate() }
                else -> m.act("tap") { m.tapDesign(m.rnd.nextFloat() * 1280f, m.rnd.nextFloat() * 800f) }
            }
            m.act("idle") { m.idle(m.rnd.nextLong(0, 120)) }
        }
        val h = store.flow.value.home
        assertEquals(listOf(3, 5, 2), listOf(h.tiles.size, h.links.size, h.vitals.size))
        m.assertClean()
    }

    // ------------------------------------------------------------------ Home and the overlay host on their own

    private fun idle(ms: Long = 400) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun texts(a: android.app.Activity): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }; n.children.forEach(::walk) }
        walk((composeView(a.window.decorView) as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    @Test fun homeRendersAbsurdTextAndNumbers() {
        val odd = listOf("", " ", "x".repeat(500), "नमस्ते दुनिया गाड़ी", "🚗🚗🚗👨‍👩‍👧‍👦", "‮evil‬", "مرحبا بالعالم", "\u0000\u0007", "\uD83D", "%s%n")
        val numbers = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1e9, 1e300, -0.0, Double.MIN_VALUE)
        for ((i, s) in odd.withIndex()) {
            val n = numbers[i % numbers.size]
            val content = HomeContent(
                media = NowPlaying(s, s, s, s, Int.MAX_VALUE, Int.MIN_VALUE, playing = i % 2 == 0),
                maps = Shortcut(s, s, s, s, accent = true), radio = Shortcut(s, null, s, s), climate = Shortcut(s, s, s, s),
                extra = HomeTile.entries.associateWith { Shortcut(s, s, s, s) },
            )
            val sample = VehicleSample(0, n, n, n, n, n, n, n, n, n, n, n, n)
            val st: State<VehicleUiState> = mutableStateOf(VehicleUiState(sample = sample, gear = Int.MIN_VALUE))
            val layout = HomeLayout(tiles = HomeTile.entries.take(3).let { if (i % 2 == 0) it else HomeTile.entries.takeLast(3) })
            dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
            val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            c.get().setContent {
                DesignCanvas { CompositionLocalProvider(LocalSettings provides Settings(home = layout)) { HomeScreen(st, content, onAction = {}) } }
            }
            idle()
            c.get().window.decorView.let { v -> v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888))) }
            c.pause().stop().destroy(); idle(16)       // a compose activity destroyed without a frame after it wedges the next test's app in this runtime
        }
    }

    @Test fun overlaysArrivingAndDismissedRapidlyNeverCrashOrStick() {
        var ctl: OverlayCtl? = null
        val st = mutableStateOf(VehicleUiState())
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            DesignCanvas {
                val canbox: State<CanboxState?> = androidx.compose.runtime.remember { mutableStateOf(null) }
                val vol = androidx.compose.runtime.remember { SystemVolume(null, frozen = false) }
                val o = rememberOverlay(st, canbox, demo = false, volume = vol, screen = Dest.Home, quickOpen = false, forced = null, settings = Settings())
                ctl = o
                dev.kuntal.cockpit.ui.shell.OverlayLayer(o, onAnswer = o.dismiss, onDecline = o.dismiss)
            }
        }
        idle()
        val all = listOf(
            Overlay.Volume(3, 15), Overlay.ClimateChange(Double.NaN), Overlay.LowBattery(Double.NEGATIVE_INFINITY), Overlay.LowFuel(-5, Int.MIN_VALUE),
            Overlay.IncomingCall("x".repeat(500), "नम"), Overlay.ShiftUp(Int.MAX_VALUE), Overlay.Reverse, Overlay.Notice("🚗".repeat(200)),
            Overlay.Volume(99, 0), Overlay.CoolantHigh(Int.MIN_VALUE),
        )
        val r = kotlin.random.Random(1)
        repeat(300) {
            when (r.nextInt(4)) {
                0, 1 -> OverlayBus.post(all[r.nextInt(all.size)])
                2 -> ctl!!.current.value?.let(ctl!!.dismiss)        // a tap on the card on top (dismiss acts on the card tapped)
                else -> idle(r.nextLong(0, 40))
            }
            if (it % 10 == 0) { idle(16); c.get().window.decorView.let { v -> v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888))) } }
        }
        idle(400)
        // 1.6 s apart: a fuel or battery banner takes a tap only once it has been on screen 1.5 s (PM r2 N6)
        repeat(20) { ctl!!.current.value?.let(ctl!!.dismiss); idle(1_600) }
        idle(31_000)            // past every time-to-live
        assertEquals("nothing left on screen (coolant reminder aside)", null, ctl!!.current.value)
        c.pause().stop().destroy(); idle(16)
    }
}
