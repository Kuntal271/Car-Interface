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
) {
    val progress: Double get() = progress(elapsedSec, durationSec)

    companion object {
        /** Share of the track played, 0..1; 0 without a known length (a live stream). */
        fun progress(elapsedSec: Int, durationSec: Int): Double = if (durationSec <= 0) 0.0 else (elapsedSec.toDouble() / durationSec).coerceIn(0.0, 1.0)
    }
}

/** Content of one Home shortcut tile (Maps, Radio, Climate). Values come from sources that do not exist yet, so the defaults say so. */
data class Shortcut(val value: String, val unit: String?, val title: String, val subtitle: String, val accent: Boolean = false)

data class HomeContent(
    val media: NowPlaying?,
    val maps: Shortcut,
    val radio: Shortcut,
    val climate: Shortcut,
    /** The other tiles (Service, Mileage, Last trip, Side by side), filled in by the app when Home shows one of them. */
    val extra: Map<HomeTile, Shortcut> = emptyMap(),
) {
    /** What [t] shows; a tile nobody filled in yet shows its name and a dash. */
    fun tile(t: HomeTile): Shortcut = when (t) {
        HomeTile.Maps -> maps
        HomeTile.Radio -> radio
        HomeTile.Climate -> climate
        else -> extra[t] ?: Shortcut(Fmt.DASH, null, t.label, "")
    }

    companion object {
        /** Real app, before any source is connected: honest placeholders, no invented values. */
        val EMPTY = HomeContent(
            media = null,
            maps = Shortcut("Navigation", null, "Maps", "Opens your maps"),
            radio = Shortcut(Fmt.DASH, "MHz", "Radio", "Opens the radio"),     // the station is the radio app's; no tuner source here yet
            climate = Shortcut(Fmt.DASH, null, "Climate", "No Canbox data"),      // short: the tile has room for about 16 characters
        )

        /**
         * Home as the sources say it: the media card from whatever plays ([media]), the Climate tile from the Canbox ([canbox]).
         * Anything without a source keeps [base]'s honest placeholder, so a missing Canbox still reads "No Canbox data".
         */
        fun live(base: HomeContent, media: NowPlaying?, canbox: CanboxState?, tempUnit: TempUnit = TempUnit.C): HomeContent {
            val c = canbox?.climate ?: return base.copy(media = media ?: base.media)
            val climate = Shortcut(
                value = c.setText(tempUnit) ?: Fmt.DASH,
                unit = c.setC?.takeIf { !c.lo && !c.hi }?.let { Units.label(tempUnit) },
                title = if (c.acOn) "A/C on" else "A/C off",
                subtitle = "Fan ${c.fan ?: Fmt.DASH}" + if (c.recirc) " \u00B7 recirculate" else "",
            )
            return base.copy(media = media ?: base.media, climate = climate)
        }

        /** The design mock-up's values, used only by snapshot mode for pixel comparison. */
        val DEMO = HomeContent(
            media = NowPlaying("Midnight City", "M83", "Hurry Up, We're Dreaming", "Bluetooth audio", 92, 243, playing = true),
            maps = Shortcut("Launch", null, "Android Auto", "Connected", accent = true),
            radio = Shortcut("93.5", "MHz", "Red FM", "Preset 3 · stereo"),
            climate = Shortcut("22.0", "\u00B0C", "A/C on", "Fan 3 · recirculate"),
        )
    }
}

object Range {
    /** Provisional: km of range per % of fuel (about 52 L tank at about 8 L/100 km). Replace with the logged average consumption. */
    const val KM_PER_FUEL_PCT = 6.6
    fun km(fuelPct: Double?): Int? = fuelPct?.let { Math.round(it * KM_PER_FUEL_PCT).toInt() }
}
