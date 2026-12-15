package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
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
    override fun navigateTo(query: String) { calls += "navigate:$query" }
    override fun clearSearch() { calls += "clear"; search.value = PlaceSearch() }
    override fun go(place: Destination) { calls += "go:${place.name}" }
    override fun stop() { calls += "stop"; state.value = NavState.Idle }
    override fun retry() { calls += "retry" }
}

/**
 * The split screen alone in a bare activity at 1280x800 (mdpi: one design px is one pixel), with fakes for everything it reads, so a
 * test can set any state, tap at design coordinates and take a picture.
 */
class SplitHost(allowed: Boolean = true, palette: Palette = FordPalette, media: MediaSource? = null) {
    val fix = MutableStateFlow<GeoFix?>(null)
    val guide = MutableStateFlow<NavGuide?>(null)
    val nav = FakeNav()
    var allowed = allowed
    var asked = 0
    var opened = 0
    var destinationAsked = 0
    var started = 0
    var stopped = 0
    val night = mutableStateOf(false)
    val map = SplitMap(
        fix, guide, MutableStateFlow(null), SketchMap,
        LocationAccess({ this.allowed }, { asked++ }, { started++; true }, { stopped++ }),
        nav, openMaps = { opened++ },
    )
    // Frames at 60 Hz as on a device: with Robolectric's default (every frame at once) an endless animation such as the route
    // spinner starves the recomposer and the screen stops following its state.
    private val controller = run {
        // Compose caches its main-thread dispatcher, and with it the Choreographer of the first test that drew, in a ThreadLocal;
        // Robolectric resets the Choreographer between tests, so a later screen would never get a frame. Forget the cached one.
        forgetComposeDispatcher()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        Robolectric.buildActivity(ComponentActivity::class.java).setup()
    }
    val activity: ComponentActivity get() = controller.get()

    init {
        activity.setContent { DesignCanvas(palette) { SplitScreen(map, media, night = night.value, askDestination = { destinationAsked++ }) { opened++ } } }
        idle()
    }

    fun idle(ms: Long = 50) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private val frame by lazy {
        val v = activity.window.decorView
        Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    }

    fun tap(x: Int, y: Int) {
        // Let the last state change reach the screen before touching it: frames, then a draw (which settles any pending layout,
        // so the touch is hit-tested against what is really on screen).
        idle(100)
        val v = activity.window.decorView
        v.draw(Canvas(frame))
        idle(50)
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat(), 0))
        idle(30)
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x.toFloat(), y.toFloat(), 0))
        idle(200)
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
     * Leaves nothing behind for the next test in this JVM: the pending frame is run, the choreographer is back to Robolectric's
     * defaults, and Compose's cached dispatcher (tied to this test's paused 16 ms clock) is forgotten, or later screens never recompose.
     */
    fun close() {
        controller.pause().stop().destroy()
        idle(100)
        ShadowChoreographer.setPaused(false)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1))
        shadowOf(Looper.getMainLooper()).idle()
        forgetComposeDispatcher()
    }

    companion object {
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
