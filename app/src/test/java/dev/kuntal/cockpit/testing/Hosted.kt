package dev.kuntal.cockpit.testing

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import dev.kuntal.cockpit.settings.screenText
import dev.kuntal.cockpit.settings.textNodes
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** One composable in a bare activity, with the driver's eyes and finger, and the activity's own coming and going. */
class Hosted(content: @Composable () -> Unit) {
    private val ctl = run {
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        ComposeMain.unstick()
        Robolectric.buildActivity(ComponentActivity::class.java).setup()
    }
    val activity: ComponentActivity get() = ctl.get()

    init { activity.setContent { content() }; idle() }

    fun idle(ms: Long = SETTLE_MS) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    fun texts(): List<String> = screenText(activity.window.decorView)
    fun node(text: String): SemanticsNode =
        textNodes(activity.window.decorView).lastOrNull { it.first == text }?.second ?: error("no \"$text\": ${texts()}")

    /** Real time passes too (a delay in a Compose effect waits on the real clock here) until [ok], at most [ms]. */
    fun waitReal(ms: Long, ok: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * NS_PER_MS
        while (!ok() && System.nanoTime() < end) { Thread.sleep(REAL_STEP_MS); idle(FRAME_MS) }
        return ok()
    }

    /** A finger on [text]. */
    fun tap(text: String) = press(text) { idle(TAP_MS) }

    /** The same, held down until it counts as a long press (which Compose times on the real clock). */
    fun hold(text: String) = press(text) { waitReal(HOLD_MS) { false } }

    /** A finger [below] px under the middle of [text]: on something with no words of its own to find. */
    fun tapUnder(text: String, below: Int) = press(text, below) { idle(TAP_MS) }

    private fun press(text: String, below: Int = 0, held: () -> Unit) {
        val c = node(text).boundsInRoot.center + Offset(0f, below.toFloat())
        val t = SystemClock.uptimeMillis()
        fun send(act: Int) = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, c.x, c.y, 0).let { activity.window.decorView.dispatchTouchEvent(it); it.recycle() }
        send(MotionEvent.ACTION_DOWN); held(); send(MotionEvent.ACTION_UP); idle()
    }

    fun leave() { ctl.pause().stop(); idle() }
    fun comeBack() { ctl.restart().start().resume(); idle() }
    fun finish() { ctl.pause().stop().destroy() }

    companion object {
        private const val HOLD_MS = 900L
        private const val TAP_MS = 50L
        private const val SETTLE_MS = 300L
        private const val FRAME_MS = 16L
        private const val REAL_STEP_MS = 20L
        private const val NS_PER_MS = 1_000_000L
    }
}
