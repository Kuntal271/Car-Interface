package dev.kuntal.cockpit.testing

import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Compose runs every composition on the main thread, its effects and its frame clock on one dispatcher per process,
 * AndroidUiDispatcher.Main, made by the first Compose test in the JVM (its ThreadLocal is only for other threads: on the main thread
 * Compose always hands out Main). The dispatcher keeps its own queue and wakes itself with one main-looper message and one
 * Choreographer frame, and sets a flag until each has run. Robolectric empties the main looper between tests, so when a test ends
 * with work still queued there (an endless animation always has some) the wake-up messages are gone and the flags stay set: in every
 * later test nothing queued there runs again. No effect starts, no frame reaches a withFrameNanos, no state change recomposes, and
 * the snapshot manager that announces state writes is stuck behind them too. Call [unstick] before a Compose test hosts anything.
 */
object ComposeMain {
    private val type = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher")

    /** Wakes the dispatcher again if an earlier test left it waiting for a message that was thrown away. Its queued work then runs on the next idle. */
    fun unstick() {
        val main = type.getDeclaredField("Main\$delegate").apply { isAccessible = true }.get(null) as Lazy<*>
        if (!main.isInitialized()) return                       // the first Compose test in this JVM: nothing to undo
        val dispatcher = (main.value as CoroutineContext)[ContinuationInterceptor] as CoroutineDispatcher
        synchronized(field("lock").get(dispatcher)) {
            field("scheduledTrampolineDispatch").setBoolean(dispatcher, false)
            field("scheduledFrameDispatch").setBoolean(dispatcher, false)
        }
        // With the flags clear, one dispatch posts a fresh message and frame callback, which run everything still queued.
        dispatcher.dispatch(EmptyCoroutineContext) {}
    }

    private fun field(name: String) = type.getDeclaredField(name).apply { isAccessible = true }
}
