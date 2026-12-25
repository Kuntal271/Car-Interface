package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.kuntal.cockpit.data.SpeedPick
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The car's speed, large, at the bottom left of the map (team maps' item 3): the adapter's, else the GPS's ([SpeedPick.onMap]), in the
 * driver's unit; a dash once no reading is fresh. Above the trip bar and the Google Maps button, clear of the attribution. Read
 * again on every new GPS fix and every [SPEED_TICK_MS] (an adapter's reading, and a reading going stale), and only this badge
 * recomposes for it.
 */
@Composable
internal fun SpeedBadge(m: SplitMap, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val unit = LocalSettings.current.speedUnit
    val fixes by m.speedChanges.collectAsStateWithLifecycle()
    val tick by rememberElapsed()
    val kmh = remember(fixes, tick) { SpeedPick.onMap(m.speed()) }
    val shown = kmh?.let { Units.speed(it, unit).roundToInt().toString() } ?: "–"
    val label = Units.label(unit)
    Box(
        modifier.at(SPEED_X, SPEED_Y).size(SPEED_W.dp, SPEED_H.dp).card()
            .semantics { contentDescription = if (kmh == null) "Speed unknown" else "Speed $shown $label" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(shown, 44, 46, if (kmh == null) p.dim else p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, tnum = true)
            Txt(label, SPEED_UNIT_SP, SPEED_UNIT_SP + 2, p.dim)          // 20 sp: no word on the map under the 18 sp floor (night M13)
        }
    }
}

/**
 * The elapsed-realtime clock, moving on every [stepMs], for what changes with time alone (a reading going stale). Counted on the main
 * thread's own handler, so it follows the device's clock (and a test's). It rests while the screen is behind another app, and is read
 * again at once when it is back.
 */
@Composable
internal fun rememberElapsed(stepMs: Long = SPEED_TICK_MS): State<Long> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(stepMs, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main) {
                while (true) { now.longValue = SystemClock.elapsedRealtime(); delay(stepMs) }
            }
        }
    }
    return now
}

private const val SPEED_TICK_MS = 1_000L
internal const val SPEED_X = 16
internal const val SPEED_W = 112
internal const val SPEED_UNIT_SP = 20
internal const val SPEED_H = 96
/** Above the bottom row (the trip bar, the Google Maps button, the zoom buttons) with a 16 px gap. */
internal const val SPEED_Y = H - 48 - BTN - 4 - 16 - SPEED_H
