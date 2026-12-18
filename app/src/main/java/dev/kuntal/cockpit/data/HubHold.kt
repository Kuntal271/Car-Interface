package dev.kuntal.cockpit.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/** What the car-link service shows while it holds the process: the link is up, or it is still looking for the car. */
enum class HubHold { None, Connected, Looking }

/**
 * When the process is held for the car (ADR-0008 part 3): while a real adapter (Bluetooth or Wi-Fi) is selected, and the link has
 * not been lost for good with no trip open. Never for the simulator: on the phone demo nothing is held, and the simulator's states
 * are not even watched (watching them would keep the simulator running).
 */
object HubHolds {
    /** No answer from the adapter for this long (the car is parked, the ignition off) and no trip open: the process is let go. */
    const val LOST_FOR_GOOD_MS = 10 * 60_000L

    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(settings: Flow<Settings>, states: Flow<VehicleUiState>, tripOpen: Flow<Boolean>, lostForGoodMs: Long = LOST_FOR_GOOD_MS): Flow<HubHold> =
        settings.map { it.source != SourceKind.Simulator }.distinctUntilChanged()
            .flatMapLatest { real ->
                if (!real) flowOf(HubHold.None)
                else combine(links(states, lostForGoodMs), tripOpen) { link, open ->
                    when {
                        link == LinkNow.Up -> HubHold.Connected
                        link == LinkNow.Looking || open -> HubHold.Looking
                        else -> HubHold.None
                    }
                }
            }
            .distinctUntilChanged()

    private enum class LinkNow { Up, Looking, Gone }

    /** Up while connected; looking for [lostForGoodMs] after it went (or from the start); gone after that until it is up again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun links(states: Flow<VehicleUiState>, lostForGoodMs: Long): Flow<LinkNow> =
        states.map { it.link == Link.Connected }.distinctUntilChanged().transformLatest { up ->
            if (up) emit(LinkNow.Up)
            else { emit(LinkNow.Looking); delay(lostForGoodMs); emit(LinkNow.Gone) }
        }
}
