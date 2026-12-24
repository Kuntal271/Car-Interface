package dev.kuntal.cockpit.data

import java.time.LocalDate

/**
 * The owner's two wishes for looks (night round S13 and S26): one for the day and another after sunset ([night], null: the same as
 * by day), and a new one each day ([daily]) from the looks ticked in [days] (empty: every look but the driver's own picture). Off by
 * default: one look, as before.
 */
data class ThemePlan(val night: ThemeId? = null, val daily: Boolean = false, val days: Set<String> = emptySet()) {
    fun clean(): ThemePlan = copy(night = night?.let { ThemeId.clean(it.id) }, days = days.map { ThemeId.clean(it).id }.toSortedSet())

    fun daysText(): String = days.sorted().joinToString(",")

    companion object {
        fun parse(night: String?, daily: String?, days: String?) = ThemePlan(
            night = night?.trim()?.takeIf { it.isNotEmpty() }?.let { ThemeId.clean(it) },
            daily = daily?.trim() == "true",
            days = days.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { ThemeId.clean(it).id }.toSortedSet(),
        ).clean()
    }
}

/**
 * The look for a moment, the one rule for Cockpit's screen and Meg's window over other apps: after sunset the night look when one is
 * chosen, else the day's. The day's is the chosen theme, or with [ThemePlan.daily] one of the ticked looks picked by the date: the
 * same all day, the next one tomorrow. [known] is this version's looks in order; [own] the id of the look made from the driver's
 * picture, which joins the days only when ticked.
 */
object ThemeSchedule {
    fun at(s: Settings, night: Boolean, day: LocalDate, known: List<ThemeId>, own: String): ThemeId {
        val n = s.themePlan.night
        return if (night && n != null && n in known) n else dayLook(s, day, known, own)
    }

    fun dayLook(s: Settings, day: LocalDate, known: List<ThemeId>, own: String): ThemeId {
        if (!s.themePlan.daily) return s.theme
        val pool = pool(s.themePlan, known, own)
        return if (pool.isEmpty()) s.theme else pool[Math.floorMod(day.toEpochDay(), pool.size.toLong()).toInt()]
    }

    /** The looks a new day picks from: the ticked ones this version knows, else all but the driver's own picture. */
    fun pool(p: ThemePlan, known: List<ThemeId>, own: String): List<ThemeId> =
        known.filter { it.id in p.days }.ifEmpty { known.filter { it.id != own } }
}
