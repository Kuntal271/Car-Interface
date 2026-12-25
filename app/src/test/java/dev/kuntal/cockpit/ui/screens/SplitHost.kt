package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.util.concurrent.TimeUnit

/** A navigator that only records what the screen asked of it; tests set its state directly. */
class FakeNav : Navigator {
    override val state = MutableStateFlow<NavState>(NavState.Idle)
    override val search = MutableStateFlow(PlaceSearch())
    override val recents = MutableStateFlow<List<Destination>>(emptyList())
    val calls = mutableListOf<String>()
    override fun find(query: String) { calls += "find:$query"; search.value = PlaceSearch(query, busy = true) }
    override fun navigateTo(query: String, routed: (Boolean) -> Unit, outcome: (Destination?) -> Unit) { calls += "navigate:$query" }
    override fun clearSearch() { calls += "clear"; search.value = PlaceSearch() }
    override fun go(place: Destination) { calls += "go:${place.name}" }
    override fun stop() { calls += "stop"; state.value = NavState.Idle }
    override fun retry() { calls += "retry" }
    /** Stops for the trip bar's chips (item 14); null: a navigator without stops, as before. */
    var book: FakeStops? = null
    override val stops: dev.kuntal.cockpit.data.StopBook? get() = book
    override val saved = MutableStateFlow(dev.kuntal.cockpit.data.SavedPlaces())
    override fun save(kind: dev.kuntal.cockpit.data.SavedKind, place: Destination?) {
        calls += "save:${kind.label}:${place?.name}"
        saved.value = saved.value.with(kind, place)
    }
}

/** Stops the screen shows; a removal is recorded and takes the stop off, as the real book does. */
class FakeStops(vararg names: String) : dev.kuntal.cockpit.data.StopBook {
    override val list = MutableStateFlow(names.mapIndexed { i, n -> Destination(n, "", LatLon(12.97 + i * 1e-3, 77.6)) })
    override val note = MutableStateFlow<dev.kuntal.cockpit.data.StopNote?>(null)
    val removed = mutableListOf<Int>()
    override fun add(query: String, done: (dev.kuntal.cockpit.data.StopNote) -> Unit) = Unit
    override fun remove(index: Int) { removed += index; list.value = list.value.filterIndexed { i, _ -> i != index } }
}

/**
 * The Robolectric SDK the split-screen break tests run on: not the SDK 30 of the rest of the suite. Robolectric gives each SDK its own sandbox, so these tests get their own copy of Compose's process-wide state (its frame
 * clock and snapshot manager belong to whichever test drew first): sharing one, they broke, or were broken by, the app's other screen
 * tests depending on the order the JVM ran them in. (The opt-in picture gallery, SplitShots, stays on SDK 30.)
 */
const val SPLIT_SDK = 35

/**
 * The split screen alone in a bare activity at 1280x800 (mdpi: one design px is one pixel), with fakes for everything it reads, so a
 * test can set any state, tap at design coordinates and take a picture.
 */
class SplitHost(
    allowed: Boolean = true, palette: Palette = FordPalette, media: MediaSource? = null, enabled: Boolean = true, surface: MapSurface = SketchMap,
) {
    val fix = MutableStateFlow<GeoFix?>(null)
    val guide = MutableStateFlow<NavGuide?>(null)
    val nav = FakeNav()
    var allowed = allowed
    var enabled = enabled
    var settingsOpened = 0
    var asked = 0
    var opened = 0
    var destinationAsked = 0
    var started = 0
    var stopped = 0
    val night = mutableStateOf(false)
    val voiceMuted = MutableStateFlow(false)
    val voiceFailed = MutableStateFlow(false)
    /** The speed the shell reads (team maps' item 3); [speedChanged] tells the map a new one came, as a GPS fix does. */
    @Volatile var speed = dev.kuntal.cockpit.data.SpeedRead(null, dev.kuntal.cockpit.data.SpeedSource.NONE)
    private val speedTicks = MutableStateFlow(0L)
    fun speedChanged() { speedTicks.value = speedTicks.value + 1 }
    /** A GPS fix at [mps], read by the shell too, as on the unit. */
    fun drives(mps: Double) {
        fix.value = CAR.copy(speedMps = mps.toFloat())
        speed = dev.kuntal.cockpit.data.SpeedRead(mps * 3.6, dev.kuntal.cockpit.data.SpeedSource.GPS)
        speedChanged()
    }
    val map = SplitMap(
        fix, guide, MutableStateFlow(null), surface,
        LocationAccess({ this.allowed }, { asked++ }, { started++; true }, { stopped++ }, { enabled }, { settingsOpened++ }),
        nav, openMaps = { opened++ }, speed = { speed }, speedChanges = speedTicks,
        voiceMuted = voiceMuted, voiceFailed = voiceFailed,
    )
    private val controller = run {
        // Compose caches its main-thread dispatcher, and with it the Choreographer of the first test that drew, in a ThreadLocal;
        // Robolectric resets the Choreographer between tests, so a later screen would never get a frame. Forget the cached one.
        forgetComposeDispatcher()
        // Animations run at real speed, as on a car, whatever an earlier test in this JVM left the global scale at.
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        // Frames at 60 Hz as on a device: with Robolectric's default (every frame at once) the endless route spinner starves the
        // recomposer and the screen stops following its state. Put back in close().
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(FRAME_MS))
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        Robolectric.buildActivity(ComponentActivity::class.java).setup()
    }
    val activity: ComponentActivity get() = controller.get()

    init {
        activity.setContent { DesignCanvas(palette) { SplitScreen(map, media, night = night.value, askDestination = { destinationAsked++ }) { opened++ } } }
        idle()
    }

    /**
     * Runs the main thread for [ms], then draws one frame (as MonkeyHarness does). Compose's GlobalSnapshotManager belongs to whichever
     * test in this JVM drew first, so a state change made outside composition is announced here; and the test runtime has no surface,
     * so nothing is laid out for a touch until a frame is drawn.
     */
    fun idle(ms: Long = 50) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        val v = activity.window.decorView
        if (activity.isDestroyed || v.width <= 0 || v.height <= 0) return
        val f = frame?.takeIf { it.width == v.width && it.height == v.height } ?: Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        frame = f
        v.draw(Canvas(f))
    }

    private var frame: Bitmap? = null

    /** A finger tap at design coordinates (one design px is one pixel here), sent as a real touchscreen would send it. */
    fun tap(x: Int, y: Int) {
        idle(100)
        val down = SystemClock.uptimeMillis()
        send(down, MotionEvent.ACTION_DOWN, x, y)
        idle(TAP_MS)
        send(down, MotionEvent.ACTION_UP, x, y)
        idle(200)
    }

    private fun send(down: Long, action: Int, x: Int, y: Int) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x.toFloat(); this.y = y.toFloat(); pressure = 1f; size = 1f })
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { activity.window.decorView.dispatchTouchEvent(e) } finally { e.recycle() }
    }

    /**
     * Taps ([x], [y]) until [done] or a few tries are used: under a loaded JVM Robolectric's frames can lag a state change by more than
     * any fixed wait, and a driver would tap again too. The caller still asserts the outcome.
     */
    /** What the screen says to a screen reader: the content descriptions on screen now. */
    fun descriptions(): List<String> =
        nodes().flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty() }

    /** The words on screen now. */
    fun texts(): List<String> =
        nodes().flatMap { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } }

    /** Whether the text field has the focus (with it comes the keyboard); null without a field on screen. */
    fun fieldFocused(): Boolean? = nodes().firstOrNull { androidx.compose.ui.semantics.SemanticsProperties.EditableText in it.config }
        ?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused)

    private fun nodes(): List<androidx.compose.ui.semantics.SemanticsNode> {
        fun find(v: android.view.View): android.view.View? {
            if (v.javaClass.name.endsWith("AndroidComposeView")) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        val root = find(activity.window.decorView) as androidx.compose.ui.node.RootForTest
        val out = mutableListOf<androidx.compose.ui.semantics.SemanticsNode>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            out += n
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    /** Runs the screen until [seen], a few seconds at most (a frame can lag a state change); the caller asserts the outcome. */
    fun waitFor(seen: () -> Boolean) = repeat(WAITS) { if (!seen()) idle(300) }

    fun tapUntil(x: Int, y: Int, done: () -> Boolean) {
        repeat(TRIES) { if (!done()) { idle(500); tap(x, y) } }
    }

    fun shot(dir: String, name: String) {
        if (dir.isEmpty()) return
        idle(400)
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Ends the activity, lets the frame it may still have asked for run, and puts the choreographer back the way Robolectric starts
     * it. Compose keeps one frame clock per thread for the whole JVM: a frame left pending when Robolectric clears the queue at the
     * end of a test leaves that clock waiting for ever, and every Compose test of a later class (MonkeyTest, the next SplitHost test)
     * then stops recomposing.
     */
    /**
     * Leaves nothing behind for the next test in this JVM: the activity is gone (and with it the endless spinner), its last work is
     * run, and the choreographer is back to Robolectric's own clock.
     */
    fun close() {
        controller.pause().stop().destroy()
        idle(100)
        ShadowChoreographer.setPaused(false)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1))
        shadowOf(Looper.getMainLooper()).idle()
    }

    companion object {
        private const val TAP_MS = 60L
        private const val TRIES = 4
        private const val WAITS = 10
        private const val FRAME_MS = 16L

        /**
         * Compose caches its main-thread dispatcher, and with it the Choreographer of the first test that drew, in a ThreadLocal;
         * Robolectric resets the Choreographer between tests, so a screen built later would never get a frame.
         */
        fun forgetComposeDispatcher() {
            val cached = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher").getDeclaredField("currentThread")
            cached.isAccessible = true
            (cached.get(null) as ThreadLocal<*>).remove()
        }

        val TO = Destination("Toit Brewpub", "100 Feet Road, Indiranagar, Bengaluru", LatLon(12.9719, 77.6412))
        val CAR = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 11f)

        /** An L-shaped route from the car: east along MG Road, then north. */
        fun route(): Route {
            val east = (0..20).map { LatLon(12.9756, 77.6066 + it * 0.0006) }
            val north = (1..12).map { LatLon(12.9756 + it * 0.0006, 77.6186) }
            return Route(
                east + north,
                listOf(Step(0, Turn.Depart, "Head along Mahatma Gandhi Road"), Step(20, Turn.Left, "Turn left onto 100 Feet Road"), Step(32, Turn.Arrive, "You have arrived")),
                2_800.0, 420.0, TO,
            )
        }
    }
}
