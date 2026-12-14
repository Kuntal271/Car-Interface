package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.data.BoostBar
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.Range
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.AlbumArt
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.FordMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.SegBar
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.baselineAt
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.minHit
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.components.tile
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.withContext

/** Where a Home tap goes. Dock destinations stay in-app; the rest launch stock apps (wired in CockpitApp). */
sealed interface HomeAction {
    data class Go(val dest: Dest) : HomeAction
    data class Launch(val what: String) : HomeAction
    /** An installed app chosen as a shortcut (Settings > Home). */
    data class OpenApp(val pkg: String) : HomeAction
    /** The last side-by-side pair (Apps > Side by side). */
    data object Split : HomeAction
    /** "Edit Home": Settings > Home. */
    data object Edit : HomeAction
}

/**
 * Home: media card, three shortcut tiles, recents, and the live vitals column. Layout is the measured design (1280 x 800 grid).
 * Numerals are placed by baseline (design-measured), everything reads telemetry in leaf lambdas.
 * [onPrev], [onPlayPause] and [onNext] drive the media source (as the Media screen's transport does); a caller that passes none
 * gets buttons that open the Media screen instead of buttons that do nothing. [elapsed] is the playing position, read only in the live
 * layer (the card's static part changes with the track, never with the position); null takes it from [content].
 */
@Composable
fun HomeScreen(
    s: State<VehicleUiState>, content: HomeContent, onAction: (HomeAction) -> Unit,
    onPrev: (() -> Unit)? = null, onPlayPause: (() -> Unit)? = null, onNext: (() -> Unit)? = null, elapsed: (() -> Int)? = null,
) {
    val p = LocalPalette.current
    val openMedia = { onAction(HomeAction.Go(Dest.Media)) }
    val st = LocalSettings.current
    val u = st.speedUnit; val pu = st.pressureUnit; val tu = st.tempUnit
    val cond = CockpitFonts.Condensed
    val m = content.media
    Box(Modifier.fillMaxSize()) {
        // Static layer: cards, labels, icons, artwork, buttons. Cached as one render node; telemetry never re-records it.
        StaticLayer {
            if (p.fordMark) {
                FordMark(38, Modifier.at(24, 81))
                Txt("EcoSport", 34, 34, p.text, Modifier.baselineAt(146, 113), cond, FontWeight.SemiBold)
            } else {
                Canvas(Modifier.at(24, 88).size(24.dp)) { rotate(45f) { drawRect(p.cyan, topLeft = Offset(size.width * .18f, size.height * .18f), size = Size(size.width * .64f, size.height * .64f)) } }
                Txt("Cockpit", 34, 34, p.text, Modifier.baselineAt(62, 113), cond, FontWeight.SemiBold)
            }

            MediaCard(m, openMedia, onPrev, onPlayPause, onNext)

            // the three tiles, the five shortcuts and the two readings are the owner's choice (Settings > Home)
            st.home.tiles.forEachIndexed { i, t ->
                ShortcutTile(TILE_X[i], HomeParts.tileIcon(t), HomeParts.tileLabel(t), content.tile(t)) { onAction(HomeParts.tileAction(t)) }
            }

            Txt("Shortcuts", 19, 20, p.dim, Modifier.at(24, 635))
            Box(Modifier.at(584, 628).size(120.dp, 32.dp).tap { onAction(HomeAction.Edit) }, contentAlignment = Alignment.CenterEnd) {
                Txt("Edit Home \u203A", 19, 21, p.cyan, Modifier.width(120.dp), align = TextAlign.End)
            }
            st.home.links.forEachIndexed { i, id ->
                val pkg = id.removePrefix(HomeLayout.APP).takeIf { id.startsWith(HomeLayout.APP) }
                if (pkg != null) AppShortcut(LINK_X[i], pkg) { onAction(HomeAction.OpenApp(pkg)) }
                else HomeLink.entries.firstOrNull { it.name == id }?.let { l ->
                    Recent(LINK_X[i], HomeParts.linkIcon(l), l.label) { onAction(HomeParts.linkAction(l)) }
                }
            }

            Box(Modifier.at(728, 80).size(416.dp, 250.dp).card().tap { onAction(HomeAction.Go(Dest.Drive)) })
            Txt("Speed", 19, 21, p.dim, Modifier.at(752, 105))
            Box(Modifier.at(728, 342).size(416.dp, 170.dp).card())
            Txt("Engine", 19, 21, p.dim, Modifier.at(752, 370))
            Txt("Boost", 19, 21, p.dim, Modifier.at(752, 441))
            Box(Modifier.at(728, 524).size(416.dp, 130.dp).card())
            IconLabel(752, 544, Ic.Fuel, "Fuel")
            st.home.vitals.forEachIndexed { i, v -> VitalFrame(VITAL_X[i], v.label, HomeParts.vitalIcon(v)) }
        }

        // Live layer: only values that change with telemetry. A sample re-records this node and nothing else.
        Layer {
            MediaProgress(m, elapsed)
            BaselineRow(x = 704, baseline = 107, gap = 4, alignEnd = true) {
                LiveTxt({ (if ((s.value.sample?.rpm ?: 0.0) > 400.0) "Engine on" else "Engine off") + " \u00B7 Trip A" }, 19, 21, p.dim)
                LiveTxt({ Fmt.distance(s.value.trip.distanceKm, u) + (if (u == SpeedUnit.KMH) " km" else " mi") }, 19, 21, p.text, weight = FontWeight.SemiBold)
            }

            Row(Modifier.at(1037, 100).size(83.dp, 32.dp).pill(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Txt("Gear", 18, 22, p.text, weight = FontWeight.SemiBold)
                LiveTxt({ Fmt.gear(s.value.gear) }, 18, 22, p.text, weight = FontWeight.SemiBold)
            }
            ValueUnit(
                752, 282,
                value = { LiveTxt({ Fmt.speed(s.value.sample?.speedKmh, u) }, 168, 168, p.text, family = cond, weight = FontWeight.SemiBold, letterSpacing = 0.sp, tnum = true) },
                unit = { Txt(Units.label(u), 23, 28, p.dim, family = cond) },
                gap = 20,
            )
            SegBar(40, 10.dp, Modifier.at(752, 300).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.speedKmh, 0.0, st.speedScaleKmh.toDouble()), 40) })

            BaselineRow(1120, 396, gap = 11, alignEnd = true) {
                LiveTxt({ Fmt.grouped(Math.round(s.value.sample?.rpm ?: 0.0).toInt()) }, 40, 40, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                Txt("rpm", 23, 28, p.dim, family = cond)
            }
            SegBar(34, 8.dp, Modifier.at(752, 413).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.rpm, 0.0, st.tachMaxRpm.toDouble()), 34) })
            BaselineRow(1120, 467, gap = 11, alignEnd = true) {
                LiveTxt({ Fmt.boost(s.value.sample?.boostKpa ?: 0.0, pu) }, 40, 40, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                Txt(Units.label(pu), 23, 28, p.dim, family = cond)
            }
            val segs = { BoostBar.segments((s.value.sample?.boostKpa ?: 0.0) / 100.0, 34) }
            SegBar(
                34, 8.dp, Modifier.at(752, 484).width(368.dp),
                litFrom = { segs().litFrom }, litCount = { segs().litCount }, vacuumFrom = { segs().vacFrom }, vacuumCount = { segs().vacCount },
            )

            ValueUnit(
                752, 627,
                value = { LiveTxt({ Fmt.whole(s.value.sample?.fuelPct) }, 56, 56, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true) },
                unit = { Txt("%", 23, 28, p.dim, family = cond) },
            )
            SegBar(20, 24.dp, Modifier.at(930, 563).width(190.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.fuelPct, 0.0, 100.0), 20) })
            val range = { Range.km(s.value.sample?.fuelPct)?.let { Fmt.whole(Units.distance(it.toDouble(), u)) + if (u == SpeedUnit.KMH) " km" else " mi" } }
            // in the distance unit that goes with the speed unit, as Trip A above it
            LiveTxt({ range()?.let { "\u2248 $it range" } ?: Fmt.DASH }, 19, 21, p.dim, Modifier.at(930, 595).width(190.dp), align = TextAlign.End)

            st.home.vitals.forEachIndexed { i, v -> Vital(VITAL_X[i], v, s, tu) }
        }
    }
}

private val TILE_X = intArrayOf(24, 255, 485)
private val LINK_X = intArrayOf(24, 162, 301, 439, 578)
private val VITAL_X = intArrayOf(728, 942)

/** One of the two reading cards, by kind: its value, unit and 6-segment bar over a range that suits it. */
@Composable
private fun Vital(x: Int, v: HomeVital, s: State<VehicleUiState>, tu: TempUnit) {
    val sample = { s.value.sample }
    when (v) {
        HomeVital.Coolant -> VitalValue(x, Units.label(tu), { Fmt.temp(sample()?.coolantC, tu) }, x + 114, hot = { coolantHot(s) }) {
            Fmt.lit(Fmt.fraction(sample()?.coolantC, 60.0, 120.0), 6)
        }
        HomeVital.EngineLoad -> VitalValue(x, "%", { Fmt.whole(sample()?.loadPct) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.loadPct, 0.0, 100.0), 6)
        }
        // "14.2 V" fills the card: no bar beside it
        HomeVital.Battery -> VitalValue(x, "V", { sample()?.batteryV?.let { Fmt.dec(it, 1) } ?: Fmt.DASH }, barX = null) { 0 }
        HomeVital.Oil -> VitalValue(x, Units.label(tu), { Fmt.temp(sample()?.oilC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.oilC, 60.0, 140.0), 6)
        }
        HomeVital.Intake -> VitalValue(x, Units.label(tu), { Fmt.temp(sample()?.intakeC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.intakeC, -10.0, 70.0), 6)
        }
        HomeVital.Outside -> VitalValue(x, Units.label(tu), { Fmt.temp(sample()?.ambientC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.ambientC, -10.0, 50.0), 6)
        }
    }
}

/** An installed app as a shortcut: its own icon and name, or a plain tile while the app list is still loading. */
@Composable
private fun AppShortcut(x: Int, pkg: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val label = remember(pkg) { InstalledApps.lastQuery.firstOrNull { it.pkg == pkg }?.label ?: pkg.substringAfterLast('.') }
    var icon by remember(pkg) { mutableStateOf(InstalledApps.cachedIcon(pkg)) }
    LaunchedEffect(pkg) {
        if (icon == null) icon = withContext(InstalledApps.iconDispatcher) { InstalledApps.icon(ctx, pkg) }
    }
    Box(Modifier.at(x, 666).size(126.dp, 110.dp).tile().tap(onClick)) {
        icon?.let { Image(it, null, Modifier.at(46, 19).size(34.dp)) } ?: Icon(Ic.Grid, 34, p.sky, Modifier.at(46, 21))
        Txt(
            label, 19, 23, p.text, Modifier.width(126.dp).padding(horizontal = 6.dp).at(0, 67), weight = FontWeight.SemiBold,
            align = TextAlign.Center, maxLines = 1,
        )
    }
}

/** A full-screen render node of its own: content inside is recorded once and replayed until something *inside* it changes. */
@Composable
private fun Layer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().graphicsLayer()) { content() }
}

/** The media card: art, source, title, byline, length and the transport. Static: it changes only with the track or play / pause. */
@Composable
private fun MediaCard(m: NowPlaying?, openMedia: () -> Unit, onPrev: (() -> Unit)?, onPlayPause: (() -> Unit)?, onNext: (() -> Unit)?) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val fits = rememberFit()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(24, 132).size(680.dp, 310.dp).card())
        AlbumArt(Modifier.at(44, 152).size(270.dp))
        Row(Modifier.at(338, 152).size(187.dp, 40.dp).pill(fill = p.blue.copy(alpha = .30f), border = Color.Transparent), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Txt(m?.source ?: "No source", 19, 23, p.text, weight = FontWeight.SemiBold)
        }
        Box(Modifier.at(619, 162).size(65.dp, 21.dp).minHit().tap(openMedia), contentAlignment = Alignment.Center) {
            Txt("Queue \u203A", 19, 21, p.cyan, Modifier.width(65.dp), align = TextAlign.End)
        }
        Txt(m?.title ?: "Nothing playing", 56, 56, p.text, Modifier.width(346.dp).baselineAt(338, 246), cond, FontWeight.SemiBold)
        // artist and album when both fit, else the artist alone (the album is the first thing to go); never the same name twice
        val byline = when {
            m == null -> "Open Media to choose a source"
            m.album.isBlank() || m.album == m.artist -> m.artist
            else -> "${m.artist} \u00B7 ${m.album}".takeIf { fits(it, 26, FontWeight.SemiBold, 346) } ?: m.artist
        }
        Txt(byline, 26, 26, p.dim, Modifier.width(346.dp).baselineAt(338, 293), cond, FontWeight.SemiBold)
        Txt(clock(m?.durationSec ?: 0), 20, 24, p.text, Modifier.width(346.dp).baselineAt(338, 336), cond, FontWeight.Medium, TextAlign.End, tnum = true)
        MediaTransport(m?.playing == true, onPrev ?: openMedia, onPlayPause ?: openMedia, onNext ?: openMedia)
    }
}

/** The media card's moving part, in the live layer: the progress bar and the elapsed time, both read at draw / leaf level. */
@Composable
private fun MediaProgress(m: NowPlaying?, elapsed: (() -> Int)?) {
    val p = LocalPalette.current
    val pos: () -> Int = if (m == null) ({ 0 }) else elapsed ?: { m.elapsedSec }
    val len = m?.durationSec ?: 0
    Box(Modifier.fillMaxSize()) {
        SegBar(64, 10.dp, Modifier.at(338, 300).width(346.dp), litCount = { Fmt.lit(NowPlaying.progress(pos(), len), 64) })
        LiveTxt({ clock(pos()) }, 20, 24, p.text, Modifier.baselineAt(338, 336), CockpitFonts.Condensed, FontWeight.Medium, tnum = true)
    }
}

/** Prev / play-pause / next. The side buttons are 64 high to look at and 80 high to touch (the play button's height). */
@Composable
private fun MediaTransport(playing: Boolean, onPrev: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(338, 342).size(107.dp, 80.dp).tap(onPrev), contentAlignment = Alignment.Center) {
            Box(Modifier.size(107.dp, 64.dp).roundBtn()) { Icon(Ic.Prev, 30, p.text, Modifier.at(39, 15)) }
        }
        Box(Modifier.at(457, 342).size(107.dp, 80.dp).roundBtn(primary = true).tap(onPlayPause)) {
            Icon(if (playing) Ic.Pause else Ic.Play, 40, p.onAccent, Modifier.at(34, 18))
        }
        Box(Modifier.at(577, 342).size(107.dp, 80.dp).tap(onNext), contentAlignment = Alignment.Center) {
            Box(Modifier.size(107.dp, 64.dp).roundBtn()) { Icon(Ic.Next, 30, p.text, Modifier.at(40, 15)) }
        }
    }
}

/** Whether a text in the condensed face, at a size and weight, fits a width (design px) on one line. Measurements are cached. */
@Composable
private fun rememberFit(): (String, Int, FontWeight, Int) -> Boolean {
    val tm = rememberTextMeasurer()
    val d = LocalDensity.current
    return remember(tm, d) {
        { text, size, weight, width ->
            val style = TextStyle(fontSize = size.sp, fontFamily = CockpitFonts.Condensed, fontWeight = weight, letterSpacing = 0.012.em)
            tm.measure(text, style, softWrap = false, maxLines = 1, density = d).size.width <= with(d) { width.dp.roundToPx() }
        }
    }
}

private fun clock(sec: Int) = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

@Composable
private fun IconLabel(x: Int, y: Int, ic: Ic, text: String) {
    val p = LocalPalette.current
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, 22, p.dim)
        Txt(text, 19, 26, p.dim)
    }
}

@Composable
private fun ShortcutTile(x: Int, ic: Ic, label: String, t: Shortcut, onClick: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val fits = rememberFit()
    // a word in the value slot ("Navigation") steps down from 54 sp until it fits the tile; numbers always fit at 54
    val size = remember(t.value) { listOf(54, 46, 40, 34).firstOrNull { fits(t.value, it, FontWeight.Bold, 171) } ?: 34 }
    Box(Modifier.at(x, 454).size(219.dp, 170.dp).card().tap(onClick))
    IconLabel(x + 24, 472, ic, label)
    ValueUnit(
        x + 24, 548,
        value = { Txt(t.value, size, size, if (t.accent) p.cyan else p.text, family = cond, weight = FontWeight.Bold) },
        unit = { if (t.unit != null) Txt(t.unit, 23, 28, p.dim, family = cond) },
    )
    Txt(t.title, 26, 26, p.text, Modifier.width(171.dp).baselineAt(x + 24, 579), cond, FontWeight.SemiBold)
    Txt(t.subtitle, 19, 21, p.dim, Modifier.width(171.dp).at(x + 24, 582), letterSpacing = 0.04.em)
}

@Composable
private fun Recent(x: Int, ic: Ic, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(x, 666).size(126.dp, 110.dp).tile().tap(onClick)) {
        Icon(ic, 34, p.sky, Modifier.at(46, 21))
        Txt(label, 19, 23, p.text, Modifier.width(126.dp).at(0, 67), weight = FontWeight.SemiBold, align = TextAlign.Center)
    }
}

@Composable
private fun VitalFrame(x: Int, label: String, ic: Ic) {
    Box(Modifier.at(x, 666).size(202.dp, 110.dp).card())
    IconLabel(x + 24, 684, ic, label)
}

@Composable
private fun VitalValue(x: Int, unit: String, value: () -> String, barX: Int?, hot: () -> Boolean = { false }, lit: () -> Int) {
    val p = LocalPalette.current
    val warn by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf(hot) }   // stays amber after the alert is acknowledged
    ValueUnit(
        x + 24, 759,
        value = { LiveTxt(value, 56, 56, if (warn) p.warn else p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, tnum = true) },
        unit = { Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
    // a three-digit value ("113 °F", "100 %") reaches the bar's place: the bar steps aside rather than run under it.
    // Derived, so only a change between two and three digits recomposes this, not every sample.
    val roomy by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { value().length <= 2 } }
    if (barX != null && roomy) SegBar(6, 10.dp, Modifier.at(barX, 733).width(64.dp), litCount = lit)
}

/** Coolant at or over the warning limit: its readout stays amber after the alert is acknowledged. */
private fun coolantHot(s: androidx.compose.runtime.State<dev.kuntal.cockpit.data.VehicleUiState>) =
    (s.value.sample?.coolantC ?: 0.0) >= dev.kuntal.cockpit.data.OverlayRules.COOLANT_HIGH_C
