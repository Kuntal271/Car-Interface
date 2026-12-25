package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.BatteryHold
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LabelIcon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.SegBar
import dev.kuntal.cockpit.ui.components.TachArc
import dev.kuntal.cockpit.ui.components.TachFace
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.baselineAt
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.settleRpm
import dev.kuntal.cockpit.ui.components.smoothed
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.displayFont

// The pieces Home is made of when a picture fills the screen (HomeOnScene). The same readings, shortcuts and actions as the plain Home.

/** Where something to press stands on Home, in design px. */
internal data class Spot(val x: Int, val y: Int, val w: Int = 126, val h: Int = 110)

/** What Home shows and what its taps do, for the pieces below. */
internal class SceneHome(
    val s: State<VehicleUiState>, val content: HomeContent, val home: HomeLayout, val gps: GpsWait, val elapsed: () -> Int,
    val does: SceneDoes,
)

internal class SceneDoes(
    val act: (HomeAction) -> Unit, val pair: () -> Unit, val connect: () -> Unit, val openMedia: () -> Unit,
    val prev: () -> Unit, val playPause: () -> Unit, val next: () -> Unit,
) {
    fun tile(t: HomeTile, demo: Boolean) = if (t == HomeTile.SideBySide) pair() else act(HomeParts.tileAction(t, demo))
}

/** The speed at its largest, its right or left edge at [x]; before a reading, what is missing and what to do about it. */
@Composable
internal fun SceneSpeed(h: SceneHome, x: Int, baseline: Int, size: Int, unitBelow: Boolean = false) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val none by remember(h.s) { derivedStateOf { h.s.value.sample == null } }
    if (none) return@Box SpeedMissing(h, x, baseline)
    val read = { Fmt.speed(h.s.value.sample?.speedKmh, st.speedUnit) }
    val unit = dev.kuntal.cockpit.data.Units.label(st.speedUnit)
    if (unitBelow) {
        LiveTxt(read, size, size, p.text, Modifier.baselineAt(x, baseline), CockpitFonts.Condensed, FontWeight.Medium, tnum = true)
        Txt(unit, 26, 30, p.dim, Modifier.at(x + 4, baseline + 12))
    } else BaselineRow(x, baseline, gap = 16) {
        LiveTxt(read, size, size, p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true)
        Txt(unit, 30, 34, p.dim)
    }
}

@Composable
private fun SpeedMissing(h: SceneHome, x: Int, baseline: Int) = Box(Modifier.at(x, baseline - 96).size(330.dp, 130.dp).tap(h.does.connect)) {
    val p = LocalPalette.current
    val car = LocalSettings.current.carData
    val searching = h.gps == GpsWait.Searching
    Txt(if (car) "No data" else if (searching) "Finding GPS" else "No GPS", 44, 50, p.text, family = CockpitFonts.Condensed)
    Txt(if (car) rememberAdapterHint(h.s) else gpsHint(h.gps), 21, 26, p.dim, Modifier.at(0, 58).width(330.dp), maxLines = 2)
}

/** Engine, gear and trip in one quiet line. */
@Composable
internal fun SceneTrip(h: SceneHome, x: Int, baseline: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val dist = { Fmt.distance(h.s.value.trip.distanceKm, st.speedUnit) + " " + Fmt.distUnit(st.speedUnit) }
    BaselineRow(x, baseline, gap = 8) {
        if (st.carData) {
            Txt("Gear", 22, 26, p.dim)
            LiveTxt({ Fmt.gear(h.s.value.gear) }, 26, 30, p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium)
            Txt("\u00B7", 22, 26, p.dim)
        }
        Txt("Trip A", 22, 26, p.dim)
        LiveTxt(dist, 22, 26, p.text)
    }
}

/** Where a dial stands on Home: its middle and its radius, in design px. */
internal class Dial(val cx: Int, val cy: Int, val r: Int) {
    val spot: Modifier get() = Modifier.at(cx - r, cy - r).size((2 * r).dp)
}

/**
 * The look's own dial without what moves on it, for the static layer; without an engine to read, a plain ring. [SceneDialArc] goes over
 * it in a layer of its own, for it glides at every frame, and [SceneDialSpeed] over that: together, each frame drew the face and all
 * the readings again.
 */
@Composable
internal fun SceneDialFace(at: Dial) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    Canvas(at.spot) { drawCircle(p.bg.copy(alpha = DISC)) }
    TachFace(at.spot, st.tachMaxRpm.toFloat(), st.redlineRpm.toFloat(), bare = !st.carData)
}

@Composable
internal fun SceneDialArc(h: SceneHome, at: Dial) = DialArc(h, at.spot)

/** The speed in the dial's middle, and the dial's tap. */
@Composable
internal fun SceneDialSpeed(h: SceneHome, at: Dial) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val none by remember(h.s) { derivedStateOf { h.s.value.sample == null } }
    if (none) {
        Box(at.spot.tap(h.does.connect), contentAlignment = Alignment.Center) {
            Txt(if (st.carData) "No data" else "No GPS", 34, 40, p.dim, family = CockpitFonts.Condensed)
        }
        return@Box
    }
    val unit = dev.kuntal.cockpit.data.Units.label(st.speedUnit)
    Box(at.spot.tap { h.does.act(HomeAction.Go(if (st.carData) dev.kuntal.cockpit.ui.shell.Dest.Drive else dev.kuntal.cockpit.ui.shell.Dest.Trips)) })
    BaselineRow(at.cx, at.cy + 28, center = true) {
        LiveTxt({ Fmt.speed(h.s.value.sample?.speedKmh, st.speedUnit) }, 92, 92, p.text,
            family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true)
    }
    BaselineRow(at.cx, at.cy + 62, center = true) { Txt(unit, 22, 26, p.dim) }
}

/** The rev counter as one bare ring round the hero. */
@Composable
internal fun SceneRing(h: SceneHome, cx: Int, cy: Int, r: Int) = Box(Modifier.fillMaxSize()) {
    val st = LocalSettings.current
    val spot = Modifier.at(cx - r, cy - r).size((2 * r).dp)
    TachFace(spot, st.tachMaxRpm.toFloat(), st.redlineRpm.toFloat(), bare = true)
    DialArc(h, spot)
}

/** Lit by the revs, or without an engine by the speed. */
@Composable
private fun DialArc(h: SceneHome, modifier: Modifier = Modifier) {
    val st = LocalSettings.current
    val top = st.tachMaxRpm.toFloat()
    val v = smoothed(.06f, settleRpm(st.tachMaxRpm)) {
        val now = h.s.value.sample
        if (st.carData) (now?.rpm ?: 0.0).toFloat() else ((now?.speedKmh ?: 0.0) / LITE_TOP_KMH).toFloat() * top
    }
    TachArc(v, modifier, top)
}

/** One line of the readings: what it is on the left, how much on the right, and a bar under it when it has one. */
@Composable
internal fun SceneReading(h: SceneHome, r: Reading, x: Int, y: Int, w: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val hot by remember(r) { derivedStateOf { r.hot(h.s.value) } }
    // Lite's own records are the longest figures: beside the ring, in wide letters, "28.8 km/L" ran into its name
    val size = if (w < NARROW && !LocalSettings.current.carData) 32 else 38
    LabelIcon(r.ic, 26, p.dim, Modifier.at(x, y + 8))
    Txt(r.label, 22, 26, p.dim, Modifier.at(x + 46, y + 10))
    BaselineRow(x + w, y + 36, alignEnd = true) {
        LiveTxt({ r.text(h.s.value) }, size, 40, if (hot) p.warn else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true)
        if (r.unit.isNotEmpty()) Txt(r.unit, 21, 25, p.dim, family = CockpitFonts.Condensed)
    }
    r.part?.let { part -> SegBar(BAR, 12.dp, Modifier.at(x, y + 52).width(w.dp), litCount = { Fmt.lit(part(h.s.value), BAR) }) }
}

/** The same reading as a small block: the label over the value. */
@Composable
internal fun SceneBlock(h: SceneHome, r: Reading, x: Int, y: Int, w: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val hot by remember(r) { derivedStateOf { r.hot(h.s.value) } }
    LabelIcon(r.ic, 22, p.dim, Modifier.at(x, y))
    Txt(r.label, 21, 25, p.dim, Modifier.at(x + 48, y).width((w - 48).dp))
    BaselineRow(x, y + 68) {
        LiveTxt({ r.text(h.s.value) }, 42, 44, if (hot) p.warn else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true)
        if (r.unit.isNotEmpty()) Txt(r.unit, 21, 25, p.dim, family = CockpitFonts.Condensed)
    }
}

/** A tile of Home as one wide key: its picture, its name, and what it has to say. */
@Composable
internal fun SceneTile(h: SceneHome, t: HomeTile, spot: Spot) {
    val p = LocalPalette.current
    val demo = LocalSettings.current.demoData
    val said = h.content.tile(t, demo)
    // name and value on one line when both fit, about so many px a letter
    val need = TILE_PAD + HomeParts.tileLabel(t).length * NAME_CH + said.value.length * VALUE_CH + (said.unit?.length ?: 0) * UNIT_CH
    val short = said.value != Fmt.DASH && need <= spot.w && !said.usual      // the usual trip names its place: always in words
    val ink = when { said.warn -> p.warn; short -> p.text; else -> p.dim }
    val tapped = Modifier.tileTap(t, h.content, h.does.act) { h.does.tile(t, demo) }
    Box(Modifier.at(spot.x, spot.y).size(spot.w.dp, spot.h.dp).key(fill = p.s2.copy(alpha = .93f)).then(tapped)) {
        val mid = spot.h / 2
        LabelIcon(HomeParts.tileIcon(t), 26, p.sky, Modifier.at(18, mid - 13))
        if (short) {
            Txt(HomeParts.tileLabel(t), 23, 28, p.text, Modifier.at(62, mid - 14), weight = FontWeight.SemiBold)
            BaselineRow(spot.w - 20, mid + 10, gap = 4, alignEnd = true) {
                Txt(said.value, 27, 30, ink, family = CockpitFonts.Condensed)
                said.unit?.let { Txt(it, 19, 23, p.dim) }
            }
        } else {
            // words, not a figure: they stand under the name
            Txt(HomeParts.tileLabel(t), 23, 27, p.text, Modifier.at(62, mid - 27), weight = FontWeight.SemiBold)
            val words = when {
                said.usual -> dev.kuntal.cockpit.data.UsualTile.words(said)          // "Work, 34 min": one line, cut with "…" if long
                said.value == Fmt.DASH -> said.title
                else -> listOfNotNull(said.value, said.unit).joinToString(" ")
            }
            Txt(words, 19, 23, ink, Modifier.at(62, mid + 1).width((spot.w - 76).dp))
        }
    }
}

/** What plays, with its three keys, or the way to start something. */
@Composable
internal fun SceneMusic(h: SceneHome, x: Int, y: Int, w: Int) = Box(Modifier.at(x, y).size(w.dp, 224.dp)) {
    val p = LocalPalette.current
    val m = h.content.media
    if (m == null) SceneQuiet(h, w) else {
        HomeCover(m.art, Modifier.size(84.dp))
        SongTitle(m, 102, 0, w - 102)
        SceneKeys(h, m.playing, 0, 144, (w - 24) / 3, 72)
        if (m.durationSec <= 0) Txt("Live", 21, 25, p.cyan, Modifier.at(0, 104))
    }
}

/** The moving part of [SceneMusic], for the live layer. */
@Composable
internal fun SceneProgress(h: SceneHome, x: Int, y: Int, w: Int) {
    val m = h.content.media?.takeIf { it.durationSec > 0 } ?: return
    SegBar(SONG, 10.dp, Modifier.at(x, y).width(w.dp), litCount = { Fmt.lit(NowPlaying.progress(h.elapsed(), m.durationSec), SONG) })
}

@Composable
private fun SceneQuiet(h: SceneHome, w: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val blind = h.content.mediaAccess
    val title = if (blind) "Allow music access" else "Nothing playing"
    val fits = rememberFit()
    val size = remember(title, w) { listOf(46, 40, 34, 30).firstOrNull { fits(title, it, FontWeight.Medium, w) } ?: 30 }
    Txt(title, size, 52, p.text, Modifier.width(w.dp), CockpitFonts.Condensed)
    Txt(if (blind) "To show and control what plays" else "Start a music app, or ask Meg", 22, 27, p.dim, Modifier.at(0, 58).width(w.dp), maxLines = 2)
    Box(
        Modifier.at(0, 144).size(minOf(w, 250).dp, 72.dp).roundBtn(primary = true).tap { if (blind) h.does.act(HomeAction.AllowMedia) else h.does.openMedia() },
        contentAlignment = Alignment.Center,
    ) { Txt(if (blind) "Allow access" else "Open Media", 25, 30, p.onAccent, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold) }
}

/** Title over byline. The whole of it opens Media. */
@Composable
internal fun SongTitle(m: NowPlaying, x: Int, y: Int, w: Int) = Box(Modifier.at(x, y).size(w.dp, 84.dp)) {
    val p = LocalPalette.current
    val fits = rememberFit()
    val size = remember(m.title, w) { listOf(42, 36, 30).firstOrNull { fits(m.title, it, FontWeight.Medium, w) } ?: 30 }
    Txt(m.title, size, 48, p.text, Modifier.width(w.dp), CockpitFonts.Condensed)
    Txt(m.artist, 22, 27, p.dim, Modifier.at(0, 50).width(w.dp))
}

/** Back, play or pause, next: [w] wide each, 12 apart. */
@Composable
internal fun SceneKeys(h: SceneHome, playing: Boolean, x: Int, y: Int, w: Int, height: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val keys = listOf(Ic.Prev to h.does.prev, (if (playing) Ic.Pause else Ic.Play) to h.does.playPause, Ic.Next to h.does.next)
    keys.forEachIndexed { i, (ic, go) ->
        val main = i == 1
        val spot = Modifier.at(x + i * (w + 12), y).size(w.dp, height.dp)
        Box(spot.roundBtn(primary = main).tap(go), contentAlignment = Alignment.Center) { Icon(ic, if (main) 36 else 28, if (main) p.onAccent else p.text) }
    }
}

/** What stands in one line of the readings. */
internal class Reading(
    val ic: Ic, val label: String, val unit: String, val text: (VehicleUiState) -> String,
    val hot: (VehicleUiState) -> Boolean = { false }, val part: ((VehicleUiState) -> Double)? = null,
)

/** Fuel and the driver's two choices; in Cockpit Lite, which reads no car, the trip and two of the owner's own records. */
@Composable
internal fun rememberReadings(h: SceneHome): List<Reading> {
    val st = LocalSettings.current
    val battery = remember { BatteryHold() }                   // amber when it is low or not charging, as on the plain Home
    return remember(st, h.home, h.content) {
        if (!st.carData) listOf(
            Reading(Ic.Route, "Trip A", Fmt.distUnit(st.speedUnit), { Fmt.distance(it.trip.distanceKm, st.speedUnit) }),
            record(h, HomeTile.Mileage, "Mileage"), record(h, HomeTile.DriveScore, "Score"),
        ) else listOf(
            Reading(Ic.Fuel, "Fuel", "%", { Fmt.whole(it.sample?.fuelPct) }, part = { Fmt.fraction(it.sample?.fuelPct, 0.0, 100.0) }),
        ) + h.home.vitals.map { v ->
            Reading(HomeParts.vitalIcon(v), v.label, vitalUnit(v, st.tempUnit), { vitalText(v, it, st.tempUnit) },
                hot = { v == HomeVital.Coolant && coolantHot(it) || v == HomeVital.Battery && battery.of(it.sample).warn })
        }
    }
}

private fun record(h: SceneHome, t: HomeTile, label: String): Reading {
    val r = h.content.tile(t)
    val none = r.value == Fmt.DASH || r.value.length > SHORT
    return Reading(HomeParts.tileIcon(t), label, r.unit?.takeIf { !none }.orEmpty(), { if (none) Fmt.DASH else r.value })
}

private const val DISC = .8f
private const val LITE_TOP_KMH = 200.0
private const val BAR = 34
private const val NARROW = 300
private const val SONG = 48
private const val SHORT = 6
private const val TILE_PAD = 94
private const val NAME_CH = 13
private const val VALUE_CH = 15
private const val UNIT_CH = 11
