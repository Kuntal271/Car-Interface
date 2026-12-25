package dev.kuntal.cockpit.data

/** What the Home media card shows. Null = nothing playing. A real source (MediaSession over Bluetooth) is wired later (M5). */
data class NowPlaying(
    val title: String,
    val artist: String,
    val album: String,
    val source: String,
    val elapsedSec: Int,
    val durationSec: Int,
    val playing: Boolean,
    /** The cover sent with this track (null: the drawn placeholder). Compared by identity, so a position tick changes nothing. */
    val art: Artwork? = null,
) {
    val progress: Double get() = progress(elapsedSec, durationSec)

    companion object {
        /** Share of the track played, 0..1; 0 without a known length (a live stream). */
        fun progress(elapsedSec: Int, durationSec: Int): Double = if (durationSec <= 0) 0.0 else (elapsedSec.toDouble() / durationSec).coerceIn(0.0, 1.0)
    }
}

/** Content of one Home shortcut tile (Maps, Radio, Climate). Values come from sources that do not exist yet, so the defaults say so. */
data class Shortcut(
    val value: String, val unit: String?, val title: String, val subtitle: String, val accent: Boolean = false,
    /** A warning (an overdue service): the value in amber, which wins over [accent]. */
    val warn: Boolean = false,
    /** Nothing behind the tile yet (no radio app, no Canbox): the value in the dim colour, so it does not promise what it cannot do. */
    val muted: Boolean = false,
    /** The usual trip about now ([UsualTile]): [title] is the place, and the faces with a picture say both in one line. */
    val usual: Boolean = false,
)

data class HomeContent(
    val media: NowPlaying?,
    val maps: Shortcut,
    val radio: Shortcut,
    val climate: Shortcut,
    /** The other tiles (Service, Mileage, Last trip, Side by side), filled in by the app when Home shows one of them. */
    val extra: Map<HomeTile, Shortcut> = emptyMap(),
    /** Cockpit may not see the players (no notification access): the media card asks for it instead of "Nothing playing". */
    val mediaAccess: Boolean = false,
    /** Where the Maps tile's tap starts the usual trip ([UsualTile]); null: the tap opens Maps, as always. */
    val usualGo: UsualTile.Go? = null,
) {
    /**
     * What [t] shows. A tile whose figures are still being read says "Loading" (its icon label already names it). With [demo] on, the
     * Radio tile opens the demo radio, so it does not say that the unit has no radio app.
     */
    fun tile(t: HomeTile, demo: Boolean = false): Shortcut = when (t) {
        HomeTile.Maps -> maps
        HomeTile.Radio -> if (demo && radio == EMPTY.radio) RADIO_DEMO else radio
        HomeTile.Climate -> climate
        else -> extra[t] ?: LOADING
    }

    companion object {
        /** Real app, before any source is connected: honest placeholders, no invented values. */
        val EMPTY = HomeContent(
            media = null,
            maps = Shortcut("Where to?", null, "Search or ask Meg", ""),
            // the launcher knows no radio package yet (AppLauncher), so the tile says so before it is tapped
            // its tap opens Settings > Home, to put something else in the slot
            radio = Shortcut("FM", null, "No radio app", "Tap to replace", muted = true),
            // a word, not a lone dash; one line under it, since the label over it already names the tile
            climate = Shortcut("A/C", null, "No Canbox yet", "", muted = true),
        )

        /** The Radio tile with demo data on: it opens the demo radio. */
        val RADIO_DEMO = Shortcut("FM", null, "Demo stations", "")

        private val LOADING = Shortcut("\u2026", null, "Loading", "")

        /**
         * Home as the sources say it: the media card from whatever plays ([media]), the Climate tile from the Canbox ([canbox]).
         * Anything without a source keeps [base]'s honest placeholder, so a missing Canbox still reads "No Canbox yet".
         */
        fun live(base: HomeContent, media: NowPlaying?, canbox: CanboxState?, tempUnit: TempUnit = TempUnit.C): HomeContent {
            val raw = canbox?.climate ?: return base.copy(media = media ?: base.media)
            // an unreadable set point (NaN, infinite: a bad frame) is an unknown one: a dash, never "NaN" or "– °C"
            val c = if (raw.setC?.isFinite() == false) raw.copy(setC = null) else raw
            val climate = Shortcut(
                value = c.setText(tempUnit) ?: Fmt.DASH,
                unit = c.setC?.takeIf { !c.lo && !c.hi }?.let { Units.label(tempUnit) },
                title = if (c.acOn) "A/C on" else "A/C off",
                subtitle = "Fan ${c.fan ?: Fmt.DASH}" + if (c.recirc) " \u00B7 recirculate" else "",
            )
            return base.copy(media = media ?: base.media, climate = climate)
        }

        /**
         * The Maps tile while a route runs: on the open map ([nav]) the place and the minutes left, else Google Maps' own turn
         * ([guide], read from its notification). Null when nothing is driven to: the tile keeps "Where to?". Home used to ask
         * "Where to?" on the way to the place it was guiding to. [shown] is the map's own door for the time left ([ArrivalTime]), and it
         * is rounded as there, so Home, the map and Meg say the same minutes. [lost]: no GPS for a while, so the minutes are old.
         */
        fun routeTile(nav: NavState?, guide: NavGuide?, lost: Boolean = false, shown: (Double) -> Double = { it }): Shortcut? = when (nav) {
            is NavState.Guiding -> Shortcut(
                value = nav.progress?.let { Fmt.whole(Math.rint(shown(it.leftS) / SECONDS_PER_MIN).coerceAtLeast(1.0)) } ?: "Route",
                unit = nav.progress?.let { "min" },
                title = nav.route.to.name,
                subtitle = onTheWay(nav, lost),
                accent = true,
            )
            is NavState.Planning -> Shortcut("Route", null, nav.to.name, if (nav.waitingForGps) "Waiting for GPS" else "Finding the route", accent = true)
            else -> guide?.let { g -> Shortcut(g.distance ?: "Maps", null, g.instruction, g.eta ?: "Google Maps", accent = true) }
        }

        private fun onTheWay(nav: NavState.Guiding, lost: Boolean) = when {
            lost && nav.progress != null -> TurnLine.GPS_LOST
            nav.rerouting -> "Finding a new route"
            nav.offline -> "No signal, following the route"
            else -> "On the way"
        }

        private const val SECONDS_PER_MIN = 60.0

        /** The design mock-up's values, used only by snapshot mode for pixel comparison. */
        val DEMO = HomeContent(
            media = NowPlaying("Midnight City", "M83", "Hurry Up, We're Dreaming", "Bluetooth audio", 92, 243, playing = true),
            maps = Shortcut("Launch", null, "Android Auto", "Connected", accent = true),
            radio = Shortcut("93.5", "MHz", "Red FM", "Preset 3 · stereo"),
            climate = Shortcut("22.0", "\u00B0C", "A/C on", "Fan 3 · recirculate"),
        )
    }
}
