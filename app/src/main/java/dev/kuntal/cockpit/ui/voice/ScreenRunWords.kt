package dev.kuntal.cockpit.ui.voice

import dev.kuntal.cockpit.voice.core.ScreenRun

/** The words of the run: "Step 3 of 25", or "Stopping…" once the stop button was pressed and the loop has not ended yet. */
object ScreenRunWords {
    fun step(run: ScreenRun): String = "Step ${run.step} of ${run.maxSteps}"
    fun doing(run: ScreenRun, stopping: Boolean): String = when {
        stopping -> "Stopping\u2026"
        run.asking -> run.doing.ifBlank { "Waiting for your yes" }
        else -> run.doing
    }
    /** Under the doing line while she waits for a yes: how to answer. */
    const val ASK_HINT = "Say yes or no"
    const val STOP = "Stop"
}
