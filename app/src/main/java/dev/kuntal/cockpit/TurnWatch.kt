package dev.kuntal.cockpit

import android.app.Application
import android.content.Context
import android.os.SystemClock
import dev.kuntal.cockpit.data.TurnHold
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.SpeedFeed
import dev.kuntal.cockpit.source.TurnNear

/**
 * The turn check with the car's speed (qa-drive 52): a turn near by distance ([TurnNear]) holds a line only while the car moves,
 * by the best speed there is (the adapter's, else the GPS's: Lite too), and at most a minute ([TurnHold]). Main thread.
 */
object TurnWatch {
    /** The best speed now, km/h; null when none is known. */
    fun speedKmh(ctx: Context): Double? {
        val app = ctx.applicationContext as? Application ?: return null
        val s = CockpitCore.get(app).hub.states.replayCache.lastOrNull() ?: VehicleUiState()
        return SpeedFeed.read(s, LocationFeed.of(app)).kmh
    }

    /** Whether [hold]'s caller holds its line now. */
    fun holds(ctx: Context, hold: TurnHold, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
        hold.holds(nowMs, TurnNear.now(ctx), speedKmh(ctx))
}
