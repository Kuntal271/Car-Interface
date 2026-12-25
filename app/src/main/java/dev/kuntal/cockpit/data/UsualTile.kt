package dev.kuntal.cockpit.data

import java.time.ZoneId

/**
 * PM item 4: at the usual hour Home's Maps tile offers the usual place ("Work, 34 min") and one tap starts it on Cockpit's map.
 * The usual trip is [RoutineFinder]'s, over Meg's navigations and the drives that ended at Home or Work. Only a place the unit can
 * start without a search is offered: saved Home or Work, or one in the map's own recent list. Nothing is looked up, so no place
 * or position leaves the unit. The time is learned from the driver's own timed drives there, and never invented. Pure.
 */
object UsualTile {
    /** Where the one tap goes. */
    sealed interface Go {
        data class Saved(val kind: SavedKind) : Go
        data class Place(val place: Destination) : Go
    }

    /** The usual trip about now: its [label], where a tap goes, and the learned [minutes] (null: only the name is shown). */
    data class Usual(val label: String, val go: Go, val minutes: Int?)

    /** Timed drives needed before a time is shown, and how many of the latest count. */
    const val MIN_TIMED = 3
    private const val LATEST = 10
    private const val MS_PER_MIN = 60_000.0

    /**
     * The usual trip at [nowMs], or null. [log] holds Meg's navigations, [trips] the recorded drives (named ends only, never demo
     * drives). [saved] and [recents] are the map's own places.
     */
    fun find(log: List<NavStart>, trips: List<TripRecord>, saved: SavedPlaces, recents: List<Destination>, nowMs: Long, zone: ZoneId): Usual? {
        // "office" and "work" are one place, the saved one
        val asked = log.map { n -> SavedWords.of(n.destination)?.let { NavStart(n.atMs, it.label.lowercase(), it.label) } ?: n }
        val driven = trips.filter { !it.demo }.mapNotNull { t -> t.ends?.to?.let { NavStart(t.startMs, it.label.lowercase(), it.label) } }
        val r = RoutineFinder.suggest(asked + driven, nowMs, zone) ?: return null
        val kind = SavedWords.of(r.destination)
        if (kind != null) return saved[kind]?.let { Usual(kind.label, Go.Saved(kind), minutes(trips, kind)) }
        val place = recents.firstOrNull { RoutineFinder.key(it.name) == RoutineFinder.key(r.destination) } ?: return null
        return Usual(place.name, Go.Place(place), null)
    }

    /** The median length of the latest timed drives that ended at [kind], once there are [MIN_TIMED]; null before. */
    fun minutes(trips: List<TripRecord>, kind: SavedKind): Int? {
        val mins = trips.filter { !it.demo && it.ends?.to == kind && it.endMs > it.startMs }.sortedBy { it.startMs }.takeLast(LATEST)
            .map { (it.endMs - it.startMs) / MS_PER_MIN }.sorted()
        return if (mins.size < MIN_TIMED) null else Math.round(mins[mins.size / 2]).toInt()
    }

    /** The Maps tile for [u]: the minutes large with the place under them, or "Go" with the place when no time is known. */
    fun tile(u: Usual): Shortcut = Shortcut(
        value = u.minutes?.toString() ?: "Go", unit = u.minutes?.let { "min" }, title = u.label, subtitle = "Your usual trip",
        accent = true, usual = true,
    )

    /** The tile in one line, for the faces with a picture: "Work, 34 min", or "Work". */
    fun words(t: Shortcut): String = listOfNotNull(t.title, t.unit?.let { "${t.value} $it" }).joinToString(", ")
}

/** The Maps tile as it should read: the route while one runs, else the usual trip about now, else exactly as before. */
fun HomeContent.withMaps(route: Shortcut?, usual: UsualTile.Usual?): HomeContent = when {
    route != null -> copy(maps = route, usualGo = null)
    usual != null -> copy(maps = UsualTile.tile(usual), usualGo = usual.go)
    else -> this
}
