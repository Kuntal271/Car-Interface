package dev.kuntal.cockpit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.RoutineFinder
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.RoutineReplies
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Meg offers a usual trip: in the first minutes after the engine starts, when the driver usually leaves for a place about now
 * ([RoutineFinder]), she asks "Heading to the office? ... Shall I start navigation?" and a yes starts the route. Each place is
 * offered once a day at most. With [demo] on, a made-up week of trips to "Office" at this time of day stands in for the log, so the
 * offer can be tried on a phone.
 */
@Composable
fun RoutinesEffect(
    ctx: Context, meg: MegController, state: State<VehicleUiState>, enabled: Boolean, demo: Boolean, io: CoroutineDispatcher = Dispatchers.IO,
) {
    val on = rememberUpdatedState(enabled)
    val isDemo = rememberUpdatedState(demo)
    LaunchedEffect(meg) {
        if (DebugHooks.snapshot) return@LaunchedEffect
        delay(MainActivity.MEG_START_DELAY_MS + FIRST_OFFER_AFTER_MS)
        val offered = OfferedToday(ctx)
        var runningSince = -1L
        while (true) {
            val s = state.value
            val running = (s.link == Link.Connected || s.link == Link.Simulated) && (s.sample?.rpm ?: 0.0) > 0
            val now = System.currentTimeMillis()
            runningSince = if (!running) -1L else if (runningSince < 0) now else runningSince
            val justStarted = running && now - runningSince < START_WINDOW_MS
            if (on.value && justStarted && meg.canAnnounce) {
                val log = withContext(io) { meg.navLog.all() }
                offer(meg, offered, if (isDemo.value) log + demoLog(now, ZoneId.systemDefault()) else log, now)
            }
            delay(CHECK_MS)
        }
    }
}

/** Asks about the trip the [log] says is due now, if there is one not offered today. */
private fun offer(meg: MegController, offered: OfferedToday, log: List<NavStart>, now: Long) {
    val zone = ZoneId.systemDefault()
    val r = RoutineFinder.suggest(log, now, zone, offered.keys(LocalDate.now(zone))) ?: return
    val q = Question.Confirm(MegCommand.Navigate(r.destination), "Start navigation", "Not now")
    if (meg.offer(RoutineReplies(Lang.En).offer(r), q)) offered.add(LocalDate.now(zone), RoutineFinder.key(r.destination))
}

/** Five earlier days of the same kind (working days, or weekends) with a trip to "Office" five minutes before now. */
private fun demoLog(nowMs: Long, zone: ZoneId): List<NavStart> {
    val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).minusMinutes(DEMO_EARLIER_MIN)
    fun weekend(d: java.time.ZonedDateTime) = d.dayOfWeek == java.time.DayOfWeek.SATURDAY || d.dayOfWeek == java.time.DayOfWeek.SUNDAY
    return (1L..DEMO_LOOKBACK_DAYS).map { now.minusDays(it) }.filter { weekend(it) == weekend(now) }.take(DEMO_DAYS)
        .map { NavStart(it.toInstant().toEpochMilli(), "office", "Office") }
}

/** The places offered today, in the app's preferences ("2026-12-14|office,gym"), so a restart does not ask again. */
private class OfferedToday(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("meg_routines", Context.MODE_PRIVATE)

    fun keys(today: LocalDate): Set<String> {
        val v = prefs.getString(KEY, "").orEmpty()
        return if (v.substringBefore('|') == today.toString()) v.substringAfter('|').split(',').filter { it.isNotEmpty() }.toSet() else emptySet()
    }

    fun add(today: LocalDate, key: String) {
        prefs.edit().putString(KEY, today.toString() + "|" + (keys(today) + key.replace(",", " ")).joinToString(",")).apply()
    }

    private companion object { const val KEY = "offered" }
}

private const val FIRST_OFFER_AFTER_MS = 12_000L     // after the start-up and any car alert
private const val CHECK_MS = 20_000L
private const val START_WINDOW_MS = 5 * 60_000L      // only at the start of a drive, not in the middle of one
private const val DEMO_EARLIER_MIN = 5L
private const val DEMO_LOOKBACK_DAYS = 21L
private const val DEMO_DAYS = 5
