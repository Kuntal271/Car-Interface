package dev.kuntal.cockpit

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.TurnLine
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.source.OpenMaps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

// The route at a glance on the screens that are not the map: the next turn in the status bar and Home's Maps tile.

/** The next turn for the status bar ([TurnLine]): Google's while it guides, else our map's; null on Maps itself or with no route. */
@Composable
internal fun rememberTurnLine(ctx: Context, shown: Boolean, miles: Boolean): State<TurnLine?> {
    val built by OpenMaps.built.collectAsStateWithLifecycle()
    val nav = remember(built) { OpenMaps.running(ctx)?.nav?.state ?: MutableStateFlow<NavState>(NavState.Idle) }.collectAsStateWithLifecycle()
    val guide = NavWatch.guide.collectAsStateWithLifecycle()
    val lost = rememberGpsLost(ctx, nav, shown)
    return remember(shown, miles) { derivedStateOf { if (shown) TurnLine.of(nav.value, guide.value, miles, lost.value) else null } }
}

/** Home's Maps tile while a route runs ([HomeContent.routeTile]); it changes with what the tile says, not with every GPS fix. */
@Composable
internal fun rememberRouteTile(ctx: Context): State<Shortcut?> {
    val built by OpenMaps.built.collectAsStateWithLifecycle()      // a map built after Home showed (Meg's route) is read too
    val nav = remember(built) { OpenMaps.running(ctx)?.nav?.state ?: MutableStateFlow<NavState>(NavState.Idle) }.collectAsStateWithLifecycle()
    val guide = NavWatch.guide.collectAsStateWithLifecycle()
    val lost = rememberGpsLost(ctx, nav, shown = true)
    val shown = remember(built) { MinuteTime { s -> OpenMaps.running(ctx)?.nav?.arrival?.shown(s, System.currentTimeMillis()) ?: s } }
    return remember(shown) { derivedStateOf { HomeContent.routeTile(nav.value, guide.value, lost.value, shown::of) } }
}

/**
 * The time left as the map shows it, worked out again only when the router's own minute changes, as the map's trip bar does: it goes
 * through every drive kept, and this is asked at every fix. Main thread.
 */
internal class MinuteTime(private val shown: (Double) -> Double) {
    private var minute = Int.MIN_VALUE
    private var last = 0.0

    fun of(routerS: Double): Double {
        val m = (routerS / SECONDS_PER_MIN).toInt()
        if (m != minute) { last = shown(routerS); minute = m }
        return last
    }

    private companion object { const val SECONDS_PER_MIN = 60.0 }
}

/**
 * Our own route is guided but no fix has come for a while (a tunnel): the last distance is old, as the map's own note says. Nothing
 * changes by itself then, so it is looked at every second or so, only while guiding and [shown].
 */
@Composable
private fun rememberGpsLost(ctx: Context, nav: State<NavState>, shown: Boolean): State<Boolean> {
    val guiding by remember(nav) { derivedStateOf { nav.value is NavState.Guiding } }
    val lost = remember { mutableStateOf(false) }
    LaunchedEffect(guiding, shown) {
        lost.value = false
        while (guiding && shown) {
            lost.value = OpenMaps.running(ctx)?.gps?.fix?.value?.stale(SystemClock.elapsedRealtime()) == true
            delay(LOST_CHECK_MS)
        }
    }
    return lost
}

private const val LOST_CHECK_MS = 1_500L
