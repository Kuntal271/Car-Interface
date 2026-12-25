package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.derivedStateOf
import dev.kuntal.cockpit.data.Artwork
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.kuntal.cockpit.HomeContacts
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.BoostBar
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.NowPlaying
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
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.components.tile
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.components.LabelIcon
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.components.PictureFrame
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.ownPicture
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext

/** Where a Home tap goes. Dock destinations stay in-app; the rest launch stock apps (wired in CockpitApp). */
sealed interface HomeAction {
    data class Go(val dest: Dest) : HomeAction
    data class Launch(val what: String) : HomeAction
    /** An installed app chosen as a shortcut (Settings > Home). */
    data class OpenApp(val pkg: String) : HomeAction
    /** The cockpit's own Maps & music screen (no Home tile sends it any more: Maps goes to Dest.Maps, Side by side to the pair). */
    data object Split : HomeAction
    /** "Edit Home": Settings > Home. */
    data object Edit : HomeAction
    /** A saved place on Cockpit's map ([work] false: Home): the route starts at once; none saved opens the place search. */
    data class Drive(val work: Boolean) : HomeAction
    /** Rings a contact from the phone book of this unit, as Meg's "call" does, with no question first. */
    data class Call(val contactId: Long) : HomeAction
    /** Android's notification-access page: without it Cockpit cannot see what plays (Home says so instead of "Nothing playing"). */
    data object AllowMedia : HomeAction
    /** The usual trip about now, from the Maps tile: started on Cockpit's map at once ([dev.kuntal.cockpit.data.UsualTile]). */
    data class Usual(val go: dev.kuntal.cockpit.data.UsualTile.Go) : HomeAction
}

/**
 * Home: media card, three shortcut tiles, recents, and the live vitals column. Layout is the measured design (1280 x 800 grid).
 * Numerals are placed by baseline (design-measured), everything reads telemetry in leaf lambdas.
 * [onPrev], [onPlayPause] and [onNext] drive the media source (as the Media screen's transport does). With nothing playing
 * ([content] has no media) the card shows one "Open Media" button instead, so no transport tap is ever a no-op.
 * [elapsed] is the playing position, read only in the live layer (the card's static part changes with the track, never with the
 * position); null takes it from [content]. [onSplitPair] opens the saved side-by-side app pair (Side by side tile and shortcut);
 * without it, or when the caller finds no installed pair, they open Apps, where a pair is set up. [onConnect] opens Settings >
 * Connections: the Speed card's tap while there is no reading; without it the card opens Settings. Without car data (Cockpit Lite)
 * the right column is [LiteColumn], [gps] says why there is no speed yet, and [onConnect] does something about it.
 */
@Composable
fun HomeScreen(
    s: State<VehicleUiState>, content: HomeContent, onAction: (HomeAction) -> Unit,
    onPrev: (() -> Unit)? = null, onPlayPause: (() -> Unit)? = null, onNext: (() -> Unit)? = null, elapsed: (() -> Int)? = null,
    onSplitPair: (() -> Unit)? = null, onConnect: (() -> Unit)? = null, gps: GpsWait = GpsWait.Searching,
    /** The range for a fuel level, km (null when no mileage is known): the app passes FuelEstimate's, the one Meg says. */
    fuelRange: (Double?) -> Double? = { null },
) {
    val st = LocalSettings.current
    // whatever list Settings holds (an in-memory change skips parse()), Home draws exactly its 3 / 5 / 2 slots, never a hole
    val home = remember(st.home, st.carData) { st.home.normalised(st.carData) }
    val openMedia = { onAction(HomeAction.Go(Dest.Media)) }
    val pair = onSplitPair ?: { onAction(HomeAction.Go(Dest.Apps)) }
    val connect = onConnect ?: { onAction(HomeAction.Go(Dest.Settings)) }
    val scene = homeScene()
    if (scene == null) return PlainHome(s, content, home, onAction, onPrev, onPlayPause, onNext, elapsed, pair, connect, gps, fuelRange)
    val does = SceneDoes(onAction, pair, connect, openMedia, onPrev ?: openMedia, onPlayPause ?: openMedia, onNext ?: openMedia)
    HomeOnScene(scene, SceneHome(s, content, home, gps, elapsed ?: { content.media?.elapsedSec ?: 0 }, does))
}

/** Home as cards: every look without a picture that fills the screen. */
@Composable
private fun PlainHome(
    s: State<VehicleUiState>, content: HomeContent, home: HomeLayout, onAction: (HomeAction) -> Unit,
    onPrev: (() -> Unit)?, onPlayPause: (() -> Unit)?, onNext: (() -> Unit)?, elapsed: (() -> Int)?,
    pair: () -> Unit, connect: () -> Unit, gps: GpsWait, fuelRange: (Double?) -> Double?,
) {
    val p = LocalPalette.current
    val openMedia = { onAction(HomeAction.Go(Dest.Media)) }
    val st = LocalSettings.current
    val u = st.speedUnit; val tu = st.tempUnit
    val cond = CockpitFonts.Condensed
    val m = content.media
    Box(Modifier.fillMaxSize()) {
        // Static layer: cards, labels, icons, artwork, buttons. Cached as one render node; telemetry never re-records it.
        StaticLayer {
            if (p.fordMark) {
                FordMark(38, Modifier.at(24, 81))
                Txt("EcoSport", 34, 34, p.text, Modifier.baselineAt(146, 113), cond, FontWeight.SemiBold)
            } else if (p.skin?.art != null) {
                Drawing(p.skin.art.emblem, Modifier.at(20, 74).size(58.dp))
                Txt(p.skin.name, 38, 38, p.text, Modifier.baselineAt(88, 114), cond, FontWeight.SemiBold)
            } else {
                Canvas(Modifier.at(24, 88).size(24.dp)) { rotate(45f) { drawRect(p.cyan, topLeft = Offset(size.width * .18f, size.height * .18f), size = Size(size.width * .64f, size.height * .64f)) } }
                Txt("Cockpit", 34, 34, p.text, Modifier.baselineAt(62, 113), cond, FontWeight.SemiBold)
            }

            MediaCard(m, openMedia, onPrev, onPlayPause, onNext, allowMedia = { onAction(HomeAction.AllowMedia) }.takeIf { content.mediaAccess })

            // the three tiles, the five shortcuts and the two readings are the owner's choice (Settings > Home)
            val demo = st.demoData
            home.tiles.forEachIndexed { i, t ->
                val tapped = Modifier.tileTap(t, content, onAction) { if (t == HomeTile.SideBySide) pair() else onAction(HomeParts.tileAction(t, demo)) }
                ShortcutTile(TILE_X[i], HomeParts.tileIcon(t), HomeParts.tileLabel(t), content.tile(t, demo), modifier = tapped)
            }

            // the whole 42 px gap between the tiles and the shortcuts, 200 wide: a 56 px target would reach into the shortcut below
            Box(Modifier.at(504, 624).size(200.dp, 42.dp).tap { onAction(HomeAction.Edit) }, contentAlignment = Alignment.CenterEnd) {
                Txt("Edit Home \u203A", 21, 25, p.dim, Modifier.width(200.dp), align = TextAlign.End)
            }
            Box(Modifier.at(24, 666).size(680.dp, 110.dp).card())       // one strip under the five shortcuts, not five boxes
            Links(home.links, onAction, pair)

            // read at tap time, not in composition: no reading yet means the card's caption is the action (connect the adapter)
            val speedGoes = if (st.carData) Dest.Drive else Dest.Trips
            Box(Modifier.at(728, 80).size(416.dp, 250.dp).tap { if (s.value.sample == null) connect() else onAction(HomeAction.Go(speedGoes)) })
            if (st.carData) EngineFrames(home.vitals) else LiteFrames(content, onAction)
        }

        // Live layer: only values that change with telemetry. A sample re-records this node and nothing else.
        Layer {
            MediaProgress(m, elapsed)
            if (st.carData) BaselineRow(x = 704, baseline = 107, gap = 4, alignEnd = true) {
                LiveTxt({ HomeParts.engineText(s.value.link, s.value.sample?.rpm) + " \u00B7 Trip A" }, 21, 25, p.dim)
                LiveTxt({ Fmt.distance(s.value.trip.distanceKm, u) + (if (u == SpeedUnit.KMH) " km" else " mi") }, 21, 25, p.text)
            } else LiteGreeting()

            if (st.carData) {
                EngineColumn(s, fuelRange)
                val none by remember(s) { derivedStateOf { s.value.sample == null } }
                home.vitals.forEachIndexed { i, v -> Vital(VITAL_X[i], v, s, tu, none) }
            } else LiteColumn(s, gps)
        }
    }
}

/**
 * The live right column: gear, speed, engine, boost and fuel. Before the first reading (no adapter yet) the values are dim dashes
 * without units and the Gear pill is hidden, so the column reads as "not connected" in one voice, not as bright broken numbers.
 * Only a change between "no reading" and "a reading" recomposes this; the values themselves are read in leaf lambdas.
 */
@Composable
private fun EngineColumn(s: State<VehicleUiState>, fuelRange: (Double?) -> Double?) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val u = st.speedUnit; val pu = st.pressureUnit
    val cond = CockpitFonts.Condensed
    val none by remember(s) { derivedStateOf { s.value.sample == null } }
    val ink = if (none) p.dim else p.text
    Box(Modifier.fillMaxSize()) {
        if (!none) {
            BaselineRow(1120, 124, gap = 8, alignEnd = true) {
                Txt("Gear", 22, 26, p.dim)
                LiveTxt({ Fmt.gear(s.value.gear) }, 34, 34, p.text, family = cond, weight = FontWeight.Medium)
            }
        }
        SpeedReadout(s, u, "No data", rememberAdapterHint(s))

        BaselineRow(1120, 396, gap = 11, alignEnd = true) {
            LiveTxt({ rpmText(s.value.sample?.rpm) }, 40, 40, ink, family = cond, weight = FontWeight.Medium, tnum = true)
            if (!none) Txt("rpm", 23, 28, p.dim, family = cond)
        }
        SegBar(34, 8.dp, Modifier.at(752, 413).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.rpm, 0.0, st.tachMaxRpm.toDouble()), 34) })
        BaselineRow(1120, 467, gap = 11, alignEnd = true) {
            LiveTxt({ s.value.sample?.boostKpa?.takeIf { it.isFinite() }?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, 40, 40, ink,
                family = cond, weight = FontWeight.Medium, tnum = true)
            if (!none) Txt(Units.label(pu), 23, 28, p.dim, family = cond)
        }
        val segs = { BoostBar.segments((s.value.sample?.boostKpa ?: 0.0) / 100.0, 34) }
        SegBar(
            34, 8.dp, Modifier.at(752, 484).width(368.dp),
            litFrom = { segs().litFrom }, litCount = { segs().litCount }, vacuumFrom = { segs().vacFrom }, vacuumCount = { segs().vacCount },
        )

        ValueUnit(
            752, 622,
            value = { LiveTxt({ Fmt.whole(s.value.sample?.fuelPct) }, 56, 56, ink, family = cond, weight = FontWeight.Medium, tnum = true) },
            unit = { if (!none) Txt("%", 23, 28, p.dim, family = cond) },
        )
        SegBar(34, 8.dp, Modifier.at(752, 637).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.fuelPct, 0.0, 100.0), 34) })
        // the one range Meg and Cruise give (FuelEstimate: the fuel log's mileage, else the drive's estimate); none known: a dash
        val range = { fuelRange(s.value.sample?.fuelPct)?.let { Fmt.whole(Units.distance(it, u)) + if (u == SpeedUnit.KMH) " km" else " mi" } }
        // in the distance unit that goes with the speed unit, as Trip A above it
        LiveTxt({ range()?.let { "\u2248 $it range" } ?: "Range ${Fmt.DASH}" }, 22, 26, p.dim, Modifier.at(920, 602).width(200.dp), align = TextAlign.End)
    }
}

/** The right column's cards under the speed: engine and boost, fuel, and the two readings. */
@Composable
private fun EngineFrames(vitals: List<HomeVital>) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Txt("Engine", 22, 26, p.dim, Modifier.baselineAt(752, 396))
        Txt("Boost", 22, 26, p.dim, Modifier.baselineAt(752, 467))
        for (y in RULES) Rule(752, y, 368)
        CardLabel(752, 538, Ic.Fuel, "Fuel")
        vitals.forEachIndexed { i, v -> VitalFrame(VITAL_X[i], v.label, HomeParts.vitalIcon(v)) }
    }
}

/** The hairlines that part the right column's groups; it has no cards: the readings lie straight on the background. */
private val RULES = intArrayOf(330, 518, 662)

/** A hairline of the right column. */
@Composable
internal fun Rule(x: Int, y: Int, w: Int) = Box(Modifier.at(x, y).size(w.dp, 1.dp).background(LocalPalette.current.hairSoft))

private val TILE_X = intArrayOf(24, 255, 485)
private val LINK_SPOTS = listOf(24, 162, 301, 439, 578).map { Spot(it, 666) }

/** Inside a shortcut: its picture in the middle, 45 above its name. */
private val Spot.iconX get() = (w - 34) / 2
private val Spot.iconY get() = (h - 68) / 2
internal val VITAL_X = intArrayOf(728, 942)

/** One of the two readings, by kind: its value and unit. */
@Composable
private fun Vital(x: Int, v: HomeVital, s: State<VehicleUiState>, tu: TempUnit, none: Boolean) {
    // before the first reading: a dim dash and no unit, like the rest of the column
    val battery = remember { dev.kuntal.cockpit.data.BatteryHold() }      // amber when it is low or not charging (night review C21)
    VitalValue(x, if (none) "" else vitalUnit(v, tu), { vitalText(v, s.value, tu) },
        hot = { v == HomeVital.Coolant && coolantHot(s.value) || v == HomeVital.Battery && battery.of(s.value.sample).warn })
}

/** What a reading says now, and its unit: the plain Home and the one on a picture read alike. */
internal fun vitalText(v: HomeVital, s: VehicleUiState, tu: TempUnit): String = when (v) {
    HomeVital.Coolant -> Fmt.temp(s.sample?.coolantC, tu)
    HomeVital.EngineLoad -> Fmt.whole(s.sample?.loadPct)
    HomeVital.Battery -> s.sample?.batteryV?.let { Fmt.dec(it, 1) } ?: Fmt.DASH
    HomeVital.Oil -> Fmt.temp(s.sample?.oilC, tu)
    HomeVital.Intake -> Fmt.temp(s.sample?.intakeC, tu)
    HomeVital.Outside -> Fmt.temp(s.sample?.ambientC, tu)
}

internal fun vitalUnit(v: HomeVital, tu: TempUnit): String = when (v) {
    HomeVital.EngineLoad -> "%"
    HomeVital.Battery -> "V"
    else -> Units.label(tu)
}

private const val NARROW = 100

/** The five shortcuts: a screen of the cockpit, or an installed app. */
@Composable
internal fun Links(links: List<String>, onAction: (HomeAction) -> Unit, pair: () -> Unit, spots: List<Spot> = LINK_SPOTS) {
    val car = LocalSettings.current.carData
    val ctx = LocalContext.current
    // which default apps are on this unit, read off the main thread: a missing one gives way to a built-in shortcut
    var installed by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    LaunchedEffect(links) {
        installed = withContext(InstalledApps.iconDispatcher) {
            links.filter { it.startsWith(HomeLayout.APP) }.associate { id -> id.removePrefix(HomeLayout.APP).let { it to InstalledApps.isInstalled(ctx, it) } }
        }
    }
    val shown = remember(links, installed, car) { HomeLayout.shownLinks(links, car) { installed[it] } }
    Box(Modifier.fillMaxSize()) {
        shown.forEachIndexed { i, id ->
            val at = spots.getOrNull(i) ?: return@forEachIndexed
            val pkg = id.removePrefix(HomeLayout.APP).takeIf { id.startsWith(HomeLayout.APP) }
            val contact = HomeLayout.callId(id)
            if (pkg != null) AppShortcut(at, pkg, { onAction(HomeAction.OpenApp(pkg)) }, { onAction(HomeAction.Edit) })
            else if (contact != null) CallShortcut(at, contact, { onAction(HomeAction.Call(contact)) }, { onAction(HomeAction.Edit) })
            else HomeLink.entries.firstOrNull { it.name == id }?.let { l ->
                Recent(at, HomeParts.linkIcon(l, car), l.label(car)) { if (l == HomeLink.SideBySide) pair() else onAction(HomeParts.linkAction(l)) }
            }
        }
    }
}

/**
 * "Call Aarav": the contact's name from this unit's phone book, read off the main thread. A contact deleted since (or contacts no
 * longer allowed) shows "Missing", dimmed, and its tap opens Settings > Home ([onMissing]) to choose another.
 */
@Composable
private fun CallShortcut(at: Spot, id: Long, onCall: () -> Unit, onMissing: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var name by remember(id) { mutableStateOf<String?>(LOADING_NAME) }
    LaunchedEffect(id) {
        var first = true
        // read again when the phone book changes (a Bluetooth sync comes after Home is drawn), once a burst of changes is over
        ContactsReader.changes.collectLatest {
            if (!first) delay(BOOK_QUIET_MS)
            first = false
            name = withContext(InstalledApps.iconDispatcher) { contactName(ctx, id) }
        }
    }
    val missing = name == null
    Box(Modifier.at(at.x, at.y).size(at.w.dp, at.h.dp).tap(if (missing) onMissing else onCall)) {
        Icon(Ic.Phone, 34, if (missing) p.dim else p.sky, Modifier.at(at.iconX, at.iconY))
        Txt(
            name?.let { "Call ${it.substringBefore(' ')}" } ?: "Missing", 19, 23, if (missing) p.dim else p.text,
            Modifier.width(at.w.dp).at(0, at.iconY + 46).padding(horizontal = 6.dp), weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1,
        )
    }
}

private const val LOADING_NAME = "\u2026"
private const val BOOK_QUIET_MS = 1_000L

/** A contact's name on this unit, or null when it is gone or contacts are not allowed. A content query: off main. */
internal fun contactName(ctx: Context, id: Long): String? = HomeContacts.find(ctx, id)?.name

/** An installed app's name, or null when it is not installed (or not visible to the launcher). A package manager call: off main. */
internal fun appLabel(ctx: Context, pkg: String): String? = try {
    val pm = ctx.packageManager
    AppIndex.cleanLabel(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), fallback = "App")
} catch (_: Exception) { null }

private class AppName(val label: String, val installed: Boolean)

/**
 * An installed app as a shortcut: its own icon and name. The name comes from the package manager (the Apps list may not have been
 * read since the start), never from a piece of the package. An app that is gone shows "Not installed", dimmed, and its tap opens
 * Settings > Home ([onMissing]) to choose another.
 */
@Composable
private fun AppShortcut(at: Spot, pkg: String, onOpen: () -> Unit, onMissing: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var name by remember(pkg) { mutableStateOf(InstalledApps.lastQuery.firstOrNull { it.pkg == pkg }?.label?.let { AppName(it, true) }) }
    var icon by remember(pkg) { mutableStateOf(InstalledApps.cachedIcon(pkg)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pkg, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {               // read again on return: it may have been removed meanwhile
            val label = withContext(InstalledApps.iconDispatcher) { appLabel(ctx, pkg) }
            name = if (label != null) AppName(label, true) else AppName("Not installed", false)
            if (icon == null && label != null) icon = withContext(InstalledApps.iconDispatcher) { InstalledApps.icon(ctx, pkg) }
        }
    }
    val missing = name?.installed == false
    Box(Modifier.at(at.x, at.y).size(at.w.dp, at.h.dp).tap { if (missing) onMissing() else onOpen() }) {
        val img = icon
        when {
            missing -> Icon(Ic.Grid, 34, p.dim.copy(alpha = .6f), Modifier.at(at.iconX, at.iconY))
            img != null -> Image(img, null, Modifier.at(at.iconX, at.iconY - 2).size(34.dp))
            else -> Icon(Ic.Grid, 34, p.sky, Modifier.at(at.iconX, at.iconY))
        }
        Txt(
            name?.label ?: "\u2026", 19, 23, if (missing || name == null) p.dim else p.text,
            Modifier.width(at.w.dp).padding(horizontal = 6.dp).at(0, at.iconY + 46),
            weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1,
        )
    }
}

/** The speed, or plainly [noneTitle] and what to do ([hint]) while there is no reading: a lone 190 px dash reads as broken, not as "not connected". */
@Composable
internal fun SpeedReadout(s: State<VehicleUiState>, u: SpeedUnit, noneTitle: String, hint: String) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val none by remember(s) { derivedStateOf { s.value.sample == null } }
    Box(Modifier.fillMaxSize()) {
        if (none) {
            Txt(noneTitle, 40, 40, p.dim, Modifier.baselineAt(752, 240), cond, FontWeight.SemiBold)
            Txt(hint, 22, 26, p.dim, Modifier.at(752, 258).width(368.dp))
        } else {
            ValueUnit(
                752, 282,
                value = {
                    LiveTxt(
                        { Fmt.speed(s.value.sample?.speedKmh, u) }, 190, 190, p.text,
                        family = cond, weight = FontWeight.Medium, letterSpacing = 0.sp, tnum = true,
                    )
                },
                unit = { Txt(Units.label(u), 23, 28, p.dim, family = cond) },
                gap = 20,
            )
        }
    }
}

/**
 * The line under "No data". An adapter that answered and dropped (Bluetooth at 60 km/h) is being reconnected already: Home says so
 * instead of telling the driver to tap ("Tap to connect" stays for an adapter that has not answered yet). Only a change of the link
 * recomposes this.
 */
@Composable
internal fun rememberAdapterHint(s: State<VehicleUiState>): String {
    val link by remember(s) { derivedStateOf { s.value.link } }
    var wasUp by remember { mutableStateOf(link == Link.Connected) }
    LaunchedEffect(link) { if (link == Link.Connected) wasUp = true }
    return if (wasUp && (link == Link.Lost || link == Link.Connecting)) "Reconnecting to the OBD adapter\u2026" else "Tap to connect the OBD adapter"
}

/** A full-screen render node of its own: content inside is recorded once and replayed until something *inside* it changes. */
@Composable
internal fun Layer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().graphicsLayer()) { content() }
}

/** The media card. Static: it changes only with the track or play / pause, never with the position. */
@Composable
private fun MediaCard(
    m: NowPlaying?, openMedia: () -> Unit, onPrev: (() -> Unit)?, onPlayPause: (() -> Unit)?, onNext: (() -> Unit)?, allowMedia: (() -> Unit)?,
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(24, 132).size(680.dp, 310.dp).card())
        if (m == null && allowMedia != null) MusicAccess(allowMedia)
        else if (m == null) NothingPlaying(openMedia)
        else PlayingCard(m, openMedia, onPrev ?: openMedia, onPlayPause ?: openMedia, onNext ?: openMedia)
    }
}

/** The cover the player sent with this track, as on the Media screen; the drawn placeholder without one (or one Android refuses). */
@Composable
internal fun HomeCover(art: Artwork?, modifier: Modifier) {
    val image = remember(art) {
        art?.let { a ->
            runCatching { android.graphics.Bitmap.createBitmap(a.argb, a.width, a.height, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull()
        }?.asImageBitmap()
    }
    if (image == null) AlbumArt(modifier) else PictureFrame(image, modifier)
}

/** Cockpit Lite's header: a greeting for the time of day, looked at once a minute (India's hour starts at :30 UTC). */
@Composable
private fun LiteGreeting() {
    val hour by produceState(java.time.LocalTime.now().hour) {
        while (true) { delay(MINUTE_MS); value = java.time.LocalTime.now().hour }       // the same hour recomposes nothing
    }
    BaselineRow(x = 704, baseline = 107, gap = 4, alignEnd = true) { Txt(HomeParts.greeting(hour), 19, 21, LocalPalette.current.dim) }
}

private const val MINUTE_MS = 60_000L

/** Nothing to control: no times, no dead transport, one clear next step. What plays: any player's session, or a song asked of Meg. */
@Composable
private fun NothingPlaying(openMedia: () -> Unit) =
    MediaPrompt("Nothing playing", "Start any music app, or ask Meg for a song", "Open Media", Ic.Music, openMedia)

/**
 * Without notification access Cockpit cannot see any player, so "Nothing playing" may be false (a song plays on the phone's own
 * app): it says what is missing, as Media and the split screen do, and the button opens Android's page for it.
 */
@Composable
private fun MusicAccess(allow: () -> Unit) = MediaPrompt("Allow music access", "To show and control what plays", "Allow access", Ic.Key, allow)

/** The media card without a track: words and one button, and no artwork standing in for a cover that is not there. */
@Composable
private fun MediaPrompt(title: String, line: String, button: String, ic: Ic, onTap: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Box(Modifier.fillMaxSize()) {
        // the empty card belongs to the look's main figure
        val own = ownPicture(PictureSlot.Home)
        if (own != null) PictureFrame(own, Modifier.at(PICTURE_X, 148).size((TEXT_X + TEXT_W - PICTURE_X).dp, 278.dp))
        else p.skin?.art?.let { Drawing(it.figures.hero, Modifier.at(424, 118).size(278.dp, 323.dp)) }
        val drawn = p.skin?.art != null
        val room = if (own != null || drawn) PICTURE_X - 72 else 620
        val big = when { p.skin?.wide == true -> 45; own != null || drawn -> 54; else -> 64 }
        Txt(title, big, 68, p.text, Modifier.width(room.dp).baselineAt(52, 218), cond)
        Txt(line, 26, 30, p.dim, Modifier.width(room.dp).at(52, 240), cond, maxLines = 2)
        Row(
            Modifier.at(52, 334).size(260.dp, 80.dp).roundBtn(primary = true).tap(onTap),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(ic, 30, p.onAccent)
            Txt(button, 26, 30, p.onAccent, family = cond, weight = FontWeight.SemiBold)
        }
    }
}

/** Art, source, title, byline, length and the transport of what plays. */
@Composable
private fun PlayingCard(m: NowPlaying, openMedia: () -> Unit, onPrev: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val fits = rememberFit()
    Box(Modifier.fillMaxSize()) {
        HomeCover(m.art, Modifier.at(24, 132).size(310.dp))
        // the look's own creature listens along on the cover's corner: a picture only, Meg herself stays in the bar
        p.skin?.art?.companion?.let { Drawing(it.idle, Modifier.at(238, 346).size(92.dp)) }
        Txt(m.source, 21, 25, p.dim, Modifier.at(TEXT_X, 156).width(210.dp))
        // it opens the Media screen, so it says so ("Queue" promised a queue view that does not exist)
        Box(Modifier.at(610, 156).size(70.dp, 25.dp).minHit().tap(openMedia), contentAlignment = Alignment.Center) {
            Txt("Media \u203A", 21, 25, p.dim, Modifier.width(70.dp), align = TextAlign.End)
        }
        // a long title steps down before it is cut ("BBC Radio 6 Music" reads whole at 46); the ellipsis only below 40
        val titleSize = remember(m.title) { listOf(56, 46, 40).firstOrNull { fits(m.title, it, FontWeight.Medium, TEXT_W) } ?: 40 }
        Txt(m.title, titleSize, titleSize, p.text, Modifier.width(TEXT_W.dp).baselineAt(TEXT_X, 236), cond, FontWeight.Medium)
        // artist and album when both fit, else the artist alone (the album is the first thing to go); never the same name twice
        val byline = when {
            m.album.isBlank() || m.album == m.artist -> m.artist
            else -> "${m.artist} \u00B7 ${m.album}".takeIf { fits(it, 25, FontWeight.Medium, TEXT_W) } ?: m.artist
        }
        Txt(byline, 25, 28, p.dim, Modifier.width(TEXT_W.dp).baselineAt(TEXT_X, 272), cond, FontWeight.Medium)
        // a live stream has no length: "Live" in place of a total of 0:00
        val live = m.durationSec <= 0
        Txt(
            if (live) "Live" else clock(m.durationSec), 20, 24, if (live) p.cyan else p.text, Modifier.width(TEXT_W.dp).baselineAt(TEXT_X, 330), cond,
            FontWeight.Medium, TextAlign.End, tnum = true,
        )
        MediaTransport(m.playing, onPrev, onPlayPause, onNext)
    }
}

/** The media card's moving part, in the live layer: the progress bar and the elapsed time, both read at draw / leaf level. */
@Composable
private fun MediaProgress(m: NowPlaying?, elapsed: (() -> Int)?) {
    val p = LocalPalette.current
    if (m == null) return
    val pos: () -> Int = elapsed ?: { m.elapsedSec }
    val len = m.durationSec
    Box(Modifier.fillMaxSize()) {
        if (len > 0) SegBar(64, 6.dp, Modifier.at(TEXT_X, 296).width(TEXT_W.dp), litCount = { Fmt.lit(NowPlaying.progress(pos(), len), 64) })
        // a live stream has no position worth counting: "Live" alone at the right edge
        if (len > 0) LiveTxt({ clock(pos()) }, 20, 24, p.text, Modifier.baselineAt(TEXT_X, 330), CockpitFonts.Condensed, FontWeight.Medium, tnum = true)
    }
}

/** Prev / play-pause / next: three keys of one size; only play is in the accent. */
@Composable
private fun MediaTransport(playing: Boolean, onPrev: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(TEXT_X, 342).size(KEY_W.dp, 80.dp).tap(onPrev), contentAlignment = Alignment.Center) {
            Box(Modifier.size(KEY_W.dp, 80.dp).roundBtn()) { Icon(Ic.Prev, 30, p.text, Modifier.at(34, 25)) }
        }
        Box(Modifier.at(TEXT_X + 110, 342).size(KEY_W.dp, 80.dp).roundBtn(primary = true).tap(onPlayPause)) {
            Icon(if (playing) Ic.Pause else Ic.Play, 40, p.onAccent, Modifier.at(29, 20))
        }
        Box(Modifier.at(TEXT_X + 220, 342).size(KEY_W.dp, 80.dp).tap(onNext), contentAlignment = Alignment.Center) {
            Box(Modifier.size(KEY_W.dp, 80.dp).roundBtn()) { Icon(Ic.Next, 30, p.text, Modifier.at(34, 25)) }
        }
    }
}

// the media card's text column, right of the 310 px cover, and the three transport keys in it
private const val TEXT_X = 362
private const val TEXT_W = 318
private const val KEY_W = 98
private const val PICTURE_X = 430

/** Whether a text in the condensed face, at a size and weight, fits a width (design px) on one line. Measurements are cached. */
@Composable
internal fun rememberFit(): (String, Int, FontWeight, Int) -> Boolean {
    val tm = rememberTextMeasurer()
    val d = LocalDensity.current
    val face = displayFont()
    return remember(tm, d, face) {
        { text, size, weight, width ->
            val style = TextStyle(fontSize = size.sp, fontFamily = if (size >= 30) face else CockpitFonts.Condensed, fontWeight = weight, letterSpacing = 0.em)
            tm.measure(text, style, softWrap = false, maxLines = 1, density = d).size.width <= with(d) { width.dp.roundToPx() }
        }
    }
}

/** Engine speed for the Engine card: a dash when unknown or unreadable (never "0", which reads as a stalled engine), never negative. */
private fun rpmText(rpm: Double?): String = rpm?.takeIf { it.isFinite() }?.let { Fmt.grouped(it.coerceIn(0.0, MAX_RPM).roundToInt()) } ?: Fmt.DASH

private const val MAX_RPM = 99_999.0

/** "3:05", or "1:02:05" from an hour up: the one clock Media and the split use too (night M18). */
private fun clock(sec: Int): String = dev.kuntal.cockpit.data.MediaFmt.clock(sec)

@Composable
internal fun CardLabel(x: Int, y: Int, ic: Ic, text: String) {
    val p = LocalPalette.current
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelIcon(ic, 24, p.dim)
        Txt(text, 22, 26, p.dim)
    }
}

@Composable
private fun ShortcutTile(x: Int, ic: Ic, label: String, t: Shortcut, modifier: Modifier = Modifier) {
    if (HomeCounts.on) androidx.compose.runtime.SideEffect { HomeCounts.tile(x) }
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val fits = rememberFit()
    // a word in the value slot ("Navigation") steps down from 54 sp until it fits the tile; numbers always fit at 54
    val size = remember(t.value) { listOf(54, 46, 40, 34).firstOrNull { fits(t.value, it, FontWeight.Medium, 171) } ?: 34 }
    Box(Modifier.at(x, 454).size(219.dp, 170.dp).card().then(modifier))      // its tap: [tileTap]
    CardLabel(x + 24, 472, ic, label)
    val empty = t.value == Fmt.DASH                       // nothing yet: a dim dash with no unit, not a bright "– km"
    val tint = when { t.warn -> p.warn; t.muted || empty -> p.dim; t.accent -> p.cyan; else -> p.text }
    // a value still too wide at the smallest size is cut at the tile's text edge, never drawn over the next tile or the right column
    val clip = Modifier.fillMaxSize().drawWithContent {
        clipRect((x + 24).dp.toPx(), 454.dp.toPx(), (x + 195).dp.toPx(), 624.dp.toPx()) { this@drawWithContent.drawContent() }
    }
    Box(clip) {
        ValueUnit(
            x + 24, 548,
            value = { Txt(t.value, size, size, tint, family = cond, weight = FontWeight.Medium) },
            unit = { if (t.unit != null && !empty) Txt(t.unit, 23, 28, p.dim, family = cond) },
        )
    }
    Txt(t.title, 24, 28, p.text, Modifier.width(171.dp).baselineAt(x + 24, 580), cond)
    // 5 px under the title's descenders ("p" of "Maps" touched the subtitle at 582)
    if (t.subtitle.isNotEmpty()) Txt(t.subtitle, 21, 25, p.dim, Modifier.width(171.dp).at(x + 24, 588), cond)
}

/** The big tiles' title and subtitle as drawn above: HomeTileFitTest measures the fixed words against [WIDTH]. */
internal object HomeTileText {
    const val WIDTH = 171
    val title = TextStyle(fontSize = 24.sp, fontFamily = CockpitFonts.Condensed, fontWeight = FontWeight.Medium)
    val subtitle = TextStyle(fontSize = 21.sp, fontFamily = CockpitFonts.Condensed, fontWeight = FontWeight.Medium)
}

@Composable
private fun Recent(at: Spot, ic: Ic, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(at.x, at.y).size(at.w.dp, at.h.dp).tap(onClick)) {
        Icon(ic, 34, p.sky, Modifier.at(at.iconX, at.iconY))
        Txt(
            label, if (at.w < NARROW) 19 else 21, 25, p.text, Modifier.width(at.w.dp).at(0, at.iconY + 45),
            weight = FontWeight.Medium, align = TextAlign.Center,
        )
    }
}

@Composable
private fun VitalFrame(x: Int, label: String, ic: Ic) {
    CardLabel(x + 24, 684, ic, label)
}

@Composable
private fun VitalValue(x: Int, unit: String, value: () -> String, hot: () -> Boolean = { false }) {
    val p = LocalPalette.current
    // the rule of the reading that stands here now: Meg can put another in its place while Home is up. Amber stays after the alert is acknowledged
    val rule by rememberUpdatedState(hot)
    val warn by remember { derivedStateOf { rule() } }
    ValueUnit(
        x + 24, 759,
        value = {
            val ink = if (warn) p.warn else if (unit.isEmpty()) p.dim else p.text
            LiveTxt(value, 56, 56, ink, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true)
        },
        unit = { if (unit.isNotEmpty()) Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
}

/** Coolant at or over the warning limit: its readout stays amber after the alert is acknowledged. */
internal fun coolantHot(s: VehicleUiState) =
    (s.sample?.coolantC ?: 0.0) >= dev.kuntal.cockpit.data.OverlayRules.COOLANT_HIGH_C

/**
 * How often each big tile composed, for tests that check what a sample or a record costs (only the tile whose words changed may
 * compose again). Off unless a test turns it on: one boolean read per tile otherwise.
 */
internal object HomeCounts {
    @Volatile var on = false
    private val counts = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    fun tile(x: Int) { counts.merge(x, 1, Int::plus) }
    /** Compositions of the tile in slot [slot] (0, 1, 2) since [reset]. */
    fun of(slot: Int): Int = counts[TILE_X[slot]] ?: 0
    fun reset() = counts.clear()
}
