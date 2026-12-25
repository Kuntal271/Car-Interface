package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import dev.kuntal.cockpit.settings.textNodes
import dev.kuntal.cockpit.testing.ComposeMain
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/** One composable in a window of its own, with frames 16 ms apart: what is written on it, in which ink, and what it draws. */
internal class Page(content: @Composable () -> Unit) {
    val activity = run {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        ComposeMain.unstick()
        Robolectric.buildActivity(ComponentActivity::class.java).setup()
    }
    val root: View get() = activity.get().window.decorView

    init { activity.get().setContent { content() }; frames() }

    fun frames(n: Int = 10) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(FRAME_MS, TimeUnit.MILLISECONDS) }

    /** The real clock too: a delay inside a composition waits on it in this runtime. */
    fun real(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { Thread.sleep(FRAME_MS); frames(1) } }

    /** Draws it, onto nothing: without a real display that is what lays out a text that changed, and one not laid out says it is not cut. */
    private fun lay() = root.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))

    fun texts(): List<String> = textNodes(root).map { it.first }
    fun node(text: String): SemanticsNode {
        lay()
        return textNodes(root).lastOrNull { it.first == text }?.second ?: error("no \"$text\" on screen: ${texts()}")
    }
    fun ink(text: String): Color = laid(node(text)).layoutInput.style.color
    fun laid(n: SemanticsNode): TextLayoutResult = mutableListOf<TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }
        .firstOrNull() ?: error("not laid out: ${n.config}")

    /** Whether [text] is not all there: an ellipsis, or a line wider than its box (a text that may wrap says it overflows when it only could be wider). */
    fun cut(text: String): Boolean = laid(node(text)).let { t ->
        t.didOverflowHeight || (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 1 }
    }

    fun picture(): Bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
    fun close() { activity.pause().stop().destroy(); frames(2) }

    private companion object { const val FRAME_MS = 16L }
}
