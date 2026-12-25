package dev.kuntal.cockpit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.SpeedFeed

/**
 * The GPS for screen control's "parked only" (team maps): without an OBD adapter the car's speed is the GPS's, so the GPS is held
 * for as long as screen control is on and set to parked only. Held for the whole setting rather than only during a run, so the first
 * check of a run already sees a fix (a cold GPS takes seconds to find one, and a run checks at once). Not held otherwise: nothing
 * else in screen control reads the speed. With location not allowed the hold does nothing and the speed is the adapter's or none.
 * Also gives the Settings page the speed as it is read now ([SpeedNow]). Returns the feed the speed is read from.
 */
@Composable
internal fun rememberScreenSpeedGps(ctx: Context, live: State<VehicleUiState>, parkedOnly: Boolean, typing: Boolean = false): LocationFeed {
    val feed = remember(ctx) { LocationFeed.of(ctx) }
    // a search field on screen (Media, Apps) needs the speed to lock above 10 km/h: the GPS is held while it is there (night round M12)
    // only while Cockpit is on the screen: behind another app there is no field to lock, and the GPS would run for nothing
    LifecycleStartEffect(feed, typing) {
        if (typing) feed.hold(TYPING)
        onStopOrDispose { feed.release(TYPING) }
    }
    DisposableEffect(feed, parkedOnly) {
        if (parkedOnly) feed.hold(HOLDER)
        onDispose { feed.release(HOLDER) }
    }
    // Location allowed while the setting was already on (in Android's Settings, or by the map's own ask): the GPS starts when the
    // driver comes back to Cockpit. This hold is never released on leaving: runs happen while other apps are in front.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (parkedOnly) feed.hold(HOLDER) }
    LaunchedEffect(feed) { feed.fix.collect { SpeedNow.changed() } }
    DisposableEffect(feed, live) {
        SpeedNow.read = { SpeedFeed.read(live.value, feed) }
        onDispose { SpeedNow.read = { SpeedRead(null, SpeedSource.NONE) } }
    }
    return feed
}

/** Screen control is on and set to parked only: the only time its speed is read, so the only time the GPS is held for it. */
internal fun dev.kuntal.cockpit.data.Settings.screenSpeedGpsWanted(): Boolean = screenControl && !screenWhileMoving

private const val HOLDER = "screen-speed"

private const val TYPING = "typing"
