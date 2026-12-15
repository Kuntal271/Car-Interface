package dev.kuntal.cockpit.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Bumps whenever a trip, fill-up or service record is written, by anyone: Meg by voice, a tap, or the trip recorder in the vehicle
 * hub. The screens that list them re-read on it. They kept their own counters, so "filled 30 litres" said with Trips open was
 * "Logged" by Meg and missing from the fuel log on screen until Trips was left and opened again.
 */
object StoreChanges {
    private val count = MutableStateFlow(0)
    val changes: StateFlow<Int> = count
    fun bump() { count.value = count.value + 1 }
}
