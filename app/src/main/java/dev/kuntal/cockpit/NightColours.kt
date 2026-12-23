package dev.kuntal.cockpit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.DayNight
import dev.kuntal.cockpit.data.Headlights
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NightPlace
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Place
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Whether the night colours are on, and the quick panel's Night tile (Meg's "night mode" too). Over an automatic look (Sunset, Lights)
 * the tile flips the colours until that look changes by itself, and leaves the setting alone: one tap at night must not keep the next
 * night in day colours. [flipped] is saved as "look:automatic value".
 *
 * [now] works the answer out when asked, from the stored settings: behind another app nothing recomposes, and a value kept from the
 * last composition told Meg "already on" about colours that were off.
 */
internal class NightColours(
    private val settings: SettingsStore,
    private val headlights: () -> Headlights?,
    private val flipped: MutableState<String?>,
    private val say: (String) -> Unit,
    /** The car's last known position, read without starting the GPS; null without the location permission (then the time zone). */
    private val position: () -> LatLon? = { null },
) {
    val shown: MutableState<Boolean> = mutableStateOf(now())

    private val look get() = settings.flow.value.nightLook
    private fun auto(): Boolean {
        val use = if (DebugHooks.snapshot && look != NightLook.Always) NightLook.Never else look
        val zone = ZoneId.systemDefault()
        val t = ZonedDateTime.now(zone)
        val known = position().also { NightPlace.known = it }
        return DayNight.night(use, headlights(), t, Place.of(known, zone, t))
    }
    private fun key(auto: Boolean) = "$look:$auto"

    fun now(): Boolean = auto().let { if (flipped.value == key(it)) !it else it }

    fun toggle() {
        val night = now()
        when (look) {
            NightLook.Always, NightLook.Never -> settings.update { it.copy(nightLook = if (night) NightLook.Never else NightLook.Always) }
            else -> {
                val key = key(auto())
                flipped.value = if (flipped.value == key) null else key
                say(nightNotice(look, !night, flipped.value != null))
            }
        }
        refresh()
    }

    /** Draws what [now] says; a flip that belongs to a look or an hour gone by is forgotten. */
    fun refresh() {
        if (flipped.value != null && flipped.value != key(auto())) flipped.value = null
        shown.value = now()
    }
}

/**
 * [NightColours], re-checked every half minute and at once when the headlights or the look change. The value drawn changes only when day
 * turns to night or back, so the tree recomposes twice a day, not every tick. Snapshot runs keep the day colours unless the setting says
 * Always, so screenshots do not depend on the hour they were taken.
 */
@Composable
internal fun rememberNightColours(settings: SettingsStore, canbox: State<CanboxState?>, say: (String) -> Unit): NightColours {
    val flipped = rememberSaveable { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val feed = remember { dev.kuntal.cockpit.source.LocationFeed.of(ctx) }        // read only: lastKnown() starts nothing
    val night = remember { NightColours(settings, { canbox.value?.headlights }, flipped, say, feed::lastKnown) }
    LaunchedEffect(night) {
        combine(snapshotFlow { canbox.value?.headlights }, settings.flow.map { it.nightLook }.distinctUntilChanged()) { _, _ -> }.collectLatest {
            while (true) { night.refresh(); delay(NIGHT_CHECK_MS) }
        }
    }
    return night
}

private const val NIGHT_CHECK_MS = 30_000L

/** What the Night tile says when it overrides an automatic look, so the driver knows it will not stay that way. */
private fun nightNotice(look: NightLook, night: Boolean, overridden: Boolean): String {
    val colours = if (night) "Night colours" else "Day colours"
    if (!overridden) return "$colours: back to automatic"
    val until = when { look == NightLook.Headlights -> "the headlights change"; night -> "sunset"; else -> "sunrise" }
    return "$colours until $until"
}
