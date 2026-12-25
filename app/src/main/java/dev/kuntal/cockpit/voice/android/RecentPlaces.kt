package dev.kuntal.cockpit.voice.android

import android.content.Context

/**
 * The places Cockpit remembers having driven to, for Settings > Maps' "Recent places" row: the navigations Meg started (her usual-trip
 * suggestions are learned from them, meg-navigations.tsv) and the map's recent list. Home and Work, saved by the driver, are not
 * among them and stay.
 */
object RecentPlaces {
    /** The map's preferences and its recent list (source/OpenNav.kt NavStore: "opennav", "nav.recents"; RecentPlacesTest checks). */
    internal const val PREFS = "opennav"
    internal const val KEY = "nav.recents"

    /** How many places are remembered: navigations plus recent places. */
    fun count(ctx: Context): Int = Meg.get(ctx).navLog.all().size + recents(ctx)

    /**
     * Forgets both, at once: Meg's log empties in memory (so no usual trip is offered from it), and the map's list is removed from its
     * preferences, which the map watches (its list empties on screen).
     */
    fun forget(ctx: Context, log: dev.kuntal.cockpit.data.FileNavLog = Meg.get(ctx).navLog) {
        log.clear()
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()          // in memory at once
    }

    private fun recents(ctx: Context): Int =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty().lines().count { it.isNotBlank() }
}
