package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.kuntal.cockpit.ui.theme.LocalPalette

/**
 * A plain bar that moves in [n] steps. [litCount] and [litFrom] are read in the draw phase only, so a value
 * change repaints this one canvas and does not recompose anything. The rest of the track is the palette's [dev.kuntal.cockpit.ui.theme.Palette.unlit].
 * For a bar with a zero point (boost), [litFrom] is the first lit index and [vacuumTo] the last vacuum index.
 */
@Composable
fun SegBar(
    n: Int, height: Dp, modifier: Modifier = Modifier,
    litCount: () -> Int,
    litFrom: () -> Int = { 0 },
    vacuumFrom: () -> Int = { 0 },
    vacuumCount: () -> Int = { 0 },
    litColor: Color = LocalPalette.current.cyan,
    vacuumColor: Color = LocalPalette.current.dim,
) {
    val unlit = LocalPalette.current.unlit
    val shape = LocalPalette.current.skin?.shape
    val brush = remember { androidx.compose.ui.graphics.Path() }
    // The four readers are folded into ONE packed Int that the draw lambda reads: a telemetry sample that leaves every segment
    // unchanged (most of them, once the car is cruising) then invalidates nothing, instead of re-recording the canvas at 20 Hz.
    val lc = rememberUpdatedState(litCount); val lf = rememberUpdatedState(litFrom)
    val vf = rememberUpdatedState(vacuumFrom); val vc = rememberUpdatedState(vacuumCount)
    val packed = remember { derivedStateOf { pack(lf.value(), lc.value(), vf.value(), vc.value()) } }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val k = packed.value
        val step = size.width / n
        fun part(c: Color, from: Int, count: Int) {
            val a = from.coerceAtMost(n) * step
            val b = (from + count).coerceAtMost(n) * step
            if (b <= a) return
            if (shape != null) with(shape) { bar(brush, c, a, b, lit = c != unlit) } else drawRect(c, Offset(a, 0f), Size(b - a, size.height))
        }
        part(unlit, 0, n)
        part(vacuumColor, (k shr 16) and 0xFF, (k shr 24) and 0xFF)
        part(litColor, k and 0xFF, (k shr 8) and 0xFF)
    }
}

private fun pack(from: Int, lit: Int, vFrom: Int, vCount: Int): Int =
    from.coerceIn(0, 255) or (lit.coerceIn(0, 255) shl 8) or (vFrom.coerceIn(0, 255) shl 16) or (vCount.coerceIn(0, 255) shl 24)
