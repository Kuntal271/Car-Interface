package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample

/**
 * The 12 V battery as every screen shows it (night review C21): a dead alternator while driving left no mark anywhere, only one
 * spoken line, and none with "Car alerts" off. The limits are the spoken alerts' own ([CarAlerts]): under 11.8 V with the engine off
 * is low, under 12.6 V with it running is not charging, each held 30 s (a starter or a fan dips it for a moment). Not "Car alerts".
 */
enum class BatteryState(val word: String?) {
    Unknown(null), Ok(null), Low("Low"), NotCharging("Not charging");

    val warn: Boolean get() = this == Low || this == NotCharging

    companion object {
        /** [s] as it is now, without the hold: a reading alone. */
        fun of(volts: Double?, rpm: Double?): BatteryState {
            val v = volts?.takeIf { it.isFinite() && it in 0.0..CarAlerts.MAX_V } ?: return Unknown
            val running = (rpm?.takeIf { it.isFinite() } ?: 0.0) >= CarAlerts.ENGINE_RUNNING_RPM
            return when {
                running && v < CarAlerts.NOT_CHARGING_V -> NotCharging
                !running && v < OverlayRules.BATTERY_LOW_V -> Low
                else -> Ok
            }
        }
    }
}

/** [BatteryState.of] held [CarAlerts.HOLD_MS] on the samples' own clock before it warns. One per screen, main thread. */
class BatteryHold {
    private var seen: BatteryState = BatteryState.Unknown
    private var since = 0L

    fun of(s: VehicleSample?): BatteryState {
        val now = BatteryState.of(s?.batteryV, s?.rpm)
        val t = s?.tsMs ?: 0L
        if (now != seen) { seen = now; since = t }
        return if (now.warn && t - since < CarAlerts.HOLD_MS) BatteryState.Ok else now
    }
}
