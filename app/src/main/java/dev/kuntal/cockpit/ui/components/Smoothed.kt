package dev.kuntal.cockpit.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.Smoother
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.flow.first

/**
 * A value that glides to [target] with exponential smoothing, one step per display frame (every second frame in Light mode).
 * The loop only runs while the value is moving; when it has settled nothing is scheduled, so an idle dashboard costs no frames.
 * [settle]: how close to [target], in its own unit, nobody can see the difference ([settleRpm] for a dial).
 */
@Composable
fun smoothed(tauSec: Float = 0.07f, settle: Float = Smoother.SETTLE, target: () -> Float): State<Float> {
    val read by rememberUpdatedState(target)
    val reduced = LocalSettings.current.motion == MotionMode.Reduced
    val out = remember { mutableFloatStateOf(target()) }
    val snapped = remember { derivedStateOf { read() } }
    LaunchedEffect(reduced, settle) {
        if (reduced) return@LaunchedEffect                       // reduced motion: no gliding, readers follow the reading directly
        // One loop for the life of the screen; it reads the newest reading every frame (see Smoother.glide). Light mode glides on
        // every second frame only: the skipped frame writes no state, so nothing is invalidated and it draws nothing.
        Smoother.glide(
            goal = { read() }, value = { out.floatValue }, set = { out.floatValue = it }, tauSec = tauSec,
            frame = { withFrameNanos { it } },
            awaitMove = { snapshotFlow { read() }.first { !Smoother.settled(out.floatValue, it, settle) } },
            light = { Perf.mode.value == PerfMode.Light },
            settle = settle,
        )
    }
    return if (reduced) snapped else out
}

/** The revs that are not worth a frame on a dial of [maxRpm] over 270 degrees: a tenth of a degree, half a pixel at the needle's tip. */
fun settleRpm(maxRpm: Int): Float = maxRpm / 2700f
