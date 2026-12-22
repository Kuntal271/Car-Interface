package dev.kuntal.cockpit.ui.screens

import android.content.Context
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import dev.kuntal.cockpit.data.Artwork
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
) {
    val p = LocalPalette.current
    val openMedia = { onAction(HomeAction.Go(Dest.Media)) }
    val pair = onSplitPair ?: { onAction(HomeAction.Go(Dest.Apps)) }
    val connect = onConnect ?: { onAction(HomeAction.Go(Dest.Settings)) }
    val st = LocalSettings.current
    val u = st.speedUnit; val tu = st.tempUnit
    val cond = CockpitFonts.Condensed
    val m = content.media
    // whatever list Settings holds (an in-memory change skips parse()), Home draws exactly its 3 / 5 / 2 slots, never a hole
    val home = remember(st.home, st.carData) { st.home.normalised(st.carData) }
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

            MediaCard(m, openMedia, onPrev, onPlayPause, onNext, allowMedia = { onAction(HomeAction.AllowMedia) }.takeIf { content.mediaAccess })

            // the three tiles, the five shortcuts and the two readings are the owner's choice (Settings > Home)
            val demo = st.demoData
            home.tiles.forEachIndexed { i, t ->
                ShortcutTile(TILE_X[i], HomeParts.tileIcon(t), HomeParts.tileLabel(t), content.tile(t, demo)) {
                    if (t == HomeTile.SideBySide) pair() else onAction(HomeParts.tileAction(t, demo))
                }
            }

            Txt("Shortcuts", 19, 20, p.dim, Modifier.at(24, 635))
            // the whole 42 px gap between the tiles and the shortcuts, 200 wide: a 56 px target would reach into the shortcut below
            Box(Modifier.at(504, 624).size(200.dp, 42.dp).tap { onAction(HomeAction.Edit) }, contentAlignment = Alignment.CenterEnd) {
                Txt("Edit Home \u203A", 19, 21, p.cyan, Modifier.width(200.dp), align = TextAlign.End)
            }
            Links(home.links, onAction, pair)

            // read at tap time, not in composition: no reading yet means the card's caption is the action (connect the adapter)
            val speedGoes = if (st.carData) Dest.Drive else Dest.Trips
            Box(Modifier.at(728, 80).size(416.dp, 250.dp).card().tap { if (s.value.sample == null) connect() else onAction(HomeAction.Go(speedGoes)) })
            Txt("Speed", 19, 21, p.dim, Modifier.at(752, 105))
            if (st.carData) EngineFrames(home.vitals) else LiteFrames(content, onAction)
        }

        // Live layer: only values that change with telemetry. A sample re-records this node and nothing else.
        Layer {
            MediaProgress(m, elapsed)
            if (st.carData) BaselineRow(x = 704, baseline = 107, gap = 4, alignEnd = true) {
                LiveTxt({ HomeParts.engineText(s.value.link, s.value.sample?.rpm) + " \u00B7 Trip A" }, 19, 21, p.dim)
                LiveTxt({ Fmt.distance(s.value.trip.distanceKm, u) + (if (u == SpeedUnit.KMH) " km" else " mi") }, 19, 21, p.text, weight = FontWeight.SemiBold)
            } else LiteGreeting()

            if (st.carData) {
                EngineColumn(s)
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
private fun EngineColumn(s: State<VehicleUiState>) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val u = st.speedUnit; val pu = st.pressureUnit
    val cond = CockpitFonts.Condensed
    val none by remember(s) { derivedStateOf { s.value.sample == null } }
    val ink = if (none) p.dim else p.text
    Box(Modifier.fillMaxSize()) {
        if (!none) {
            Row(
                Modifier.at(1037, 100).size(83.dp, 32.dp).pill(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Gear", 18, 22, p.text, weight = FontWeight.SemiBold)
                LiveTxt({ Fmt.gear(s.value.gear) }, 18, 22, p.text, weight = FontWeight.SemiBold)
            }
        }
        SpeedReadout(s, u, "No data", rememberAdapterHint(s))
        SpeedBar(s)

        BaselineRow(1120, 396, gap = 11, alignEnd = true) {
            LiveTxt({ rpmText(s.value.sample?.rpm) }, 40, 40, ink, family = cond, weight = FontWeight.SemiBold, tnum = true)
            if (!none) Txt("rpm", 23, 28, p.dim, family = cond)
        }
        SegBar(34, 8.dp, Modifier.at(752, 413).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.rpm, 0.0, st.tachMaxRpm.toDouble()), 34) })
        BaselineRow(1120, 467, gap = 11, alignEnd = true) {
            LiveTxt({ s.value.sample?.boostKpa?.takeIf { it.isFinite() }?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, 40, 40, ink,
                family = cond, weight = FontWeight.SemiBold, tnum = true)
            if (!none) Txt(Units.label(pu), 23, 28, p.dim, family = cond)
        }
        val segs = { BoostBar.segments((s.value.sample?.boostKpa ?: 0.0) / 100.0, 34) }
        SegBar(
            34, 8.dp, Modifier.at(752, 484).width(368.dp),
            litFrom = { segs().litFrom }, litCount = { segs().litCount }, vacuumFrom = { segs().vacFrom }, vacuumCount = { segs().vacCount },
        )

        ValueUnit(
            752, 627,
            value = { LiveTxt({ Fmt.whole(s.value.sample?.fuelPct) }, 56, 56, ink, family = cond, weight = FontWeight.SemiBold, tnum = true) },
            unit = { if (!none) Txt("%", 23, 28, p.dim, family = cond) },
        )
        SegBar(20, 24.dp, Modifier.at(930, 563).width(190.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.fuelPct, 0.0, 100.0), 20) })
        val range = { Range.km(s.value.sample?.fuelPct)?.let { Fmt.whole(Units.distance(it.toDouble(), u)) + if (u == SpeedUnit.KMH) " km" else " mi" } }
        // in the distance unit that goes with the speed unit, as Trip A above it
        LiveTxt({ range()?.let { "\u2248 $it range" } ?: "Range ${Fmt.DASH}" }, 19, 21, p.dim, Modifier.at(930, 595).width(190.dp), align = TextAlign.End)
    }
}

/** The right column's cards under the speed: engine and boost, fuel, and the two readings. */
@Composable
private fun EngineFrames(vitals: List<HomeVital>) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(728, 342).size(416.dp, 170.dp).card())
        Txt("Engine", 19, 21, p.dim, Modifier.at(752, 370))
        Txt("Boost", 19, 21, p.dim, Modifier.at(752, 441))
        Box(Modifier.at(728, 524).size(416.dp, 130.dp).card())
        CardLabel(752, 544, Ic.Fuel, "Fuel")
        vitals.forEachIndexed { i, v -> VitalFrame(VITAL_X[i], v.label, HomeParts.vitalIcon(v)) }
    }
}

private val TILE_X = intArrayOf(24, 255, 485)
private val LINK_X = intArrayOf(24, 162, 301, 439, 578)
internal val VITAL_X = intArrayOf(728, 942)

/** One of the two reading cards, by kind: its value, unit and 6-segment bar over a range that suits it. */
@Composable
private fun Vital(x: Int, v: HomeVital, s: State<VehicleUiState>, tu: TempUnit, none: Boolean) {
    val sample = { s.value.sample }
    // before the first reading: a dim dash and no unit, like the rest of the column
    val unit: (String) -> String = { if (none) "" else it }
    when (v) {
        HomeVital.Coolant -> VitalValue(x, unit(Units.label(tu)), { Fmt.temp(sample()?.coolantC, tu) }, x + 114, hot = { coolantHot(s) }) {
            Fmt.lit(Fmt.fraction(sample()?.coolantC, 60.0, 120.0), 6)
        }
        HomeVital.EngineLoad -> VitalValue(x, unit("%"), { Fmt.whole(sample()?.loadPct) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.loadPct, 0.0, 100.0), 6)
        }
        // "14.2 V" fills the card: no bar beside it
        HomeVital.Battery -> VitalValue(x, unit("V"), { sample()?.batteryV?.let { Fmt.dec(it, 1) } ?: Fmt.DASH }, barX = null) { 0 }
        HomeVital.Oil -> VitalValue(x, unit(Units.label(tu)), { Fmt.temp(sample()?.oilC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.oilC, 60.0, 140.0), 6)
        }
        HomeVital.Intake -> VitalValue(x, unit(Units.label(tu)), { Fmt.temp(sample()?.intakeC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.intakeC, -10.0, 70.0), 6)
        }
        HomeVital.Outside -> VitalValue(x, unit(Units.label(tu)), { Fmt.temp(sample()?.ambientC, tu) }, x + 114) {
            Fmt.lit(Fmt.fraction(sample()?.ambientC, -10.0, 50.0), 6)
        }
    }
}

/** The five shortcuts: a screen of the cockpit, or an installed app. */
@Composable
private fun Links(links: List<String>, onAction: (HomeAction) -> Unit, pair: () -> Unit) {
    val car = LocalSettings.current.carData
    Box(Modifier.fillMaxSize()) {
        links.forEachIndexed { i, id ->
            val x = LINK_X.getOrNull(i) ?: return@forEachIndexed
            val pkg = id.removePrefix(HomeLayout.APP).takeIf { id.startsWith(HomeLayout.APP) }
            val contact = HomeLayout.callId(id)
            if (pkg != null) AppShortcut(x, pkg, { onAction(HomeAction.OpenApp(pkg)) }, { onAction(HomeAction.Edit) })
            else if (contact != null) CallShortcut(x, contact, { onAction(HomeAction.Call(contact)) }, { onAction(HomeAction.Edit) })
            else HomeLink.entries.firstOrNull { it.name == id }?.let { l ->
                Recent(x, HomeParts.linkIcon(l, car), l.label(car)) { if (l == HomeLink.SideBySide) pair() else onAction(HomeParts.linkAction(l)) }
            }
        }
    }
}

/**
 * "Call Aarav": the contact's name from this unit's phone book, read off the main thread. A contact deleted since (or contacts no
 * longer allowed) shows "Missing", dimmed, and its tap opens Settings > Home ([onMissing]) to choose another.
 */
@Composable
private fun CallShortcut(x: Int, id: Long, onCall: () -> Unit, onMissing: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val name by produceState<String?>(LOADING_NAME, id) {
        val found = withContext(InstalledApps.iconDispatcher) { contactName(ctx, id) }
        value = found
    }
    val missing = name == null
    Box(Modifier.at(x, 666).size(126.dp, 110.dp).tile().tap(if (missing) onMissing else onCall)) {
        Icon(Ic.Phone, 34, if (missing) p.dim else p.sky, Modifier.at(46, 21))
        Txt(
            name?.let { "Call ${it.substringBefore(' ')}" } ?: "Missing", 19, 23, if (missing) p.dim else p.text,
            Modifier.width(126.dp).at(0, 67).padding(horizontal = 6.dp), weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1,
        )
    }
}

private const val LOADING_NAME = "\u2026"

/** A contact's name on this unit, or null when it is gone or contacts are not allowed. A content query: off main. */
internal fun contactName(ctx: Context, id: Long): String? =
    if (!ContactsReader.granted(ctx)) null else ContactsReader.read(ctx).firstOrNull { it.id == id }?.name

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
private fun AppShortcut(x: Int, pkg: String, onOpen: () -> Unit, onMissing: () -> Unit) {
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
    Box(Modifier.at(x, 666).size(126.dp, 110.dp).tile().tap { if (missing) onMissing() else onOpen() }) {
        val img = icon
        when {
            missing -> Icon(Ic.Grid, 34, p.dim.copy(alpha = .6f), Modifier.at(46, 21))
            img != null -> Image(img, null, Modifier.at(46, 19).size(34.dp))
            else -> Icon(Ic.Grid, 34, p.sky, Modifier.at(46, 21))
        }
        Txt(
            name?.label ?: "\u2026", 19, 23, if (missing || name == null) p.dim else p.text, Modifier.width(126.dp).padding(horizontal = 6.dp).at(0, 67),
            weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1,
        )
    }
}

@Composable
internal fun SpeedBar(s: State<VehicleUiState>) {
    val scale = LocalSettings.current.speedScaleKmh.toDouble()
    SegBar(40, 10.dp, Modifier.at(752, 300).width(368.dp), litCount = { Fmt.lit(Fmt.fraction(s.value.sample?.speedKmh, 0.0, scale), 40) })
}

/** The speed, or plainly [noneTitle] and what to do ([hint]) while there is no reading: a lone 168 px dash reads as broken, not as "not connected". */
@Composable
internal fun SpeedReadout(s: State<VehicleUiState>, u: SpeedUnit, noneTitle: String, hint: String) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val none by remember(s) { derivedStateOf { s.value.sample == null } }
    Box(Modifier.fillMaxSize()) {
        if (none) {
            Txt(noneTitle, 40, 40, p.dim, Modifier.baselineAt(752, 240), cond, FontWeight.SemiBold)
            Txt(hint, 19, 21, p.dim, Modifier.at(752, 262).width(368.dp))
        } else {
            ValueUnit(
                752, 282,
                value = {
                    LiveTxt(
                        { Fmt.speed(s.value.sample?.speedKmh, u) }, 168, 168, p.text,
                        family = cond, weight = FontWeight.SemiBold, letterSpacing = 0.sp, tnum = true,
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
private fun rememberAdapterHint(s: State<VehicleUiState>): String {
    val link by remember(s) { derivedStateOf { s.value.link } }
    var wasUp by remember { mutableStateOf(link == Link.Connected) }
    LaunchedEffect(link) { if (link == Link.Connected) wasUp = true }
    return if (wasUp && (link == Link.Lost || link == Link.Connecting)) "Reconnecting to the OBD adapter\u2026" else "Tap to connect the OBD adapter"
}

/** A full-screen render node of its own: content inside is recorded once and replayed until something *inside* it changes. */
@Composable
private fun Layer(content: @Composable () -> Unit) {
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
private fun HomeCover(art: Artwork?, modifier: Modifier) {
    val image = remember(art) {
        art?.let { a ->
            runCatching { android.graphics.Bitmap.createBitmap(a.argb, a.width, a.height, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull()
        }?.asImageBitmap()
    }
    if (image == null) AlbumArt(modifier)
    else Image(image, contentDescription = null, modifier.clip(RoundedCornerShape(22.dp)), contentScale = ContentScale.Crop)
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

/** Nothing to control: no times, no dead transport, one clear next step. */
@Composable
private fun NothingPlaying(openMedia: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Box(Modifier.fillMaxSize()) {
        AlbumArt(Modifier.at(44, 152).size(270.dp).graphicsLayer { alpha = .35f })
        Txt("Nothing playing", 56, 56, p.text, Modifier.width(346.dp).baselineAt(338, 240), cond, FontWeight.SemiBold)
        // what this build really plays: any player's session (YouTube Music, Spotify...), or a song asked of Meg; no radio or USB of its own
        Txt("Any music app, or ask Meg", 26, 26, p.dim, Modifier.width(346.dp).baselineAt(338, 284), cond, FontWeight.SemiBold)
        Row(
            Modifier.at(338, 342).size(346.dp, 80.dp).roundBtn(primary = true).tap(openMedia),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Music, 32, p.onAccent)
            Txt("Open Media", 26, 30, p.onAccent, family = cond, weight = FontWeight.SemiBold)
        }
    }
}

/**
 * Without notification access Cockpit cannot see any player, so "Nothing playing" may be false (a song plays on the phone's own
 * app): it says what is missing, as Media and the split screen do, and the button opens Android's page for it.
 */
@Composable
private fun MusicAccess(allow: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Box(Modifier.fillMaxSize()) {
        AlbumArt(Modifier.at(44, 152).size(270.dp).graphicsLayer { alpha = .35f })
        Txt("Allow music access", 44, 48, p.text, Modifier.width(346.dp).baselineAt(338, 220), cond, FontWeight.SemiBold, maxLines = 2)
        Txt("To show and control what plays", 24, 28, p.dim, Modifier.width(346.dp).baselineAt(338, 300), cond, FontWeight.SemiBold)
        Row(
            Modifier.at(338, 342).size(346.dp, 80.dp).roundBtn(primary = true).tap(allow),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Key, 32, p.onAccent)
            Txt("Allow access", 26, 30, p.onAccent, family = cond, weight = FontWeight.SemiBold)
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
        HomeCover(m.art, Modifier.at(44, 152).size(270.dp))
        Row(
            Modifier.at(338, 152).size(187.dp, 40.dp).pill(fill = p.blue.copy(alpha = .30f), border = Color.Transparent),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(m.source, 19, 23, p.text, weight = FontWeight.SemiBold)
        }
        // it opens the Media screen, so it says so ("Queue" promised a queue view that does not exist)
        Box(Modifier.at(619, 162).size(65.dp, 21.dp).minHit().tap(openMedia), contentAlignment = Alignment.Center) {
            Txt("Media \u203A", 19, 21, p.cyan, Modifier.width(65.dp), align = TextAlign.End)
        }
        // a long title steps down before it is cut ("BBC Radio 6 Music" reads whole at 46); the ellipsis only below 40
        val titleSize = remember(m.title) { listOf(56, 46, 40).firstOrNull { fits(m.title, it, FontWeight.SemiBold, 346) } ?: 40 }
        Txt(m.title, titleSize, titleSize, p.text, Modifier.width(346.dp).baselineAt(338, 240), cond, FontWeight.SemiBold)
        // artist and album when both fit, else the artist alone (the album is the first thing to go); never the same name twice
        val byline = when {
            m.album.isBlank() || m.album == m.artist -> m.artist
            else -> "${m.artist} \u00B7 ${m.album}".takeIf { fits(it, 26, FontWeight.SemiBold, 346) } ?: m.artist
        }
        Txt(byline, 26, 26, p.dim, Modifier.width(346.dp).baselineAt(338, 284), cond, FontWeight.SemiBold)
        // a live stream has no length: "Live" in place of a total of 0:00
        val live = m.durationSec <= 0
        Txt(
            if (live) "Live" else clock(m.durationSec), 20, 24, if (live) p.cyan else p.text, Modifier.width(346.dp).baselineAt(338, 332), cond,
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
        if (len > 0) SegBar(64, 10.dp, Modifier.at(338, 300).width(346.dp), litCount = { Fmt.lit(NowPlaying.progress(pos(), len), 64) })
        // a live stream has no position worth counting: "Live" alone at the right edge
        if (len > 0) LiveTxt({ clock(pos()) }, 20, 24, p.text, Modifier.baselineAt(338, 332), CockpitFonts.Condensed, FontWeight.Medium, tnum = true)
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

/** Engine speed for the Engine card: a dash when unknown or unreadable (never "0", which reads as a stalled engine), never negative. */
private fun rpmText(rpm: Double?): String = rpm?.takeIf { it.isFinite() }?.let { Fmt.grouped(it.coerceIn(0.0, MAX_RPM).roundToInt()) } ?: Fmt.DASH

private const val MAX_RPM = 99_999.0

/** "3:05", or "1:02:05" from an hour up (a 62-minute track read "62:05"). */
private fun clock(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    val ss = (s % 60).toString().padStart(2, '0')
    return if (s < 3600) "${s / 60}:$ss" else "${s / 3600}:${(s / 60 % 60).toString().padStart(2, '0')}:$ss"
}

@Composable
internal fun CardLabel(x: Int, y: Int, ic: Ic, text: String) {
    val p = LocalPalette.current
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, 22, p.dim)
        Txt(text, 19, 26, p.dim)
    }
}

@Composable
private fun ShortcutTile(x: Int, ic: Ic, label: String, t: Shortcut, onClick: () -> Unit) {
    if (HomeCounts.on) androidx.compose.runtime.SideEffect { HomeCounts.tile(x) }
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val fits = rememberFit()
    // a word in the value slot ("Navigation") steps down from 54 sp until it fits the tile; numbers always fit at 54
    val size = remember(t.value) { listOf(54, 46, 40, 34).firstOrNull { fits(t.value, it, FontWeight.Bold, 171) } ?: 34 }
    Box(Modifier.at(x, 454).size(219.dp, 170.dp).card().tap(onClick))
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
            value = { Txt(t.value, size, size, tint, family = cond, weight = FontWeight.Bold) },
            unit = { if (t.unit != null && !empty) Txt(t.unit, 23, 28, p.dim, family = cond) },
        )
    }
    Txt(t.title, 26, 26, p.text, Modifier.width(171.dp).baselineAt(x + 24, 579), cond, FontWeight.SemiBold)
    // 5 px under the title's descenders ("p" of "Maps" touched the subtitle at 582)
    Txt(t.subtitle, 19, 21, p.dim, Modifier.width(171.dp).at(x + 24, 587), letterSpacing = 0.04.em)
}

/** The big tiles' title and subtitle as drawn above: HomeTileFitTest measures the fixed words against [WIDTH]. */
internal object HomeTileText {
    const val WIDTH = 171
    val title = TextStyle(fontSize = 26.sp, fontFamily = CockpitFonts.Condensed, fontWeight = FontWeight.SemiBold, letterSpacing = 0.012.em)
    val subtitle = TextStyle(fontSize = 19.sp, fontFamily = CockpitFonts.Barlow, fontWeight = FontWeight.Medium, letterSpacing = 0.04.em)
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
    CardLabel(x + 24, 684, ic, label)
}

@Composable
private fun VitalValue(x: Int, unit: String, value: () -> String, barX: Int?, hot: () -> Boolean = { false }, lit: () -> Int) {
    val p = LocalPalette.current
    val warn by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf(hot) }   // stays amber after the alert is acknowledged
    ValueUnit(
        x + 24, 759,
        value = {
            val ink = if (warn) p.warn else if (unit.isEmpty()) p.dim else p.text
            LiveTxt(value, 56, 56, ink, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, tnum = true)
        },
        unit = { if (unit.isNotEmpty()) Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
    // a three-digit value ("113 °F", "100 %") reaches the bar's place: the bar steps aside rather than run under it.
    // Derived, so only a change between two and three digits recomposes this, not every sample.
    val roomy by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { value().length <= 2 } }
    if (barX != null && roomy) SegBar(6, 10.dp, Modifier.at(barX, 733).width(64.dp), litCount = lit)
}

/** Coolant at or over the warning limit: its readout stays amber after the alert is acknowledged. */
private fun coolantHot(s: androidx.compose.runtime.State<dev.kuntal.cockpit.data.VehicleUiState>) =
    (s.value.sample?.coolantC ?: 0.0) >= dev.kuntal.cockpit.data.OverlayRules.COOLANT_HIGH_C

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
