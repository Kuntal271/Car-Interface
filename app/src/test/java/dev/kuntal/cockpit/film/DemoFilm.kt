package dev.kuntal.cockpit.film

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * Renders the demo drive as a video without a device: the real MainActivity, fed the scripted drive (tools/demo-video/make_drive.py)
 * through the replay hook, with Meg's lines injected as if heard. Time is virtual: each frame advances the main looper by exactly
 * 1/[FPS] s, so the result is smooth however slow the machine is. Frames stream into ffmpeg; captions are added by
 * tools/demo-video/film.sh. Skipped unless `-PdemoFilm=<out.mp4>` is given, so CI never runs it.
 *
 * What it is not: a device recording. Other apps (YouTube Music, Maps, the dialer) do not exist here, so handing off to them shows
 * nothing, and Meg's voice is silent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DemoFilm {
    private val out = System.getProperty("demoFilm").orEmpty()

    @Test fun render() {
        assumeTrue("pass -PdemoFilm=<out.mp4> to render", out.isNotEmpty())
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        // Real animation timing: the test runtime defaults to animations off and frames with no spacing, which turns Meg's
        // infinite animations into a busy loop.
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(FRAME_INTERVAL_MS))
        if (System.getProperty("demoFilm.trace") != null) traceClock()
        File(app.filesDir, "sessions").mkdirs()
        File(System.getProperty("demoFilm.csv") ?: CSV).copyTo(File(app.filesDir, "sessions/$CSV_NAME"), overwrite = true)

        val intent = Intent(app, MainActivity::class.java).putExtra("replay", CSV_NAME).putExtra("noboot", true)
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        dev.kuntal.cockpit.testing.FreshViewModels.reset()   // and no ViewModel built on an earlier test's Application
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        val activity = controller.get()
        val root = activity.window.decorView

        val ffmpeg = ProcessBuilder("ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${W}x$H", "-r", "$FPS",
            "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p", out)
            .redirectErrorStream(true).redirectOutput(File("$out.ffmpeg.log")).start()
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val buf = ByteBuffer.allocate(W * H * 4)
        val log = File("$out.events.tsv").printWriter()
        val events = TIMELINE.toMutableList()

        val frames = TOTAL_S * FPS
        for (f in 0 until frames) {
            val t = f.toDouble() / FPS
            while (events.isNotEmpty() && events.first().first <= t) {
                val (at, kind, what) = events.removeAt(0)
                log.println("$at\t$kind\t$what"); log.flush()
                when (kind) {
                    "say" -> Meg.get(app).inject(what)
                    "home" -> controller.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                    "tap" -> what.split(',').map { it.trim().toFloat() }.let { (x, y) -> tap(root, x, y) }
                }
            }
            val r0 = System.nanoTime(); val v0 = SystemClock.uptimeMillis()
            shadowOf(Looper.getMainLooper()).idleFor(FRAME_MS, TimeUnit.MILLISECONDS)
            val idleMs = (System.nanoTime() - r0) / 1_000_000
            if (idleMs > SLOW_MS || SystemClock.uptimeMillis() - v0 > FRAME_MS * 2) println("film: frame $f idle took $idleMs ms real, virtual +${SystemClock.uptimeMillis() - v0} ms")
            bitmap.eraseColor(0)
            root.draw(Canvas(bitmap))
            buf.clear(); bitmap.copyPixelsToBuffer(buf)
            ffmpeg.outputStream.write(buf.array())
            if (f % (FPS * 10) == 0) println("film: ${f / FPS} s of $TOTAL_S")
        }
        ffmpeg.outputStream.close()
        ffmpeg.waitFor()
        log.close()
        controller.pause().stop().destroy()
    }

    private var lastClock = 0L
    private val seen = HashSet<String>()
    private fun traceClock() {
        val cls = Class.forName("org.robolectric.shadows.ShadowPausedSystemClock\$Listener")
        val l = java.lang.reflect.Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
            if (m.name == "onClockAdvanced") {
                val now = SystemClock.uptimeMillis()
                val st = Thread.currentThread().stackTrace.drop(2).take(60).joinToString("\n") { "film:   at $it" }
                val key = st.lines().filter { "robolectric" !in it && "reflect" !in it && "Proxy" !in it }.take(12).joinToString("\n")
                if (lastClock != 0L && now - lastClock in 1..200 && seen.add(key) && seen.size < 12) println("film: clock +${now - lastClock}\n$st")
                lastClock = now
            }
            null
        }
        val add = Class.forName("org.robolectric.shadows.ShadowPausedSystemClock").getDeclaredMethod("addListener", cls)
        add.isAccessible = true
        add.invoke(null, l)
    }

    private fun tap(root: android.view.View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0))
        shadowOf(Looper.getMainLooper()).idleFor(TAP_MS, TimeUnit.MILLISECONDS)
        root.dispatchTouchEvent(MotionEvent.obtain(now, now + TAP_MS, MotionEvent.ACTION_UP, x, y, 0))
    }

    private companion object {
        const val W = 1280
        const val H = 800
        const val FPS = 15
        const val FRAME_MS = 1000L / FPS
        const val TAP_MS = 60L
        const val SLOW_MS = 500L
        const val FRAME_INTERVAL_MS = 16L
        const val CSV_NAME = "000001-session-demo.csv"
        val CSV: String = System.getProperty("user.dir") + "/../tools/demo-video/drive.csv"
        val TOTAL_S = (System.getProperty("demoFilm.seconds") ?: "236").toInt()
        /** Same story as tools/demo-video/record_demo.py, minus the parts that need other apps on a device. */
        val TIMELINE = listOf(
            Triple(4.0, "say", "Hey Meg, open the drive screen"),
            Triple(18.0, "say", "volume ten"),
            Triple(30.0, "say", "open the media screen"),
            Triple(40.0, "say", "next song"),
            Triple(50.0, "say", "like this song"),
            Triple(60.0, "say", "forward 30 seconds"),
            Triple(70.0, "say", "shuffle karo"),
            Triple(82.0, "say", "open the drive screen"),
            Triple(130.0, "tap", "560,645"),
            Triple(146.0, "say", "find a petrol pump"),
            Triple(166.0, "say", "open the car screen"),
            Triple(186.0, "say", "agla gaana"),
            Triple(198.0, "home", ""),
            Triple(204.0, "say", "mute"),
            Triple(214.0, "say", "unmute"),
            Triple(224.0, "tap", "225,720"),
        )
    }
}
