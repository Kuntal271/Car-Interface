package dev.kuntal.cockpit.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/**
 * What the car-link service shows while it holds the process: the link is up, or it is still looking for the car. [Gps]: trips are
 * recorded by the GPS (Cockpit Lite, no car data). [Guiding]: nothing else is held, but our own map guides a route (night C25).
 */
enum class HubHold { None, Connected, Looking, Gps, Guiding }

/**
 * Our own map guides a route (or is finding one), for the process: set by the map while it runs, read by the hold without building
 * the map. Android gives an app behind another one no position unless a location service holds it (night C25).
 */
object RouteRunning {
    val on = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * When the process is held for the car (ADR-0008 part 3): while a real adapter (Bluetooth or Wi-Fi) is selected, and the link has
 * not been lost for good with no trip open. Never for the simulator: on the phone demo nothing is held, and the simulator's states
 * are not even watched (watching them would keep the simulator running).
 *
 * With the GPS as the source (Cockpit Lite) the hold is what lets a trip be recorded behind Maps: Android gives an app behind another
 * one no position without it, and only when it was taken while that app was on screen. So it is held while Cockpit is in front (it may
 * have no fix yet, in a basement) and while a trip is open, and [GPS_IDLE_MS] after both (a stop for petrol), then let go: a phone
 * put away must not keep its GPS on.
 */
object HubHolds {
    /** No answer from the adapter for this long (the car is parked, the ignition off) and no trip open: the process is let go. */
    const val LOST_FOR_GOOD_MS = 10 * 60_000L
    const val GPS_IDLE_MS = 10 * 60_000L

    /** Whether the hub reads [source] by itself under [hold]: an adapter always, the GPS only while something holds it. */
    fun reads(source: SourceKind, hold: HubHold): Boolean = source != SourceKind.Gps || hold != HubHold.None

    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(
        settings: Flow<Settings>, states: Flow<VehicleUiState>, tripOpen: Flow<Boolean>, lostForGoodMs: Long = LOST_FOR_GOOD_MS,
        /** Cockpit is on screen and may read the position; only the GPS asks. */
        inFront: Flow<Boolean> = flowOf(false),
        /**
         * Our own map guides a route ([RouteRunning]): held then with nothing else to hold, the simulator too, so the guidance keeps
         * its GPS behind another app. The one exception to "never for the simulator" (ADR-0008 part 3); let go when the route ends.
         */
        routed: Flow<Boolean> = flowOf(false),
    ): Flow<HubHold> = combine(car(settings, states, tripOpen, lostForGoodMs, inFront), routed.distinctUntilChanged()) { h, r ->
        if (r && h == HubHold.None) HubHold.Guiding else h
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun car(
        settings: Flow<Settings>, states: Flow<VehicleUiState>, tripOpen: Flow<Boolean>, lostForGoodMs: Long, inFront: Flow<Boolean>,
    ): Flow<HubHold> =
        settings.map { it.source }.distinctUntilChanged()
            .flatMapLatest { source ->
                when (source) {
                    SourceKind.Simulator -> flowOf(HubHold.None)
                    SourceKind.Gps -> gps(inFront, tripOpen)
                    else -> combine(links(states, lostForGoodMs), tripOpen) { link, open ->
                        when {
                            link == LinkNow.Up -> HubHold.Connected
                            link == LinkNow.Looking || open -> HubHold.Looking
                            else -> HubHold.None
                        }
                    }
                }
            }
            .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun gps(inFront: Flow<Boolean>, tripOpen: Flow<Boolean>): Flow<HubHold> = flow {
        var held = false
        emitAll(combine(inFront, tripOpen) { front, open -> front || open }.distinctUntilChanged().transformLatest { needed ->
            if (!needed && held) delay(GPS_IDLE_MS)
            held = needed
            emit(if (needed) HubHold.Gps else HubHold.None)
        })
    }

    private enum class LinkNow { Up, Looking, Gone }

    /** Up while connected; looking for [lostForGoodMs] after it went (or from the start); gone after that until it is up again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun links(states: Flow<VehicleUiState>, lostForGoodMs: Long): Flow<LinkNow> =
        states.map { it.link == Link.Connected }.distinctUntilChanged().transformLatest { up ->
            if (up) emit(LinkNow.Up)
            else { emit(LinkNow.Looking); delay(lostForGoodMs); emit(LinkNow.Gone) }
        }
}
