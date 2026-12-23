package dev.kuntal.cockpit

import android.content.Context
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.RoutineFinder
import java.time.LocalDate
import java.time.ZoneId

// Meg's usual trips are decided in the process by CarWatch (ADR-0008 part 3); these are the parts it shares with the demo.

/** Five earlier days of the same kind (working days, or weekends) with a trip to "Office" five minutes before now. */
internal fun demoLog(nowMs: Long, zone: ZoneId): List<NavStart> {
    val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).minusMinutes(DEMO_EARLIER_MIN)
    fun weekend(d: java.time.ZonedDateTime) = RoutineFinder.weekend(RoutineFinder.day(d.toInstant().toEpochMilli(), zone))
    return (1L..DEMO_LOOKBACK_DAYS).map { now.minusDays(it) }.filter { weekend(it) == RoutineFinder.weekend(RoutineFinder.day(nowMs, zone)) }.take(DEMO_DAYS)
        .map { NavStart(it.toInstant().toEpochMilli(), "office", "Office") }
}

/** The places offered today, in the app's preferences ("2026-12-14|office,gym"), so a restart does not ask again. */
internal class OfferedToday(ctx: Context) {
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

private const val DEMO_EARLIER_MIN = 5L
private const val DEMO_LOOKBACK_DAYS = 21L
private const val DEMO_DAYS = 5
