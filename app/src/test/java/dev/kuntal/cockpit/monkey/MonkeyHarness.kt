package dev.kuntal.cockpit.monkey

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/** One thing that went wrong: what the monkey was doing, and the exception (or a description of the hang / wedge). */
data class Failure(val phase: String, val step: Int, val action: String, val error: Throwable?, val note: String = "") {
    /** The first app frame (dev.kuntal) of the stack, else the first frame: groups the same bug hit by many seeds. */
    val signature: String
        get() {
            val e = generateSequence(error) { it.cause }.lastOrNull() ?: return note
            val top = e.stackTrace.firstOrNull { it.className.startsWith("dev.kuntal") && !it.className.contains(".monkey.") }
                ?: e.stackTrace.firstOrNull()
            return "${e.javaClass.simpleName}: ${e.message?.take(160)} @ $top"
        }
}

/**
 * Drives the real MainActivity in Robolectric with random input and lifecycle abuse. All coordinates the monkey aims at are design
 * coordinates (the 1280x800 canvas), mapped to the window the same way DesignCanvas letterboxes it, so a phone-sized window is hit
 * in the same places. Every step is timed and wrapped: an exception is recorded and the activity rebuilt, so one run reports every
 * distinct bug it can reach instead of the first one.
 */
class MonkeyHarness(seed: Long, private val log: (String) -> Unit = ::println) {
    val rnd = Random(seed)
    val failures = mutableListOf<Failure>()
    var events = 0L
        private set
    var typed = 0
        private set
    private val app: Application = ApplicationProvider.getApplicationContext()
    private var controller: ActivityController<MainActivity>? = null
    private var launch: Intent = Intent()
    private var phase = ""
    private var step = 0
    private val uncaught = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
    private var down = 0L
    private val main = shadowOf(Looper.getMainLooper())

    init {
        Thread.setDefaultUncaughtExceptionHandler { t, e -> uncaught.add(IllegalStateException("uncaught on ${t.name}", e)) }
    }

    val activity: MainActivity get() = controller!!.get()
    private val root: View get() = activity.window.decorView

    // ---------------------------------------------------------------- lifecycle

    fun start(screen: String?, extras: Map<String, Any> = emptyMap()) {
        launch = Intent(app, MainActivity::class.java).apply {
            if (screen != null) putExtra("screen", screen)
            extras.forEach { (k, v) -> when (v) { is Boolean -> putExtra(k, v); else -> putExtra(k, v.toString()) } }
        }
        if (!warm) { warm = true; grace = true }      // the first activity in a JVM loads Robolectric and Compose: not a hang
        rebuild(null)
    }

    private var grace = false
    private var lastRss = 0L
    private val recent = ArrayDeque<String>()

    private fun rebuild(saved: Bundle?) {
        controller?.let { c -> runCatching { if (!c.get().isDestroyed) c.pause().stop().destroy() } }
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        dev.kuntal.cockpit.testing.FreshViewModels.reset()   // and no ViewModel built on an earlier test's Application
        controller = Robolectric.buildActivity(MainActivity::class.java, Intent(launch)).let { if (saved != null) it.setup(saved) else it.setup() }
        idle(BOOT_IDLE_MS)
    }

    fun finish() {
        // what the monkey changed: proof that its input reaches the app (default settings and no records would mean it does not)
        controller?.get()?.takeIf { !it.isDestroyed }?.let { a ->
            val d = androidx.lifecycle.ViewModelProvider(a)[dev.kuntal.cockpit.CockpitViewModel::class.java].data.value
            val changed = dev.kuntal.cockpit.SettingsStore.get(a).flow.value.toMap().filter { (k, v) -> dev.kuntal.cockpit.data.Settings().toMap()[k] != v }
            log("monkey: data trips=${d.trips.all().size} fuel=${d.fuel.all().size} service=${d.service.all().size}; settings changed ${changed.keys}")
        }
        controller?.let { c -> runCatching { if (!c.get().isDestroyed) c.pause().stop().destroy() } }
        controller = null
        idle(FRAME_MS)
    }

    /**
     * Lets [ms] of virtual time pass, then draws one frame. The test runtime has no surface, so nothing draws unless asked, and
     * Compose lays out a changed text field only in the draw pass: without this, key events met layouts a device would have redrawn
     * long before (a typed host followed by DPAD_DOWN "crashed" on a stale layout, which no device can reach after a frame).
     */
    fun idle(ms: Long) {
        main.idleFor(ms, TimeUnit.MILLISECONDS)
        frame()
    }

    private val tiny = Bitmap.createBitmap(FRAME_PX, FRAME_PX * 5 / 8, Bitmap.Config.ARGB_8888)
    private fun frame() {
        val v = controller?.get()?.takeIf { !it.isDestroyed }?.window?.decorView ?: return
        if (v.width <= 0 || v.height <= 0) return
        val k = FRAME_PX.toFloat() / v.width
        v.draw(Canvas(tiny).apply { scale(k, k) })
    }

    /** Runs one monkey action: timed, exceptions recorded (then the activity is rebuilt so the run goes on). */
    fun act(name: String, block: () -> Unit) {
        step++; events++
        if (name != "idle") { recent.addLast(name); if (recent.size > RECENT) recent.removeFirst() }
        if (events % RSS_EVERY == 0L) log("monkey: $events events, $phase#$step, rss ${rss()} MB, heap ${(Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }) shr 20} MB")
        val t0 = System.nanoTime()
        try {
            block()
        } catch (e: Throwable) {
            record(name, e)
            runCatching { rebuild(null) }.onFailure { record("rebuild after $name", it) }
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        if (System.getProperty("monkey.rss") != null) { val r = rss(); if (r - lastRss > RSS_JUMP_MB) log("monkey: rss +${r - lastRss} MB to $r in $phase#$step $name"); lastRss = r }
        if (grace) grace = false
        else if (ms > HANG_MS) failures += Failure(phase, step, name, null, "step took $ms ms (ANR-like)").also { log("monkey: HANG $phase#$step $name $ms ms") }
        drainUncaught(name)
    }

    /** Resident memory of the test JVM: native growth (text layout, bitmaps) does not show in the heap. */
    private fun rss(): Long = runCatching {
        java.io.File("/proc/self/status").readLines().first { it.startsWith("VmRSS") }.filter(Char::isDigit).toLong() / 1024
    }.getOrDefault(-1)

    private fun drainUncaught(name: String) {
        val es = synchronized(uncaught) { uncaught.toList().also { uncaught.clear() } }
        es.forEach { record("$name (background)", it) }
    }

    private fun record(name: String, e: Throwable) {
        val f = Failure(phase, step, name, e)
        failures += f
        log("monkey: FAIL $phase#$step $name -> ${f.signature}\n    after: ${recent.joinToString(" | ")}")
        if (failures.size <= MAX_TRACES) e.printStackTrace(System.out)
    }

    fun phase(name: String) { phase = name; step = 0; log("monkey: phase $name") }

    fun pauseResume() = controller!!.pause().resume()
    fun stopStart() { controller!!.pause().stop(); idle(if (rnd.nextInt(4) == 0) LONG_BACKGROUND_MS else rnd.nextLong(FRAME_MS, BACKGROUND_MS)); controller!!.restart(); ensureResumed() }
    /** The driver opens another app (YouTube Music, Google Maps) for [ms] of virtual time, then comes back to the launcher. */
    /** Another app comes to the front and stays there: the activity is stopped until [comeBack]. */
    fun leave() { controller!!.pause().stop(); idle(FRAME_MS) }
    fun comeBack() { controller!!.restart(); ensureResumed() }
    fun away(ms: Long) { controller!!.pause().stop(); idle(ms); controller!!.restart(); ensureResumed() }
    fun recreate() {
        try { controller!!.recreate() } catch (e: NullPointerException) {
            // Robolectric's own bookkeeping after the new activity is up (ActivityController.windowFocusChanged: no window root when the
            // activity had been recreated by an earlier configuration change). The app's part is done; carry on with a fresh one.
            if (e.stackTrace.firstOrNull { !it.className.startsWith("com.google.common") }?.className?.startsWith("org.robolectric") != true) throw e
            rebuild(null)
        }
        idle(BOOT_IDLE_MS)
    }
    fun home() { controller!!.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }

    /** Process death: state saved, the activity destroyed, a new one built from the saved state (singletons survive, as they would not). */
    fun processDeath(change: (Bundle) -> Unit = {}) {
        val c = controller!!
        val b = Bundle()
        c.pause().stop(); c.saveInstanceState(b); c.destroy(); change(b)
        controller = null
        rebuild(b)
    }

    /** A configuration change through Robolectric's qualifiers ("+port", "+night", a whole new device string) or a font scale. */
    fun configChange(qualifiers: String?, fontScale: Float? = null) {
        if (qualifiers != null) RuntimeEnvironment.setQualifiers(qualifiers)
        if (fontScale != null) RuntimeEnvironment.setFontScale(fontScale)
        controller!!.configurationChange()
        idle(BOOT_IDLE_MS)
    }

    private fun ensureResumed() {
        val c = controller!!
        val s = (c.get() as androidx.lifecycle.LifecycleOwner).lifecycle.currentState
        if (s == Lifecycle.State.CREATED) c.start()
        if (!c.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) c.resume()
        idle(FRAME_MS * 2)
    }

    // ---------------------------------------------------------------- geometry

    /** Design point -> window pixel (DesignCanvas: uniform scale, centred). */
    fun px(x: Float, y: Float): Pair<Float, Float> {
        val w = root.width.toFloat(); val h = root.height.toFloat()
        val s = min(w / DESIGN_W, h / DESIGN_H)
        return (w - DESIGN_W * s) / 2f + x * s to (h - DESIGN_H * s) / 2f + y * s
    }

    private fun randomDesignPoint(): Pair<Float, Float> = when (rnd.nextInt(10)) {
        0 -> rnd.nextFloat() * (DESIGN_W + 200) - 100 to rnd.nextFloat() * (DESIGN_H + 200) - 100     // edges and outside the canvas
        1 -> DOCK_X to DOCK_Y0 + DOCK_STEP * rnd.nextInt(DOCK_SLOTS)                                // the dock
        2 -> rnd.nextFloat() * DESIGN_W to rnd.nextFloat() * STATUS_H                                 // the status bar (quick panel, Meg)
        else -> rnd.nextFloat() * DESIGN_W to rnd.nextFloat() * DESIGN_H
    }

    // ---------------------------------------------------------------- input

    private fun motion(action: Int, pts: List<Pair<Float, Float>>, ids: List<Int> = pts.indices.toList()): MotionEvent {
        val props = Array(pts.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(pts.size) { i -> MotionEvent.PointerCoords().apply { x = pts[i].first; y = pts[i].second; pressure = 1f; size = 1f } }
        val now = SystemClock.uptimeMillis()
        return MotionEvent.obtain(down, now, action, pts.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private fun send(e: MotionEvent) { try { root.dispatchTouchEvent(e) } finally { e.recycle() } }

    fun tapDesign(x: Float, y: Float, holdMs: Long = TAP_MS) { val (a, b) = px(x, y); tapPx(a, b, holdMs) }

    fun tapPx(x: Float, y: Float, holdMs: Long = TAP_MS) {
        down = SystemClock.uptimeMillis()
        send(motion(MotionEvent.ACTION_DOWN, listOf(x to y)))
        idle(holdMs)
        send(motion(MotionEvent.ACTION_UP, listOf(x to y)))
    }

    fun drag(from: Pair<Float, Float>, to: Pair<Float, Float>, steps: Int, stepMs: Long, cancel: Boolean = false) {
        down = SystemClock.uptimeMillis()
        send(motion(MotionEvent.ACTION_DOWN, listOf(from)))
        var last = from
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            last = from.first + (to.first - from.first) * f to from.second + (to.second - from.second) * f
            idle(stepMs)
            send(motion(MotionEvent.ACTION_MOVE, listOf(last)))
        }
        send(motion(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, listOf(last)))
    }

    /** 2-5 fingers: down, pointer downs, a few moves of all of them, then pointer ups in random order (or a cancel), then up. */
    fun multiTouch(n: Int, cancel: Boolean) {
        val pts = MutableList(n) { px(rnd.nextFloat() * DESIGN_W, rnd.nextFloat() * DESIGN_H) }
        val ids = MutableList(n) { it }
        down = SystemClock.uptimeMillis()
        send(motion(MotionEvent.ACTION_DOWN, pts.take(1), ids.take(1)))
        for (k in 2..n) { idle(rnd.nextLong(0, MT_GAP_MS)); send(motion(pointerAction(MotionEvent.ACTION_POINTER_DOWN, k - 1), pts.take(k), ids.take(k))) }
        repeat(rnd.nextInt(1, MT_MOVES)) {
            for (i in pts.indices) pts[i] = pts[i].first + rnd.nextFloat() * MT_JITTER - MT_JITTER / 2 to pts[i].second + rnd.nextFloat() * MT_JITTER - MT_JITTER / 2
            idle(FRAME_MS); send(motion(MotionEvent.ACTION_MOVE, pts, ids))
        }
        if (cancel) { send(motion(MotionEvent.ACTION_CANCEL, pts, ids)); return }
        while (pts.size > 1) {
            val i = rnd.nextInt(pts.size)
            send(motion(pointerAction(MotionEvent.ACTION_POINTER_UP, i), pts, ids))
            pts.removeAt(i); ids.removeAt(i); idle(rnd.nextLong(0, MT_GAP_MS))
        }
        send(motion(MotionEvent.ACTION_UP, pts, ids))
    }

    private fun pointerAction(action: Int, index: Int) = action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    fun key(code: Int, longPress: Boolean = false) {
        val t = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        if (longPress) { idle(LONG_MS); activity.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1, 0, 0, 0, KeyEvent.FLAG_LONG_PRESS)) }
        activity.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
    }

    /** Types into whatever text field has focus, the way an IME does (commitText), so any string can be typed. */
    fun type(text: String): Boolean {
        val v = composeView(root) ?: return false
        val ic = v.onCreateInputConnection(EditorInfo()) ?: return false
        ic.commitText(text, 1)
        typed++
        return true
    }

    /** The text of the focused field, as an IME reads it. */
    fun fieldText(): String? {
        val v = composeView(root) ?: return null
        val ic = v.onCreateInputConnection(EditorInfo()) ?: return null
        return ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text?.toString()
    }

    fun deleteAll(): Boolean {
        val v = composeView(root) ?: return false
        val ic = v.onCreateInputConnection(EditorInfo()) ?: return false
        ic.deleteSurroundingText(Int.MAX_VALUE / 2, Int.MAX_VALUE / 2)
        return true
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    fun shot(f: java.io.File) {
        val v = root
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    /** A signature of the pixels in a design rectangle (head-unit window: design = pixels), for "is this still the same picture" checks. */
    fun region(x0: Int, y0: Int, x1: Int, y1: Int): Long {
        val v = root
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        var h = 1L
        for (y in y0 until y1 step 3) for (x in x0 until x1 step 3) h = h * 31 + b.getPixel(x, y)
        b.recycle()
        return h
    }

    /** Draws the window into a bitmap: catches draw-phase crashes, and gives a cheap signature of what is on screen. */
    fun draw(): Long {
        val v = root
        if (v.width <= 0 || v.height <= 0) return 0
        // At most the design's size: a 3840 dp xxxhdpi window is a 265 MB bitmap, and the test runtime does not free them on recycle()
        val k = min(1f, DESIGN_W / v.width)
        val b = Bitmap.createBitmap((v.width * k).toInt().coerceAtLeast(1), (v.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).apply { scale(k, k) })
        var h = 1L
        var y = 0
        while (y < b.height) { var x = 0; while (x < b.width) { h = h * 31 + b.getPixel(x, y); x += SIG_STRIDE }; y += SIG_STRIDE }
        b.recycle()
        return h
    }

    // ---------------------------------------------------------------- the monkey itself

    /** [n] random events on whatever screen is showing; [lifecycle] also mixes in pause/stop/recreate/config/process death. */
    fun chaos(n: Int, lifecycle: Boolean) {
        repeat(n) {
            val r = rnd.nextInt(100)
            when {
                r < 30 -> act("tap") { val (x, y) = randomDesignPoint(); tapDesign(x, y, rnd.nextLong(0, TAP_MS * 2)) }
                r < 36 -> act("double/triple tap") { val (x, y) = randomDesignPoint(); repeat(rnd.nextInt(2, 4)) { tapDesign(x, y, rnd.nextLong(0, TAP_MS)); idle(rnd.nextLong(0, TAP_MS)) } }
                r < 40 -> act("long press") { val (x, y) = randomDesignPoint(); tapDesign(x, y, LONG_MS + rnd.nextLong(0, LONG_MS)) }
                r < 50 -> act("drag/fling") {
                    val a = randomDesignPoint(); val b = randomDesignPoint()
                    drag(px(a.first, a.second), px(b.first, b.second), rnd.nextInt(1, DRAG_STEPS), rnd.nextLong(1, FRAME_MS), cancel = rnd.nextInt(5) == 0)
                }
                r < 56 -> act("multi-touch") { multiTouch(rnd.nextInt(2, MAX_POINTERS + 1), cancel = rnd.nextInt(4) == 0) }
                r < 58 -> act("odd coordinates") { oddCoordinates() }
                r < 70 -> act("dock") { tapDesign(DOCK_X, DOCK_Y0 + DOCK_STEP * rnd.nextInt(DOCK_SLOTS)) }
                r < 80 -> { val k = KEYS[rnd.nextInt(KEYS.size)]; act("key ${KeyEvent.keyCodeToString(k)}") { key(k, longPress = rnd.nextInt(8) == 0) } }
                r < 82 -> act("HOME") { home() }
                r < 84 -> act("type") { type(ODD_TEXT[rnd.nextInt(ODD_TEXT.size)]) }
                r < 85 -> act("dock storm") { repeat(rnd.nextInt(5, 25)) { tapDesign(DOCK_X, DOCK_Y0 + DOCK_STEP * rnd.nextInt(DOCK_SLOTS), 0); idle(rnd.nextLong(0, FRAME_MS)) } }
                r < 86 -> { val said = SAYS[rnd.nextInt(SAYS.size)]; act("Meg: $said") { dev.kuntal.cockpit.voice.android.Meg.get(activity).inject(said) } }
                lifecycle && r < 100 -> lifecycleEvent()
                // a Compose delay() runs on wall-clock time in this runtime: now and then let real time pass too (notices, commits, Meg)
                else -> act("wait") { if (rnd.nextInt(REAL_WAIT_ONE_IN) == 0) Thread.sleep(rnd.nextLong(REAL_WAIT_MS)); idle(rnd.nextLong(FRAME_MS, WAIT_MS)) }
            }
            act("idle") { idle(rnd.nextLong(0, IDLE_MS)) }
            if (it % DRAW_EVERY == 0) act("draw") { draw() }
        }
    }

    private fun oddCoordinates() {
        val odd = listOf(Float.NaN, -1f, -10_000f, Float.MAX_VALUE, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, 1e9f, -0f)
        val x = odd[rnd.nextInt(odd.size)]; val y = if (rnd.nextBoolean()) odd[rnd.nextInt(odd.size)] else rnd.nextFloat() * root.height
        when (rnd.nextInt(3)) {
            0 -> tapPx(x, y)
            1 -> drag(x to y, rnd.nextFloat() * root.width to rnd.nextFloat() * root.height, 3, FRAME_MS)
            else -> drag(rnd.nextFloat() * root.width to rnd.nextFloat() * root.height, x to y, 3, FRAME_MS)
        }
    }

    private fun lifecycleEvent() = when (rnd.nextInt(13)) {
        9 -> act("odd device") { configChange(ODD_DEVICES[rnd.nextInt(ODD_DEVICES.size)]) }
        10 -> act("locale") { configChange(LOCALES[rnd.nextInt(LOCALES.size)]) }
        11 -> act("trim memory") { activity.onTrimMemory(TRIM_LEVELS[rnd.nextInt(TRIM_LEVELS.size)]); activity.onLowMemory(); idle(FRAME_MS) }
        12 -> act("home storm") { repeat(rnd.nextInt(2, 8)) { home(); idle(rnd.nextLong(0, FRAME_MS * 3)) } }
        0 -> act("pause/resume") { pauseResume() }
        1 -> act("stop/start") { stopStart() }
        2 -> act("recreate") { recreate() }
        3 -> act("rotate portrait") { configChange("+port") }
        4 -> act("rotate landscape") { configChange("+land") }
        5 -> act("phone qualifiers") { configChange(if (rnd.nextBoolean()) PHONE else HEAD_UNIT) }
        6 -> act("font scale") { configChange(null, if (rnd.nextBoolean()) 2f else 1f) }
        7 -> act("night mode") { configChange(if (rnd.nextBoolean()) "+night" else "+notnight") }
        else -> act("process death") { processDeath() }
    }

    /**
     * Is the app still alive and answering? BACK (pressed until what is open over the screen is closed too) goes Home, the launcher's
     * rule, and from Home the dock's Drive tile must change what is drawn, and the Home tile must change it back. A screen that no
     * longer changes is wedged.
     */
    fun probe(where: String) {
        act("probe $where") {
            check(!activity.isFinishing && !activity.isDestroyed) { "activity finished/destroyed at probe $where" }
            idle(NOTICE_MS)                                // let a notice or the Meg layer time out
            repeat(BACKS) { key(KeyEvent.KEYCODE_BACK); idle(SETTLE_MS) }    // Meg, then the quick panel, then the screen (Parking has no dock)
            // Twice at most: on a loaded machine (the whole suite in parallel forks) one settle can be too short for a screen
            // change, and a real wedge fails the slow pass as well.
            var stuck = (0 until 2).all { pass -> dockStuck(if (pass == 0) SETTLE_MS else WAIT_MS) }
            // The demo car may go into reverse during the probe itself, and Parking has no dock on purpose: once more, out of reverse
            if (stuck && dev.kuntal.cockpit.DebugHooks.shown == "Parking") {
                waitOutReverse()
                repeat(BACKS) { key(KeyEvent.KEYCODE_BACK); idle(SETTLE_MS) }
                stuck = dockStuck(WAIT_MS)
            }
            if (stuck) {
                val state = activity.lifecycle.currentState
                log("monkey: wedge diag: meg=${dev.kuntal.cockpit.voice.android.Meg.get(activity).ui.value} back=${activity.onBackPressedDispatcher.hasEnabledCallbacks()} focus=${activity.currentFocus}")
                failures += Failure(phase, step, "probe $where", null, "wedged: the dock no longer changes the screen ($state)")
                log("monkey: WEDGED at $where, activity $state\n    after: ${recent.joinToString(" | ")}")
                System.getProperty("monkey.shots")?.let { dir -> shot(java.io.File(dir, "wedged-${phase.replace(' ', '_')}-$step.png")) }
            }
        }
    }

    /** Home, Drive, Home from the dock with [settle] after each tap: true when two neighbours drew the same frame. */
    private fun dockStuck(settle: Long): Boolean {
        tapDesign(DOCK_X, DOCK_Y0); idle(settle)       // Home (also closes the quick panel)
        val home = draw()
        tapDesign(DOCK_X, DOCK_Y0 + DOCK_STEP); idle(settle)
        val drive = draw()
        tapDesign(DOCK_X, DOCK_Y0); idle(settle)
        val back = draw()
        return home == drive || drive == back
    }

    companion object {
        private var warm = false
        const val DESIGN_W = 1280f
        const val DESIGN_H = 800f
        const val DOCK_X = 1168f + 11 + 45
        const val DOCK_Y0 = 56f + 8 + 3 + 42
        const val DOCK_STEP = 91f
        const val DOCK_SLOTS = 8
        const val STATUS_H = 56f
        const val FRAME_MS = 16L
        const val TAP_MS = 60L
        const val LONG_MS = 700L
        const val IDLE_MS = 120L
        const val WAIT_MS = 1_500L
        const val BOOT_IDLE_MS = 1_200L
        const val BACKGROUND_MS = 6_000L
        const val LONG_BACKGROUND_MS = 15_000L     // past the 5 s + 5 s WhileSubscribed grace: the sources stop and restart
        const val NOTICE_MS = 3_000L
        const val SETTLE_MS = 400L
        const val HANG_MS = 5_000L
        const val DRAW_EVERY = 25
        const val RSS_EVERY = 250L
        const val RECENT = 20
        const val FRAME_PX = 64
        const val BACKS = 3
        const val REAL_WAIT_ONE_IN = 15
        const val REAL_WAIT_MS = 900L
        const val RSS_JUMP_MB = 40
        const val SIG_STRIDE = 7
        const val DRAG_STEPS = 12
        const val MAX_POINTERS = 5
        const val MT_GAP_MS = 40L
        const val MT_MOVES = 6
        const val MT_JITTER = 120f
        const val MAX_TRACES = 12
        const val HEAD_UNIT = "w1280dp-h800dp-land-mdpi"
        const val PHONE = "w780dp-h360dp-land-xxhdpi"
        val KEYS = listOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_PAGE_DOWN,
        )
        val ODD_DEVICES = listOf("w320dp-h480dp-port-ldpi", "w3840dp-h1080dp-land-xxxhdpi", "w200dp-h200dp-hdpi", "w1024dp-h600dp-land-mdpi", "+round")
        val LOCALES = listOf("+ar", "+he", "+hi", "+en", "+ldrtl", "+ldltr", "+de")
        val TRIM_LEVELS = listOf(5, 10, 15, 20, 40, 60, 80)
        /** What Meg does to the UI (screens, volume, music, the logs), not her grammar: that has its own tests. */
        val SAYS = listOf(
            "open the drive screen", "open settings", "open trips", "open the car screen", "go home", "open diagnostics", "open radio",
            "volume 10", "volume up", "mute", "unmute", "next song", "pause", "play", "shuffle on", "forward 30 seconds",
            "filled 30 litres for 3200", "oil change done", "what's due", "how is the car", "cancel", "call Aarav", "navigate to Phoenix",
        )
        val ODD_TEXT = listOf(
            "192.168.0.10", "", " ", "0", "-5", "+7", "65536", "99999999999999999999", "1e3", "::1", "[fe80::1%wlan0]",
            "x".repeat(20_000), "‮evil‬", "\u0000\u0001\u0007", "日本語ホスト", "🚗🚗🚗", "\n\n\t", "á́́", "%s%n%d",
            "\uD83D", "٣٥٠٠٠", "localhost:35000", "' OR 1=1 --",
        )
    }
}
