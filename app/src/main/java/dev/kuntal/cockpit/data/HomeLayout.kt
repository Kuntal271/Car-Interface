package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine

/** What one of Home's three big tiles shows (Settings > Home). */
enum class HomeTile(val label: String) {
    Maps("Maps"), Radio("Radio"), Climate("Climate"), Service("Service"), Mileage("Mileage"), LastTrip("Last trip"),
    SideBySide("Side by side"), DriveScore("Drive score"),
}

/** The reading in one of the two small cards at the bottom right of Home. */
enum class HomeVital(val label: String) {
    Coolant("Coolant"), EngineLoad("Engine load"), Battery("Battery"), Oil("Oil temp"), Intake("Intake air"), Outside("Outside"),
}

/** A screen or action a shortcut can open. Any installed app can be a shortcut too: its id is [HomeLayout.APP] + package. */
enum class HomeLink(val label: String) {
    Trips("Trips"), Parking("Parking"), Diagnose("Diagnostics"), Sound("Sound"), DashCam("Dash cam"), Car("Car"), Media("Media"),
    Drive("Drive"), Apps("Apps"), Settings("Settings"), SideBySide("Side by side"), Phone("Phone"),
}

/**
 * Which tiles, shortcuts and readings Home shows, in order. Stored in [Settings] as comma lists; anything unknown, missing or extra
 * falls back to the default for that slot, so a damaged value can never leave a hole on Home.
 */
data class HomeLayout(
    val tiles: List<HomeTile> = DEFAULT_TILES,
    val links: List<String> = DEFAULT_LINKS,
    val vitals: List<HomeVital> = DEFAULT_VITALS,
) {
    fun withTile(i: Int, t: HomeTile) = copy(tiles = tiles.toMutableList().also { it[i] = t })
    fun withLink(i: Int, id: String) = copy(links = links.toMutableList().also { it[i] = id })
    fun withVital(i: Int, v: HomeVital) = copy(vitals = vitals.toMutableList().also { it[i] = v })

    companion object {
        const val APP = "app:"
        private const val MAX_PKG = 255
        val DEFAULT_TILES = listOf(HomeTile.Maps, HomeTile.Radio, HomeTile.Climate)
        val DEFAULT_LINKS = listOf(HomeLink.Trips, HomeLink.Parking, HomeLink.Diagnose, HomeLink.Sound, HomeLink.DashCam).map { it.name }
        val DEFAULT_VITALS = listOf(HomeVital.Coolant, HomeVital.EngineLoad)
        private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

        /** A shortcut id that Home can show: a [HomeLink] name, or [APP] + a well-formed package name. */
        fun validLink(id: String): Boolean = HomeLink.entries.any { it.name == id } ||
            (id.startsWith(APP) && id.length <= APP.length + MAX_PKG && PKG.matches(id.removePrefix(APP)))

        fun parse(tiles: String?, links: String?, vitals: String?): HomeLayout = HomeLayout(
            tiles = slots(tiles, DEFAULT_TILES) { s -> HomeTile.entries.firstOrNull { it.name == s } },
            links = slots(links, DEFAULT_LINKS) { s -> s.takeIf(::validLink) },
            vitals = slots(vitals, DEFAULT_VITALS) { s -> HomeVital.entries.firstOrNull { it.name == s } },
        )

        private fun <T> slots(raw: String?, defaults: List<T>, read: (String) -> T?): List<T> {
            val parts = raw.orEmpty().split(',').map { it.trim() }
            return defaults.mapIndexed { i, d -> parts.getOrNull(i)?.let(read) ?: d }
        }
    }

    fun tilesText() = tiles.joinToString(",") { it.name }
    fun linksText() = links.joinToString(",")
    fun vitalsText() = vitals.joinToString(",") { it.name }
}

/**
 * The words on the tiles that are not Maps, Radio or Climate, from the app's own records. Pure: everything comes in as arguments,
 * so a tile with nothing behind it yet says so plainly ("Not set", "Log a fill-up") instead of inventing a value.
 */
object HomeTiles {
    fun service(lines: List<ServiceLine>): Shortcut {
        val urgent = lines.filter { it.state == DueState.Due || it.state == DueState.Soon }
        val first = urgent.minWithOrNull(compareBy({ it.state != DueState.Due }, { it.daysLeft ?: Int.MAX_VALUE }))
        return when {
            lines.isEmpty() || lines.all { it.state == DueState.Unknown } -> Shortcut("Not set", null, "Service", "Tap to record one")
            first == null -> Shortcut("OK", null, "Service", "Nothing due soon")
            else -> Shortcut(urgent.size.toString(), "due", ServiceItems.name(first.item), "Tap for details", accent = true)
        }
    }

    fun mileage(stats: FuelStats?): Shortcut {
        val k = stats?.kmPerL ?: stats?.lastKmPerL
        return if (k == null) Shortcut(Fmt.DASH, "km/L", "No fill-ups yet", "Log one in Trips")
        else Shortcut(Fmt.dec(k, 1), "km/L", if (stats?.kmPerL != null) "Average" else "Last tank", "From ${stats?.fills ?: 0} fill-ups")
    }

    fun lastTrip(t: TripRecord?, nowMs: Long, zone: java.time.ZoneId, u: SpeedUnit): Shortcut =
        if (t == null) Shortcut(Fmt.DASH, if (u == SpeedUnit.KMH) "km" else "mi", "No trips yet", "Start driving")
        else Shortcut(
            Fmt.distance(t.distanceKm, u), if (u == SpeedUnit.KMH) "km" else "mi", TripFmt.title(t.startMs, nowMs, zone),
            TripFmt.duration(t.durationSec) + " · " + Fmt.speed(t.avgKmh, u) + " " + Units.label(u),       // the average; "avg" did not fit the tile
        )

    /** The newest scored trip's score, with the week's average when there is more than one scored drive this week. */
    fun driveScore(trips: List<TripRecord>, nowMs: Long, zone: java.time.ZoneId): Shortcut {
        val last = trips.firstNotNullOfOrNull { DriveScore.of(it) }
            ?: return Shortcut(Fmt.DASH, "/100", "No scored drives yet", "Scores come with each drive")
        val week = DriveScore.week(trips, nowMs, zone)?.takeIf { it.second > 1 }
        return Shortcut(last.total.toString(), "/100", "${last.grade} drive", week?.let { "Week average ${it.first}" } ?: "Tap for the breakdown")
    }

    fun sideBySide(left: String?, right: String?): Shortcut =
        if (left == null || right == null) Shortcut("2 apps", null, "Side by side", "Set up in Apps")
        else Shortcut("2 apps", null, "$left + $right", "Opens both")
}
