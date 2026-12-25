package dev.kuntal.cockpit.lifecycle

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit

/**
 * The real MainActivity as a driver meets it, for the shell's everyday journeys (ShellDailyTest). Unlike MonkeyHarness it keeps
 * the activity's lifecycle in the test's hands: stopped behind another app, brought back, destroyed while stopped, rebuilt from
 * its saved state. What the driver sees is read back from the shell's own seams (DebugHooks.shown / notice), the semantics tree
 * (the words on screen) and the pixels.
 */
class ShellRig(private val launch: Intent, saved: Bundle? = null) {
    val app: Application = ApplicationProvider.getApplicationContext()
    private val main = shadowOf(Looper.getMainLooper())
    var c: ActivityController<MainActivity> = build(saved)
        private set
    val activity: MainActivity get() = c.get()
    val meg get() = Meg.get(app)

    private fun build(saved: Bundle?, then: Intent? = null): ActivityController<MainActivity> {
        ComposeMain.unstick()                     // an earlier test may have left Compose's main dispatcher asleep
        val b = Robolectric.buildActivity(MainActivity::class.java, Intent(launch))
        // the first frames only: tests look at what the driver sees from the very start (the splash, the permission prompt)
        return when {
            saved != null && then != null ->
                b.create(saved).start().restoreInstanceState(saved).postCreate(saved).newIntent(then).resume().visible().topActivityResumed(true)
            saved != null -> b.setup(saved)
            else -> b.setup()
        }
    }

    /** Virtual time passes, then one frame is drawn (the test runtime draws nothing unless asked). */
    fun idle(ms: Long = FRAME_MS) {
        main.idleFor(ms, TimeUnit.MILLISECONDS)
        draw()
    }

    /**
     * Real time passes too, frame by frame, until [done] (or [realMs] of real time): Compose's delay() and Meg's planning thread
     * run on real time in this runtime, the looper on virtual time.
     */
    fun until(realMs: Long = WAIT_REAL_MS, done: () -> Boolean): Boolean {
        val end = System.nanoTime() + realMs * NS_PER_MS
        while (System.nanoTime() < end) {
            if (done()) return true
            Thread.sleep(REAL_STEP_MS); idle()
        }
        return done()
    }

    /** Real time passes while frames are drawn. */
    fun pump(realMs: Long) { until(realMs) { false } }

    fun vm(): CockpitViewModel = ViewModelProvider(activity)[CockpitViewModel::class.java]

    // ---------------------------------------------------------------- lifecycle as Android drives it

    /** Another app comes in front: paused, then stopped (the activity, its composition and Meg's host stay). */
    fun toBackground() { c.pause().stop(); idle() }

    /** Back in front the way Android brings a singleTask launcher back: restart and start, the new intent, then resume. */
    fun toFront(intent: Intent? = null) {
        c.restart()
        if (intent != null) c.newIntent(intent)
        c.resume()
        idle(SETTLE_MS)
    }

    /** The HOME key from another app: the launcher's intent with CATEGORY_HOME. */
    fun homeIntent(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    /** The HOME key while the cockpit is in front (singleTask: onNewIntent on the running activity). */
    fun homeKey() { c.newIntent(homeIntent()); idle(SETTLE_MS) }

    /**
     * A rotation (or any change the manifest's configChanges lists: night mode, font size, locale): the activity handles it itself
     * and is not rebuilt, so only the window's configuration changes.
     */
    fun rotate(qualifiers: String = "+port") {
        org.robolectric.RuntimeEnvironment.setQualifiers(qualifiers)
        c.configurationChange()
        idle(SETTLE_MS)
    }

    /**
     * Destroyed while stopped and not finishing (memory pressure, "don't keep activities"): its state saved, a new one built from it.
     * The ViewModel goes with the old activity; the process (CockpitCore, Meg, the settings) stays. [then]: the intent that brought it
     * back (singleTask), which arrives before the new window shows and so before anything is composed.
     */
    fun destroyAndRestore(then: Intent? = null): ShellRig {
        val b = Bundle()
        c.pause().stop(); c.saveInstanceState(b); c.destroy()
        idle()
        c = build(b, then)
        idle(SETTLE_MS)
        // (the first frame is drawn by idle above)
        return this
    }

    fun finish() { runCatching { if (!activity.isDestroyed) c.pause().stop().destroy() }; main.idleFor(FRAME_MS, TimeUnit.MILLISECONDS) }

    // ---------------------------------------------------------------- input

    fun key(code: Int) {
        val t = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        activity.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        idle(SETTLE_MS)
    }

    /** A tap at a design point (the head-unit window is the 1280x800 canvas: design = pixels). */
    fun tap(x: Float, y: Float) {
        val root = activity.window.decorView
        val down = SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0))
        idle(TAP_MS)
        root.dispatchTouchEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
        idle(SETTLE_MS)
    }

    // ---------------------------------------------------------------- what the driver sees and hears

    val shown: String get() = DebugHooks.shown
    val notice: String? get() = DebugHooks.notice

    /** Every text on screen, as the semantics tree has it. */
    fun texts(): List<String> {
        val root = composeView(activity.window.decorView) as? RootForTest ?: return emptyList()
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    fun onScreen(words: String) = texts().any { words in it }

    /** Meg hears [words] (the whole chain: grammar, planner, effects, the shell's host); returns what she says, or "" if nothing. */
    fun say(words: String): String {
        meg.inject(words)
        until { meg.ui.value !is MegUi.Working }
        idle(SETTLE_MS)
        return when (val u = meg.ui.value) {
            is MegUi.Speaking -> u.says
            is MegUi.Asking -> u.says
            else -> ""
        }
    }

    /** The average luminance (0..255) of a design rectangle, sampled every 4 px. */
    fun luminance(x0: Int, y0: Int, x1: Int, y1: Int): Double {
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        var sum = 0.0; var n = 0
        for (y in y0 until y1 step LUMA_STEP) for (x in x0 until x1 step LUMA_STEP) {
            val p = b.getPixel(x, y)
            sum += LUMA_R * (p shr 16 and 0xff) + LUMA_G * (p shr 8 and 0xff) + LUMA_B * (p and 0xff); n++
        }
        b.recycle()
        return sum / n
    }

    private val tiny = Bitmap.createBitmap(TINY_W, TINY_H, Bitmap.Config.ARGB_8888)
    private fun draw() {
        val v = c.get().takeIf { !it.isDestroyed }?.window?.decorView ?: return
        if (v.width <= 0 || v.height <= 0) return
        val k = TINY_W.toFloat() / v.width
        v.draw(Canvas(tiny).apply { scale(k, k) })
    }

    init { idle() }                               // the first frame: the shell writes what it shows once it has composed (after [tiny])

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    companion object {
        const val FRAME_MS = 16L
        const val TAP_MS = 60L
        const val SETTLE_MS = 400L
        const val WAIT_REAL_MS = 8_000L
        const val REAL_STEP_MS = 10L
        const val NS_PER_MS = 1_000_000L
        const val TINY_W = 64
        const val TINY_H = 40
        const val LUMA_STEP = 4
        const val LUMA_R = 0.2126
        const val LUMA_G = 0.7152
        const val LUMA_B = 0.0722

        fun launchIntent(app: Application, screen: String? = null, noBoot: Boolean = false): Intent =
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).apply {
                if (screen != null) putExtra("screen", screen)
                if (noBoot) putExtra("noboot", true)
            }
    }
}
