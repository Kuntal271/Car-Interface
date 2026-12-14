package dev.kuntal.cockpit.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.MidnightPalette
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.night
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * QA breaker for ui/components: absurd inputs, semantics, touch floors and a seeded tap/drag storm. The project has no compose
 * ui-test artifact, so this hosts the composables in a bare ComponentActivity, reads the semantics tree through ViewRootForTest
 * and injects MotionEvents into the window (all positions in design px, mapped like DesignCanvas letterboxes the canvas).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ComponentBreakerTest {
    private var controller: ActivityController<ComponentActivity>? = null
    private val main get() = shadowOf(Looper.getMainLooper())
    private var downAt = 0L

    @Before fun setUp() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        // Compose caches its main-thread dispatcher (and with it the Choreographer of the first test) in a ThreadLocal; Robolectric
        // resets the Choreographer between tests, so from the second test on no frame would ever reach the Recomposer.
        val f = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher").getDeclaredField("currentThread")
        f.isAccessible = true
        (f.get(null) as ThreadLocal<*>).remove()
    }

    @After fun tearDown() {
        controller?.let { c -> runCatching { c.pause().stop().destroy() } }
        controller = null
    }

    // ------------------------------------------------------------------ harness

    private fun show(palette: Palette = FordPalette, settings: Settings = Settings(), content: @Composable () -> Unit) {
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller = c
        c.get().setContent {
            CompositionLocalProvider(LocalSettings provides settings) { DesignCanvas(palette) { content() } }
        }
        idle(BOOT_MS)
    }

    private fun idle(ms: Long) {
        // Compose's GlobalSnapshotManager is a process singleton bound to the FIRST test's main looper: in later tests a state write
        // from the test body is never announced unless we do it (the composition then silently stops following state).
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        main.idleFor(ms, TimeUnit.MILLISECONDS)
        render()
    }

    /** A few frames, so the last state change is recomposed, laid out and in the semantics tree before an assertion. */
    private fun settle() = repeat(4) { idle(FRAME_MS) }

    private val decor: View get() = controller!!.get().window.decorView

    /** Draws the window, scaled into one small reused bitmap (the test runtime has no surface: without this no draw lambda runs). */
    private val tiny: Bitmap by lazy { Bitmap.createBitmap(FRAME_PX, FRAME_PX * 5 / 8, Bitmap.Config.ARGB_8888) }
    private fun render() {
        val v = decor
        if (v.width <= 0 || v.height <= 0) return
        val k = FRAME_PX.toFloat() / v.width
        v.draw(Canvas(tiny).apply { scale(k, k) })
    }

    private fun composeRoot(v: View = decor): ViewRootForTest? {
        if (v is ViewRootForTest) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeRoot(v.getChildAt(i))?.let { return it }
        return null
    }

    private val root: ViewRootForTest get() = composeRoot()!!
    private val rootView: View get() = root.view
    private val scale: Float get() = min(rootView.width / DESIGN_W, rootView.height / DESIGN_H)

    private fun nodes(): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) { out += n; n.children.forEach(::walk) }
        walk(root.semanticsOwner.rootSemanticsNode)
        return out
    }

    private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun SemanticsNode.desc() = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("").orEmpty()
    private val SemanticsNode.clickable get() = config.contains(SemanticsActions.OnClick)
    private val SemanticsNode.role get() = config.getOrNull(SemanticsProperties.Role)
    private val SemanticsNode.enabled get() = !config.contains(SemanticsProperties.Disabled)
    private val SemanticsNode.selected get() = config.getOrNull(SemanticsProperties.Selected)
    private val SemanticsNode.toggle get() = config.getOrNull(SemanticsProperties.ToggleableState)
    private fun clickables() = nodes().filter { it.clickable }
    private fun byText(t: String) = clickables().filter { it.text() == t }
    private fun byDesc(d: String) = clickables().single { it.desc() == d }

    /** Touch bounds in design px (the canvas is scaled to the window). */
    private fun SemanticsNode.designTouch(): Pair<Float, Float> = touchBoundsInRoot.width / scale to touchBoundsInRoot.height / scale

    /** Design point -> root px -> window px. */
    private fun windowPx(x: Float, y: Float): Pair<Float, Float> {
        val s = scale
        val loc = IntArray(2).also { rootView.getLocationInWindow(it) }
        val ox = (rootView.width - DESIGN_W * s) / 2f; val oy = (rootView.height - DESIGN_H * s) / 2f
        return loc[0] + ox + x * s to loc[1] + oy + y * s
    }

    private fun motion(action: Int, x: Float, y: Float): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
        return MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private fun send(e: MotionEvent) = try { decor.dispatchTouchEvent(e) } finally { e.recycle() }

    private fun tapDesign(x: Float, y: Float, holdMs: Long = TAP_MS, gapMs: Long = FRAME_MS) {
        val (a, b) = windowPx(x, y)
        downAt = SystemClock.uptimeMillis()
        send(motion(MotionEvent.ACTION_DOWN, a, b))
        idle(holdMs)
        send(motion(MotionEvent.ACTION_UP, a, b))
        idle(gapMs)
    }

    private fun dragDesign(from: Pair<Float, Float>, to: Pair<Float, Float>, steps: Int, stepMs: Long = FRAME_MS) {
        val (a, b) = windowPx(from.first, from.second)
        downAt = SystemClock.uptimeMillis()
        send(motion(MotionEvent.ACTION_DOWN, a, b))
        var last = a to b
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            last = windowPx(from.first + (to.first - from.first) * f, from.second + (to.second - from.second) * f)
            idle(stepMs)
            send(motion(MotionEvent.ACTION_MOVE, last.first, last.second))
        }
        idle(stepMs)
        send(motion(MotionEvent.ACTION_UP, last.first, last.second))
        idle(FRAME_MS)
    }

    /** Centre of a node in design px. */
    private fun SemanticsNode.designCenter(): Pair<Float, Float> {
        val s = scale
        val ox = (rootView.width - DESIGN_W * s) / 2f; val oy = (rootView.height - DESIGN_H * s) / 2f
        val c = boundsInRoot.center
        return (c.x - ox) / s to (c.y - oy) / s
    }

    private fun tapNode(n: SemanticsNode) { val (x, y) = n.designCenter(); tapDesign(x, y) }

    // ------------------------------------------------------------------ absurd inputs

    @Test fun absurdStringsRenderInEveryTextComponent() {
        var i by mutableIntStateOf(0)
        show {
            val s = HOSTILE[i]
            Txt(s, 21, 26, Color.White, Modifier.at(10, 10))
            Txt(s, 21, 26, Color.White, Modifier.at(10, 40).width(200.dp), maxLines = 2)
            Para(s, 18, 22, Color.White, 400, Modifier.at(10, 90))
            TxtR(s, 19, 26, Color.White, right = 1270, y = 10)
            Label(s, Color.White, Modifier.at(10, 300))
            LiveTxt({ s }, 19, 23, Color.White, Modifier.at(10, 330))
            IconLabelAt(10, 360, Ic.Gauge, s)
            DemoMark(10, 400, s)
            PillBtn(10, 440, 200, s, {}, ic = Ic.Car)
            OptionChip(230, 440, 200, s, Ic.Music, on = true, onClick = {})
            TabPills(10, 520, listOf(s, s + "2"), s, { it }) {}
            Box(Modifier.at(10, 600)) { Chips(listOf(s, "b"), s, { it }) {} }
            Box(Modifier.at(10, 680)) { Stepper(s, s, {}, {}) }
            SettingRow(500, 600, s, help = s) { ToggleSwitch(0, 0, true) {} }
            WaitingCard(700, 100, 500, 400, Ic.Phone, s, s)
        }
        for (k in HOSTILE.indices) { i = k; idle(FRAME_MS * 3) }
        assertTrue("PillBtn label merged into its button", byText(HOSTILE.last()).isNotEmpty())
    }

    // Each case gets a fresh composition: in this runtime a later recomposition is not reliable from the second test of a class on
    // (Compose keeps the first test's frame clock), and a fresh first composition is what this test is about anyway.
    @Test fun chipsAndTabsWithZeroOneFortyMissingAndDuplicateOptions() {
        val cases = listOf(emptyList(), listOf("one"), List(40) { "opt$it" }, listOf("a", "b"), listOf("dup", "dup", "x"))
        val selections = listOf("nothing", "one", "opt39", "zzz-not-in-list", "dup")
        val picked = mutableListOf<String>()
        for (c in cases.indices) {
            show {
                TabPills(10, 20, cases[c], selections[c], { it }) { picked += "tab:$it" }
                Box(Modifier.at(10, 200)) { Chips(cases[c], selections[c], { it }) { picked += "chip:$it" } }
            }
            settle()
            val sel = clickables().filter { it.selected == true }
            val expectSelectedEach = cases[c].count { it == selections[c] }
            assertEquals("case $c: selected nodes (tabs + chips) " + nodes().map { "${it.text()}:${it.selected}" }, expectSelectedEach * 2, sel.size)
            assertEquals("case $c: one selectable per option per row", cases[c].size * 2, clickables().count { it.selected != null })
            if (c == cases.lastIndex) {
                // duplicates: tapping the second "dup" reports "dup" (the value), not a crash
                tapNode(byText("dup").filter { it.role == Role.Tab }[1])
                assertEquals("tab:dup", picked.last())
            }
            tearDown()
        }
    }

    @Test fun tachSurvivesNanInfinityNegativeAndBrokenScales() {
        val rpms = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -500f, 0f, 3000f, 1e9f)
        val scales = listOf(0f to 6000f, -1f to 6000f, Float.NaN to 6000f, 7000f to 9000f, 7000f to Float.NaN, 7000f to -5f,
            Float.POSITIVE_INFINITY to 6000f, 1e9f to 1e9f, 1000f to 1000f, 7000f to Float.NEGATIVE_INFINITY)
        val rpm = mutableFloatStateOf(0f)
        show {
            scales.forEachIndexed { i, (mx, red) ->
                Tach(rpm, Modifier.at((i % 5) * 250, (i / 5) * 260).size(240.dp), mx, red)
            }
        }
        for (r in rpms) { rpm.floatValue = r; idle(FRAME_MS * 2) }
    }

    @Test fun segBarAndSegSliderSurviveDegenerateCountsFracsAndWidths() {
        val fracs = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5f, 7f, .5f)
        val lits = listOf(-5, 0, 1000, Int.MAX_VALUE, Int.MIN_VALUE, 3)
        var fi by mutableIntStateOf(0)
        show {
            val f = fracs[fi]; val l = lits[fi]
            listOf(0, 1, -3, 20, 300).forEachIndexed { r, n ->
                SegBar(n, 10.dp, Modifier.at(10, 10 + r * 30).width(300.dp), litCount = { l }, litFrom = { l }, vacuumFrom = { -l }, vacuumCount = { l })
                SegSlider(340, 10 + r * 60, 300, 22, n, frac = { f }, knob = true) {}
                SegSlider(700, 10 + r * 60, 10, 22, n, frac = { f }, knob = true) {}      // narrower than both knob insets
                SegSlider(760, 10 + r * 60, 0, 0, n, frac = { f }, knob = r % 2 == 0, hit = 0) {}
            }
            Icon(Ic.Gauge, 0, Color.White, Modifier.at(10, 500))
            Icon(Ic.Gauge, -5, Color.White, Modifier.at(30, 500))
            WaitingCard(100, 450, 60, 80, Ic.Car, "Waiting", "A body that has to wrap in a card narrower than its 120 px padding")
            WaitingCard(300, 450, 0, 0, Ic.Car, "", "")
            WaitingCard(400, 450, -50, -50, Ic.Car, "x", "y")
            PillBtn(600, 450, 0, "", {}, h = 0)
            PillBtn(700, 450, -20, "neg", {}, h = -20)
            OptionChip(800, 450, 0, "", null, on = false, onClick = {}, h = 0)
        }
        for (k in fracs.indices) { fi = k; idle(FRAME_MS * 2) }
    }

    @Test fun segSliderDragFarOutsideOnlyReportsFiniteZeroToOne() {
        val seen = mutableListOf<Float>()
        show { SegSlider(400, 300, 400, 22, 20, frac = { seen.lastOrNull() ?: 0f }, knob = true) { seen += it } }
        dragDesign(500f to 311f, 5000f to -3000f, 12)
        assertEquals("dragged far right ends at 1", 1f, seen.last(), 0f)
        dragDesign(700f to 311f, -4000f to 4000f, 12)
        assertEquals("dragged far left ends at 0", 0f, seen.last(), 0f)
        assertTrue("every report finite and in 0..1: $seen", seen.all { it.isFinite() && it in 0f..1f })
        tapDesign(400f + 24f, 311f); assertEquals("tap on the left inset = 0", 0f, seen.last(), .01f)
        tapDesign(400f + 200f, 311f); assertEquals("tap mid = .5", .5f, seen.last(), .01f)
    }

    @Test fun segSliderNarrowerThanKnobInsetsReportsZeroWithoutCrash() {
        val seen = mutableListOf<Float>()
        show { SegSlider(400, 300, 30, 22, 5, frac = { .5f }, knob = true) { seen += it } }
        dragDesign(401f to 311f, 429f to 311f, 6)
        assertTrue("reports: $seen", seen.isNotEmpty() && seen.all { it == 0f })
    }

    /**
     * A drag must survive the caller recomposing with a new onFrac lambda. Real callers (EngineSoundUi: `{ f -> e.onLevel(..) }`
     * where `e` is rebuilt with the new level) hand a fresh lambda on every value, and SegSlider keys pointerInput on it.
     */
    @Test fun segSliderDragSurvivesCallerPassingNewLambdaEachValue() {
        data class Ui(val level: Int, val set: (Int) -> Unit)
        var level by mutableIntStateOf(0)
        val calls = mutableListOf<Float>()
        show {
            val ui = Ui(level) { level = it }
            SegSlider(400, 300, 424, 22, 20, frac = { ui.level / 20f }, knob = true) { f -> calls += f; ui.set(Math.round(f * 20)) }
        }
        dragDesign(424f to 311f, 800f to 311f, 20)
        assertEquals("drag to the right end ends at level 20 (onFrac calls: ${calls.size})", 20, level)
    }

    private fun fullShot(): Bitmap {
        val v = decor
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }

    /** Near-white pixels (the knob) on the slider's centre row between design x0 and x1. */
    private fun whiteOnRow(b: Bitmap, x0: Float, x1: Float, y: Float): Int {
        var n = 0; var x = x0
        while (x <= x1) {
            val (px, py) = windowPx(x, y)
            val c = b.getPixel(px.toInt().coerceIn(0, b.width - 1), py.toInt().coerceIn(0, b.height - 1))
            if (android.graphics.Color.red(c) > 230 && android.graphics.Color.green(c) > 230 && android.graphics.Color.blue(c) > 230) n++
            x += 1f
        }
        return n
    }

    @Test fun segSliderKnobStaysInsideItsBoxAtBothEnds() {
        var f by mutableFloatStateOf(1f)
        show { SegSlider(400, 300, 400, 22, 20, frac = { f }, knob = true) {} }
        settle()
        assertTrue("knob drawn at 100 %", whiteOnRow(fullShot(), 760f, 800f, 311f) > 0)
        assertEquals("knob past the right edge at 100 %", 0, whiteOnRow(fullShot(), 800.5f, 840f, 311f))
        f = 0f; settle()
        assertTrue("knob drawn at 0 %", whiteOnRow(fullShot(), 400f, 440f, 311f) > 0)
        assertEquals("knob past the left edge at 0 %", 0, whiteOnRow(fullShot(), 360f, 399.5f, 311f))
    }

    /** BUG (low): narrower than the two 24 px knob insets, the knob centre is pinned at the left inset, so it hangs out on the right. */
    @Test fun segSliderNarrowerThanKnobKeepsKnobInsideBox() {
        show { SegSlider(400, 300, 30, 22, 5, frac = { .5f }, knob = true) {} }
        settle()
        val b = fullShot()
        assertTrue("knob drawn", whiteOnRow(b, 395f, 445f, 311f) > 0)
        assertEquals("white knob pixels right of the 30 px slider", 0, whiteOnRow(b, 431f, 460f, 311f))
    }

    // ------------------------------------------------------------------ semantics and touch floors

    @Test fun everyControlIsAClickableWithRoleAndA76pxTouchArea() {
        show {
            PillBtn(20, 20, 20, "tinyPill", {}, h = 20)
            PillBtn(120, 20, 160, "bigPill", {})
            PillBtn(320, 20, 160, "offPill", {}, enabled = false)
            OptionChip(520, 20, 30, "tinyChip", null, on = false, onClick = {})
            OptionChip(620, 20, 160, "onChip", Ic.Car, on = true, onClick = {})
            OptionChip(820, 20, 160, "offChip", null, on = false, onClick = {}, enabled = false)
            TabPills(20, 200, listOf("", "t1", "t2"), "t1", { it }, h = 30) {}
            Box(Modifier.at(20, 320)) { Chips(listOf("", "c1"), "c1", { it }) {} }
            ToggleSwitch(600, 300, true) {}
            ToggleSwitch(800, 300, false) {}
            Box(Modifier.at(20, 450)) { Stepper("5", "km", {}, {}, canMinus = false, canPlus = true) }
            IconBtn(Ic.Car, "tinyIcon", {}, Modifier.at(600, 450), size = 30)
            IconBtn(Ic.Car, "offIcon", {}, Modifier.at(700, 450), enabled = false)
            ToggleSwitch(900, 450, true, label = "Wifi", enabled = false) {}
        }
        val cs = clickables()
        assertTrue("found ${cs.size} clickables", cs.size >= 16)
        for (n in cs) {
            val (w, h) = n.designTouch()
            val who = "'${n.text()}${n.desc()}' role=${n.role}"
            assertTrue("$who has a role", n.role != null)
            assertTrue("$who touch area ${w}x$h >= 76x76 design px", w >= MIN_HIT - .5f && h >= MIN_HIT - .5f)
        }
        assertEquals(Role.Button, byText("bigPill").single().role)
        assertFalse("disabled PillBtn is not enabled", byText("offPill").single().enabled)
        assertFalse("disabled OptionChip is not enabled", byText("offChip").single().enabled)
        assertEquals(true, byText("onChip").single().selected)
        assertEquals(Role.Tab, byText("t1").single().role)
        assertEquals(true, byText("t1").single().selected)
        assertEquals(false, byText("t2").single().selected)
        assertEquals(Role.RadioButton, byText("c1").single().role)
        assertEquals(true, byText("c1").single().selected)
        val switches = cs.filter { it.role == Role.Switch }
        assertEquals(listOf(ToggleableState.On, ToggleableState.Off), switches.filter { it.desc().isEmpty() }.sortedBy { it.boundsInRoot.left }.map { it.toggle })
        val wifi = byDesc("Wifi")
        assertEquals(Role.Switch, wifi.role); assertEquals(ToggleableState.On, wifi.toggle); assertFalse("disabled switch", wifi.enabled)
        assertFalse("disabled IconBtn", byDesc("offIcon").enabled); assertEquals(Role.Button, byDesc("tinyIcon").role)
        val minus = byDesc("Decrease"); val plus = byDesc("Increase")
        assertEquals(Role.Button, minus.role); assertEquals(Role.Button, plus.role)
        assertFalse("Decrease at the limit is disabled", minus.enabled)
        assertTrue(plus.enabled)
    }

    @Test fun overflowingHitAreaReallyTakesTouches() {
        var pill = 0; var sw = 0; var chip = 0; var plus = 0; var tab = ""
        var on by mutableStateOf(false)
        show {
            PillBtn(100, 100, 40, "p", { pill++ }, h = 40)                         // 40 x 40 pill, hit 76 x 76 centred on it
            ToggleSwitch(400, 100, on) { on = !on; sw++ }                          // track y 100..144, hit 84..160
            OptionChip(600, 100, 30, "c", null, on = false, onClick = { chip++ })  // 30 wide, hit 76
            Box(Modifier.at(100, 400)) { Stepper("1", "", {}, { plus++ }) }
            TabPills(600, 400, listOf("a", "b"), "a", { it }, h = 30) { tab = it }
        }
        tapDesign(120f, 100f - 15f)        // 15 px above the visible 40 px pill
        tapDesign(100f - 15f, 120f)        // 15 px left of it
        assertEquals("PillBtn overflow hit", 2, pill)
        tapDesign(444f, 100f + 44f + 12f)  // 12 px under the switch track
        assertEquals("ToggleSwitch overflow hit", 1, sw)
        assertTrue(on)
        tapDesign(600f + 30f + 20f, 122f)  // 20 px right of a 30 px chip
        assertEquals("OptionChip overflow hit", 1, chip)
        val p = byDesc("Increase"); val (px, py) = p.designCenter()
        tapDesign(px, py + 34f)            // 34 px under the centre of a 56 high button (hit is 76 high)
        assertEquals("Stepper + overflow hit", 1, plus)
        val b = byText("b").single(); val (bx, by) = b.designCenter()
        tapDesign(bx, by - 34f)
        assertEquals("TabPills overflow hit", "b", tab)
    }

    @Test fun disabledPillBtnAndOptionChipNeverClickUnderTapStorm() {
        var clicks = 0
        show {
            PillBtn(300, 300, 200, "off", { clicks++ }, enabled = false)
            OptionChip(300, 500, 200, "offc", null, on = true, onClick = { clicks++ }, enabled = false)
            Box(Modifier.at(300, 650)) { Stepper("0", "", { clicks++ }, { clicks++ }, canMinus = false, canPlus = false) }
            ToggleSwitch(800, 300, false, label = "off", enabled = false) { clicks++ }
            IconBtn(Ic.Car, "offIcon", { clicks++ }, Modifier.at(800, 500), enabled = false)
        }
        val rnd = Random(7)
        repeat(200) {
            tapDesign(280f + rnd.nextFloat() * 240f, 280f + rnd.nextFloat() * 96f, rnd.nextLong(0, 80), rnd.nextLong(0, 20))
            tapDesign(280f + rnd.nextFloat() * 240f, 480f + rnd.nextFloat() * 96f, rnd.nextLong(0, 80), rnd.nextLong(0, 20))
            tapDesign(280f + rnd.nextFloat() * 420f, 640f + rnd.nextFloat() * 76f, rnd.nextLong(0, 80), rnd.nextLong(0, 20))
            tapDesign(780f + rnd.nextFloat() * 130f, 280f + rnd.nextFloat() * 76f, rnd.nextLong(0, 80), rnd.nextLong(0, 20))
            tapDesign(790f + rnd.nextFloat() * 76f, 490f + rnd.nextFloat() * 76f, rnd.nextLong(0, 80), rnd.nextLong(0, 20))
        }
        assertEquals("disabled controls clicked", 0, clicks)
    }

    @Test fun toggleSwitchFlipStormEndsInTheRightStateBothMotionModes() {
        for (mode in MotionMode.entries) {
            var on by mutableStateOf(false)
            var flips = 0
            show(settings = Settings(motion = mode)) { ToggleSwitch(500, 300, on) { on = !on; flips++ } }
            val rnd = Random(mode.ordinal + 1L)
            repeat(200) { tapDesign(544f + rnd.nextFloat() * 30 - 15, 322f + rnd.nextFloat() * 30 - 15, rnd.nextLong(0, 40), rnd.nextLong(0, 30)) }
            idle(500)
            assertEquals("$mode flips", 200, flips)
            assertFalse("$mode: 200 flips end off", on)
            assertEquals(ToggleableState.Off, clickables().single().toggle)
            tearDown()
        }
    }

    @Test fun stepperRapidTapsCountExactlyAndRespectLimits() {
        // 80 quick taps on + are 80 clicks (none lost or doubled by the press feedback)
        var plus = 0
        show { Box(Modifier.at(300, 300)) { Stepper("7", "x", {}, { plus++ }, canMinus = true, canPlus = true) } }
        val (px, py) = byDesc("Increase").designCenter()
        repeat(80) { tapDesign(px, py, holdMs = 5, gapMs = 20) }
        settle()
        assertEquals(80, plus)
        tearDown()
        // at each end of the range that button is disabled, announced so, and a tap storm on it does nothing
        for (atTop in listOf(true, false)) {
            var wrong = 0
            show { Box(Modifier.at(300, 300)) { Stepper(if (atTop) "50" else "0", "x", { wrong++ }, { wrong++ }, canMinus = atTop, canPlus = !atTop) } }
            val end = if (atTop) "Increase" else "Decrease"
            val other = if (atTop) "Decrease" else "Increase"
            assertFalse("$end enabled at the end of the range", byDesc(end).enabled)
            assertTrue("$other must stay enabled", byDesc(other).enabled)
            val (ex, ey) = byDesc(end).designCenter()
            repeat(40) { tapDesign(ex, ey, holdMs = 5, gapMs = 20) }
            settle()
            assertEquals("a disabled end was still clickable", 0, wrong)
            tearDown()
        }
    }

    // ------------------------------------------------------------------ palettes

    @Test fun nightPalettesRenderEveryComponent() {
        for (p in listOf(FordPalette.night(), MidnightPalette.night(), FordPalette.night().night())) {
            show(palette = p) { Kitchen(State()) }
            idle(FRAME_MS * 3)
            tearDown()
        }
    }

    // ------------------------------------------------------------------ random storm

    private class State {
        var pillClicks by mutableIntStateOf(0)
        var disabledClicks by mutableIntStateOf(0)
        var tab by mutableStateOf("A")
        var chip by mutableIntStateOf(1)
        var step by mutableIntStateOf(5)
        var on by mutableStateOf(false)
        var toggles by mutableIntStateOf(0)
        var opt by mutableStateOf(false)
        var frac by mutableFloatStateOf(.3f)
        var violations = mutableListOf<String>()
        var lateLimitClicks = 0       // a second tap inside the same frame reaches a button the last tap just disabled
    }

    @Composable
    private fun Kitchen(s: State) {
        PillBtn(40, 40, 160, "Go", { s.pillClicks++ }, primary = true)
        PillBtn(220, 40, 160, "Off", { s.disabledClicks++ }, enabled = false)
        IconBtn(Ic.Car, "Car", { s.pillClicks++ }, Modifier.at(400, 50))
        IconBtn(Ic.Car, "NoCar", { s.disabledClicks++ }, Modifier.at(480, 50), enabled = false)
        TabPills(40, 150, TABS, s.tab, { it }) { if (it !in TABS) s.violations += "tab $it"; s.tab = it }
        Box(Modifier.at(40, 250)) { Chips(listOf(1, 2, 3), s.chip, { "Chip $it" }) { s.chip = it } }
        Box(Modifier.at(40, 360)) {
            Stepper(
                "${s.step}", "km",
                { if (s.step <= 0) s.lateLimitClicks++ else s.step-- },
                { if (s.step >= 10) s.lateLimitClicks++ else s.step++ },
                canMinus = s.step > 0, canPlus = s.step < 10,
            )
        }
        ToggleSwitch(600, 40, s.on) { s.on = !s.on; s.toggles++ }
        OptionChip(760, 40, 200, "Option", Ic.Car, s.opt, { s.opt = !s.opt })
        SegSlider(600, 160, 400, 22, 20, frac = { s.frac }, knob = true, hit = MIN_HIT) { f ->
            if (!f.isFinite() || f !in 0f..1f) s.violations += "frac $f"
            s.frac = f
        }
        SegBar(10, 14.dp, Modifier.at(600, 260).width(400.dp), litCount = { s.step })
        Tach(androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { s.frac * 8000f } }, Modifier.at(960, 420).size(300.dp))
        WaitingCard(40, 480, 500, 280, Ic.Phone, "Waiting", "No source yet. नमस्ते दुनिया مرحبا بالعالم 🚗")
        SettingRow(560, 300, "Setting", help = "help") { ToggleSwitch(0, 0, s.opt) { s.opt = !s.opt } }
    }

    @Test fun randomTapAndDragStormKeepsStateConsistent() {
        val s = State()
        show { Kitchen(s) }
        val rnd = Random(20261214)
        fun pt(): Pair<Float, Float> = if (rnd.nextInt(10) == 0) rnd.nextFloat() * 1500 - 110 to rnd.nextFloat() * 1000 - 100
        else rnd.nextFloat() * DESIGN_W to rnd.nextFloat() * DESIGN_H
        var expectedOn = false
        repeat(STORM) { e ->
            val before = s.toggles
            when (rnd.nextInt(10)) {
                in 0..5 -> { val (x, y) = pt(); tapDesign(x, y, rnd.nextLong(0, 60), rnd.nextLong(0, 20)) }
                6, 7 -> dragDesign(pt(), pt(), rnd.nextInt(1, 8), rnd.nextLong(1, 20))
                8 -> { val (x, y) = pt(); repeat(rnd.nextInt(2, 6)) { tapDesign(x, y, rnd.nextLong(0, 15), rnd.nextLong(0, 15)) } }
                else -> dragDesign(600f + rnd.nextFloat() * 400 to 171f, rnd.nextFloat() * 3000 - 1000 to rnd.nextFloat() * 2000 - 600, 5, 5)
            }
            repeat(s.toggles - before) { expectedOn = !expectedOn }
            assertEquals("event $e: toggle state follows its callbacks", expectedOn, s.on)
            assertTrue("event $e: step ${s.step}", s.step in 0..10)
            assertTrue("event $e: frac ${s.frac}", s.frac.isFinite() && s.frac in 0f..1f)
            assertTrue("event $e: tab ${s.tab}", s.tab in TABS)
            assertTrue("event $e: chip ${s.chip}", s.chip in 1..3)
        }
        idle(500); settle()
        assertEquals("disabled PillBtn clicked", 0, s.disabledClicks)
        assertEquals("violations", emptyList<String>(), s.violations)
        println("storm: ${s.pillClicks} clicks, ${s.toggles} toggles, ${s.lateLimitClicks} same-frame clicks on a just-disabled stepper end")
        val sw = clickables().filter { it.role == Role.Switch }.minBy { it.boundsInRoot.top }
        assertEquals("switch semantics match state", if (s.on) ToggleableState.On else ToggleableState.Off, sw.toggle)
        assertTrue("the storm reached the controls: ${s.pillClicks} clicks, ${s.toggles} toggles", s.pillClicks + s.toggles > 0)
    }

    private companion object {
        const val DESIGN_W = 1280f
        const val DESIGN_H = 800f
        const val FRAME_MS = 16L
        const val TAP_MS = 40L
        const val BOOT_MS = 300L
        const val STORM = 2000
        const val FRAME_PX = 320
        val TABS = listOf("A", "B", "C", "D", "E")
        val HOSTILE = listOf(
            "", " ", "x".repeat(5000), "नमस्ते दुनिया", "🚗🔥👨‍👩‍👧‍👦🏳️‍🌈", "مرحبا بالعالم", "line1\nline2\nline3", "\n", "\t\u0000￿",
            "‮evil‬", "ä".repeat(300) + "नमस्ते" + "🚗".repeat(100),
        )
    }
}
