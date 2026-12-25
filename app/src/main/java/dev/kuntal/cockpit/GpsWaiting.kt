package dev.kuntal.cockpit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.LocationFeed

/** What keeps the GPS from giving a speed (Cockpit Lite). */
internal fun gpsWait(ctx: Context): GpsWait = LocationFeed.of(ctx).let {
    when {
        !it.allowed -> GpsWait.NotAllowed
        !it.enabled -> GpsWait.SwitchedOff
        !it.precise -> GpsWait.Approximate                   // no speed comes from that, however clear the sky
        else -> GpsWait.Searching
    }
}

/**
 * Tells the core when Cockpit is on screen and when it is left, for the GPS hold (HubHolds). On resume, not only on start: Android's
 * question about the location is answered over this screen, without leaving it; a GPS already running takes up the answer.
 */
@Composable
internal fun FollowFront() {
    val ctx = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { CockpitCore.current()?.front(true); LocationFeed.of(ctx).refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { CockpitCore.current()?.front(false) }
}

/** [gpsWait], read again each time the driver comes back (from Android's question or its settings) and when the GPS comes or goes. */
@Composable
internal fun rememberGpsWait(state: State<VehicleUiState>): GpsWait {
    val ctx = LocalContext.current
    var wait by remember { mutableStateOf(gpsWait(ctx)) }
    val link by remember(state) { derivedStateOf { state.value.link } }
    LaunchedEffect(link) { wait = gpsWait(ctx) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { wait = gpsWait(ctx) }
    return wait
}
