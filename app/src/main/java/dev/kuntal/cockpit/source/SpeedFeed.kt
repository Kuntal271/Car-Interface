package dev.kuntal.cockpit.source

import android.os.SystemClock
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.SpeedPick
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.MonotonicClock

/**
 * The car's speed for screen control's "parked only" ([SpeedPick]): the OBD adapter's (its samples are stamped on [MonotonicClock]),
 * the GPS's from [LocationFeed] (stamped on the elapsed-realtime clock), or the simulator's. Any thread.
 */
object SpeedFeed {
    fun read(
        s: VehicleUiState,
        gps: LocationFeed?,
        monoMs: Long = MonotonicClock(),
        elapsedNanos: Long = SystemClock.elapsedRealtimeNanos(),
    ): SpeedRead {
        val car = s.sample?.takeIf { s.link == Link.Connected }
        val fix = gps?.gpsSpeed(elapsedNanos)
        val sim = s.sample?.takeIf { s.link == Link.Simulated }?.speedKmh
        return SpeedPick.pick(car?.speedKmh, car?.let { monoMs - it.tsMs }, fix?.first, fix?.second, sim)
    }
}
