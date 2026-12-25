package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine

/** What one of Home's three big tiles shows (Settings > Home). */
enum class HomeTile(val label: String) {
    Maps("Maps"), Radio("Radio"), Climate("Climate"), Service("Service"), Mileage("Mileage"), LastTrip("Last trip"),
    SideBySide("Side by side"), DriveScore("Drive score"),
    ;

    companion object {
        /** What Cockpit Lite's right column shows under the speed and the trip, always: from the owner's own records. */
        val LITE_COLUMN = listOf(Mileage, Service, DriveScore)

        /** The tiles to choose from. Without [car] data (Cockpit Lite) there is no climate to show. */
        fun choices(car: Boolean): List<HomeTile> = if (car) entries else entries - Climate
    }
}

/** The reading in one of the two small cards at the bottom right of Home. */
enum class HomeVital(val label: String) {
    Coolant("Coolant"), EngineLoad("Engine load"), Battery("Battery"), Oil("Oil temp"), Intake("Intake air"), Outside("Outside"),
}

/** A screen or action a shortcut can open. Any installed app can be a shortcut too: its id is [HomeLayout.APP] + package. */
enum class HomeLink(val label: String) {
    Trips("Trips"), Parking("Parking"), Diagnose("Diagnostics"), Sound("Sound"), DashCam("Dash cam"), Car("Car"), Media("Media"),
    Drive("Drive"), Apps("Apps"), Settings("Settings"), SideBySide("Side by side"), Phone("Phone"),
    /** One tap drives to the place saved as Home / Work on Cockpit's map (the place search when none is saved). */
    GoHome("Go home"), GoWork("Go to work"),
    ;

    /** Its words on Home: without [car] data (Cockpit Lite) the Diagnostics screen is the service dates alone. */
    fun label(car: Boolean): String = if (!car && this == Diagnose) "Service" else label

    companion object {
        private val CAR_ONLY = setOf(Parking, Sound, Car, Drive)

        /** The shortcuts to choose from; without [car] data, none to a screen that would be empty. */
        fun choices(car: Boolean): List<HomeLink> = if (car) entries else entries - CAR_ONLY
    }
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
    // Choosing something another slot already shows swaps the two, so Home never shows the same thing twice (Settings > Home).
    fun withTile(i: Int, t: HomeTile) = copy(tiles = place(tiles, i, t))
    fun withLink(i: Int, id: String) = copy(links = place(links, i, id))
    fun withVital(i: Int, v: HomeVital) = copy(vitals = place(vitals, i, v))

    /**
     * Exactly the 3 tiles, 5 shortcuts and 2 readings Home has room for, by the same rules as [parse]: extra entries are dropped, and a
     * hole, an unknown shortcut or a repeat gets a default that is not shown elsewhere. Home draws from this, whatever list it is given.
     * Without [car] data (Cockpit Lite) the same goes for what only the car could fill.
     */
    fun normalised(car: Boolean = true): HomeLayout = HomeLayout(
        tiles = fill(DEFAULT_TILES.indices.map { i -> tiles.getOrNull(i)?.takeIf { it in HomeTile.choices(car) } }, defaultFor(car).tiles),
        links = fill(DEFAULT_LINKS.indices.map { i -> links.getOrNull(i)?.takeIf { validLink(it, car) } }, defaultFor(car).links),
        vitals = fill(DEFAULT_VITALS.indices.map { vitals.getOrNull(it) }, DEFAULT_VITALS),
    )

    companion object {
        const val APP = "app:"
        private const val MAX_PKG = 255
        val DEFAULT_TILES = listOf(HomeTile.Maps, HomeTile.Radio, HomeTile.Climate)
        val DEFAULT_LINKS = listOf(HomeLink.Trips, HomeLink.Parking, HomeLink.Diagnose, HomeLink.Sound, HomeLink.DashCam).map { it.name }
        val DEFAULT_VITALS = listOf(HomeVital.Coolant, HomeVital.EngineLoad)
        /**
         * Cockpit Lite's Home: what works with no car data. The right side is fixed there (speed, trip, mileage, service, drive score).
         * The shortcuts are what the dock does not already have (Trips, Media, Phone and Settings are in Lite's dock): the service
         * dates, and the apps a phone in India usually has. One that is missing says so ("Not installed") and its tap picks another.
         */
        private val LITE = HomeLayout(
            tiles = listOf(HomeTile.Maps, HomeTile.SideBySide, HomeTile.LastTrip),
            links = listOf(HomeLink.Diagnose.name, APP + YOUTUBE_MUSIC, APP + GOOGLE_MAPS, APP + YOUTUBE, APP + WHATSAPP),
        )
        private const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
        private const val GOOGLE_MAPS = "com.google.android.apps.maps"
        private const val YOUTUBE = "com.google.android.youtube"
        private const val WHATSAPP = "com.whatsapp"
        private val CAR = HomeLayout()

        /**
         * What the shortcut row shows for [links]: a default app shortcut whose app is not on this unit ([installed] false; null while
         * not known yet) gives way to a built-in shortcut not already shown (Go home, Go to work, Service...), so a fresh Lite Home never
         * shows "Not installed" twice. An app the driver chose stays as chosen ("Not installed" tells them to pick another).
         */
        fun shownLinks(links: List<String>, car: Boolean, installed: (String) -> Boolean?): List<String> {
            val defaults = defaultFor(car).links
            val spare = FALLBACKS.map { it.name }.filter { it !in links && validLink(it, car) }.toMutableList()
            return links.map { id ->
                val pkg = id.removePrefix(APP).takeIf { id.startsWith(APP) && id in defaults }
                if (pkg != null && installed(pkg) == false && spare.isNotEmpty()) spare.removeAt(0) else id
            }
        }

        private val FALLBACKS = listOf(HomeLink.GoHome, HomeLink.GoWork, HomeLink.Diagnose, HomeLink.SideBySide, HomeLink.Trips, HomeLink.Settings)

        /** The layout a new install has, and "Original layout" puts back. */
        fun defaultFor(car: Boolean): HomeLayout = if (car) CAR else LITE

        private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

        /**
         * A shortcut id that Home can show: a [HomeLink] name, [APP] + a well-formed package name, or [CALL] + a contact's id on this
         * unit (the id only: the name and number stay in the phone book, read when shown).
         */
        fun validLink(id: String, car: Boolean = true): Boolean = HomeLink.choices(car).any { it.name == id } ||
            (id.startsWith(APP) && id.length <= APP.length + MAX_PKG && PKG.matches(id.removePrefix(APP))) || callId(id) != null

        const val CALL = "call:"
        private val CONTACT_ID = Regex("[0-9]{1,18}")

        /** The contact a "call:" shortcut rings, or null for any other id (or a damaged one). */
        fun callId(id: String): Long? = id.takeIf { it.startsWith(CALL) }?.removePrefix(CALL)?.takeIf(CONTACT_ID::matches)?.toLongOrNull()

        fun parse(tiles: String?, links: String?, vitals: String?, car: Boolean = true): HomeLayout = HomeLayout(
            tiles = slots(tiles, defaultFor(car).tiles) { s -> HomeTile.choices(car).firstOrNull { it.name == s } },
            links = slots(links, defaultFor(car).links) { s -> s.takeIf { validLink(it, car) } },
            vitals = slots(vitals, DEFAULT_VITALS) { s -> HomeVital.entries.firstOrNull { it.name == s } },
        )

        /** [list] with [value] in slot [i]; if another slot held [value], it gets what slot [i] had. */
        fun <T> place(list: List<T>, i: Int, value: T): List<T> {
            val out = list.toMutableList()
            val j = list.indexOf(value)
            if (j >= 0 && j != i) out[j] = list[i]
            out[i] = value
            return out
        }

        /**
         * Each slot keeps what was stored there if it reads and is not already shown in an earlier slot. A hole (cut short, damaged)
         * gets its own default when that is not shown elsewhere, else the first default that is free: "Radio,," never shows Radio twice.
         */
        private fun <T> slots(raw: String?, defaults: List<T>, read: (String) -> T?): List<T> {
            val parts = raw.orEmpty().split(',').map { it.trim() }
            return fill(defaults.indices.map { i -> parts.getOrNull(i)?.let(read) }, defaults)
        }

        private fun <T> fill(kept: List<T?>, defaults: List<T>): List<T> {
            val seen = mutableSetOf<T>()
            val unique = kept.map { v -> v?.takeIf { seen.add(it) } }
            return unique.mapIndexed { i, v ->
                v ?: (listOf(defaults[i]) + defaults).firstOrNull { it !in seen }?.also { seen.add(it) } ?: defaults[i]
            }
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
            lines.isEmpty() || lines.all { it.state == DueState.Unknown } -> Shortcut("Not set", null, "No records", "Tap to add one")
            first == null -> Shortcut("OK", null, "All up to date", "Nothing due soon")
            // overdue is a warning (amber); only coming up soon is the plain accent
            else -> Shortcut(
                urgent.size.toString(), "due", ServiceItems.name(first.item), "Tap for details",
                accent = true, warn = first.state == DueState.Due,
            )
        }
    }

    /** A mileage needs two fills: after the first one the tile says it was logged (not "No fill-ups yet") and what makes the figure. */
    fun mileage(stats: FuelStats?): Shortcut {
        val k = stats?.kmPerL ?: stats?.lastKmPerL
        val fills = stats?.fills ?: 0
        return when {
            k != null -> Shortcut(Fmt.dec(k, 1), "km/L", if (stats?.kmPerL != null) "Average" else "Last tank",
                if (stats?.demo == true) "Demo fill-ups" else "From ${fillUps(fills)}")
            fills > 0 -> Shortcut(Fmt.DASH, "km/L", "${fillUps(fills)} logged", "Next gives km/L")
            else -> Shortcut(Fmt.DASH, "km/L", "No fill-ups yet", "Log one in Trips")
        }
    }

    private fun fillUps(n: Int) = if (n == 1) "1 fill-up" else "$n fill-ups"

    fun lastTrip(t: TripRecord?, nowMs: Long, zone: java.time.ZoneId, u: SpeedUnit, clock: ClockFormat = ClockFormat.H24): Shortcut =
        if (t == null) Shortcut(Fmt.DASH, if (u == SpeedUnit.KMH) "km" else "mi", "No trips yet", "Start driving")
        else Shortcut(
            Fmt.distance(t.distanceKm, u), if (u == SpeedUnit.KMH) "km" else "mi", TripFmt.title(t.startMs, nowMs, zone, clock),
            TripFmt.duration(t.durationSec) + " · " + Fmt.speed(t.avgKmh, u) + " " + Units.label(u),       // the average; "avg" did not fit the tile
        )

    /** The newest scored trip's score, with the week's average when there is more than one scored drive this week. */
    fun driveScore(trips: List<TripRecord>, nowMs: Long, zone: java.time.ZoneId): Shortcut {
        val last = trips.firstNotNullOfOrNull { DriveScore.of(it) }
            ?: return Shortcut(Fmt.DASH, "/100", "No scores yet", "After each drive")
        val week = DriveScore.week(trips, nowMs, zone)?.takeIf { it.second > 1 }
        return Shortcut(last.total.toString(), "/100", "${last.grade} drive", week?.let { "Week average ${it.first}" } ?: "Tap for details")
    }

    /** Two app names that do not fit the tile ("Spotify + Google Maps") give way to a plain title rather than be cut mid-word. */
    fun sideBySide(left: String?, right: String?): Shortcut =
        if (left == null || right == null) Shortcut("2 apps", null, "Not set up", "Pick in Apps")
        else Shortcut("2 apps", null, "$left + $right".takeIf { it.length <= PAIR_CHARS } ?: "Your pair", "Opens both")

    /** About what the tile's title line holds (26 sp condensed in 171 px); HomeTileFitTest measures the fixed words. */
    private const val PAIR_CHARS = 15
}
