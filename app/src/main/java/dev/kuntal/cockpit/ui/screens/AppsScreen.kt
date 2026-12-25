package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.TypingLock
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.OptionChip
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.components.tile
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Apps: search + the installed apps as a 6-column grid (tiles 177 x 148, 12 px gaps), recent apps flagged with a cyan diamond.
 * The grid scrolls; geometry follows the design (content area 1120 x 628 below a 56 px header row).
 */
@Composable
fun AppsScreen(
    apps: List<AppEntry>, recents: List<String>, onLaunch: (AppEntry) -> Unit,
    /** The first read of the app list is still running: an empty [apps] then means "wait", not "this unit has no apps". */
    loading: Boolean = apps.isEmpty(),
    /** The last side-by-side pair as "Maps + YouTube Music", or null when either app is gone. */
    lastPair: String? = null,
    onLastPair: () -> Unit = {},
    onSplit: (left: AppEntry, right: AppEntry) -> Unit = { _, _ -> },
) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf(false) }       // "Side by side": the next two taps pick the left and right app
    var picked by remember { mutableStateOf<AppEntry?>(null) }
    BackHandler(enabled = picking) { picking = false; picked = null }       // BACK ends the pick, not the screen
    // The left app of a pick in progress, while it is still installed: one removed meanwhile is un-picked instead of being split with.
    val first = picked?.takeIf { f -> apps.any { it.same(f) } }
    fun tapped(a: AppEntry) {
        val l = first
        when {
            !picking -> onLaunch(a)
            l == null -> picked = a
            l.same(a) -> picked = null                                  // the same tile again: un-pick it
            else -> { picking = false; picked = null; onSplit(l, a) }
        }
    }
    val index = remember(apps) { AppIndex.Search(apps) }                      // sorted + keyed once per list, not per keystroke
    val shown = remember(index, query) { index.filter(query) }
    val locked = rememberTypingLocked()          // above 10 km/h: read-only; the tiles stay tappable (night round M12)

    Box(Modifier.fillMaxSize()) {
        // search field: 520 x 56 pill
        Row(
            Modifier.at(24, 80).size(520.dp, 56.dp).key(fill = p.s1),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(6.dp))
            Icon(Ic.Search, 26, p.dim)
            Box(Modifier.weightFill()) {
                if (query.isEmpty()) Txt(if (locked) TypingLock.SAY else "Search apps", 22, 28, p.dim, maxLines = 1)
                BasicTextField(
                    value = query, onValueChange = { query = AppIndex.clampQuery(it) }, singleLine = true, readOnly = locked,
                    textStyle = TextStyle(color = p.text, fontSize = 22.sp, fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(p.cyan), modifier = Modifier.fillMaxWidth().noFocusWhile(locked),
                )
            }
            if (query.isNotEmpty()) Box(Modifier.size(56.dp).tap { query = "" }, contentAlignment = Alignment.Center) { Icon(Ic.Close, 24, p.dim) }
        }
        OptionChip(560, 80, 176, if (picking) "Cancel" else "Side by side", Ic.Split, picking, {
            picking = !picking; picked = null
        }, h = 56)
        if (picking) Box { SplitHint(first, lastPair) { picking = false; onLastPair() } }
        else Legend(apps.size, shown.size, query.isEmpty(), recents.isNotEmpty())

        if (apps.isEmpty()) {
            NoApps(loading)
        } else if (shown.isEmpty()) {
            Txt("No apps match \u201C$query\u201D", 24, 30, p.dim, Modifier.at(24, 400).width(1120.dp), align = TextAlign.Center)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6), modifier = Modifier.at(24, 148).size(1120.dp, 628.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown, key = { it.pkg + "/" + it.activity }) { a ->
                    AppTile(a, recent = a.pkg in recents, picked = first?.same(a) == true) { tapped(a) }
                }
            }
        }
    }
}

private fun Modifier.weightFill(): Modifier = this.width(340.dp)

private const val BURST_MS = 300L

/** The key to the diamonds (only when some tile carries one) and the count, right aligned to the 1144 edge. */
@Composable
private fun Legend(total: Int, shown: Int, all: Boolean, anyRecent: Boolean) {
    val p = LocalPalette.current
    Row(
        Modifier.at(744, 80).size(400.dp, 56.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (anyRecent && total > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Diamond(Modifier.size(10.dp))
            Txt("Recent", 19, 21, p.dim)
        }
        if (total > 0) Txt(if (all) "$total apps" else "$shown of $total", 19, 21, p.dim)
    }
}

/** No tiles: the first read still running, or a unit that really has nothing to launch (it used to say "Loading" for ever). */
@Composable
private fun NoApps(loading: Boolean) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    if (loading) {
        Txt("Loading apps\u2026", 24, 30, p.dim, Modifier.at(24, 400).width(1120.dp), align = TextAlign.Center)
    } else {
        Txt("No apps to show", 24, 30, p.text, Modifier.at(24, 372).width(1120.dp), align = TextAlign.Center, weight = FontWeight.SemiBold)
        Txt("Apps installed on this unit appear here as soon as they are added.", 20, 26, p.dim,
            Modifier.at(24, 412).width(1120.dp), align = TextAlign.Center)
    }
}

/** One tile is one launcher activity: an app with two (a phone app with Contacts) has two tiles, and picking one is not picking both. */
private fun AppEntry.same(o: AppEntry) = pkg == o.pkg && activity == o.activity

/**
 * The launchable apps, null until the first read finishes. Read again whenever an app is installed, updated or removed and whenever
 * Cockpit comes back to the front: the list used to be read once per visit, so an app removed while Apps was open stayed as a tile
 * that answered "Couldn't open", and a unit with no apps said "Loading apps" for ever.
 */
@Composable
fun rememberInstalledApps(io: CoroutineDispatcher = Dispatchers.IO): State<List<AppEntry>?> {
    val ctx = LocalContext.current
    var reads by remember { mutableIntStateOf(0) }
    DisposableEffect(ctx) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { reads++ } }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        }
        // Package broadcasts are protected (only the system sends them), so an exported receiver lets no app fake one.
        val ok = runCatching { ContextCompat.registerReceiver(ctx, r, f, ContextCompat.RECEIVER_EXPORTED) }.isSuccess
        onDispose { if (ok) runCatching { ctx.unregisterReceiver(r) } }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var first = true
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else reads++ } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val apps = remember { mutableStateOf(InstalledApps.lastQuery.takeIf { it.isNotEmpty() }) }
    // One app update sends removed, added and replaced in a row: wait for the burst to end, then read once (each read is a binder
    // call that cannot be cancelled half way, and three in parallel could finish out of order).
    LaunchedEffect(reads) {
        if (reads > 0) delay(BURST_MS)
        apps.value = withContext(io) { InstalledApps.query(ctx) }
    }
    return apps
}

@Composable
private fun AppTile(app: AppEntry, recent: Boolean, picked: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val icon by produceState(InstalledApps.cachedIcon(app.pkg), app.pkg) { if (value == null) value = withContext(InstalledApps.iconDispatcher) { InstalledApps.icon(ctx, app.pkg) } }
    val mark = if (picked) Modifier.border(2.dp, p.cyan, RoundedCornerShape(Radius.Card.dp)) else Modifier       // the tile's own corner radius
    Box(Modifier.fillMaxWidth().height(148.dp).tile().then(mark).tap(onClick)) {
        icon?.let { Image(it, null, Modifier.at(60, 28).size(56.dp)) }
        // up to two lines, 8 px clear of the tile edges; one line sits centred in the two-line slot under the icon
        Box(Modifier.fillMaxWidth().at(0, 90).height(48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Txt(app.label, 19, 23, p.text, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 2)
        }
        if (recent) Diamond(Modifier.at(14, 14).size(10.dp))
        if (picked) Txt("Left", 16, 18, p.cyan, Modifier.at(124, 12), weight = FontWeight.SemiBold)
    }
}

/** While picking: what to tap next, and the last pair to open again in one tap. Right aligned to the 1144 edge like the legend. */
@Composable
private fun SplitHint(first: AppEntry?, lastPair: String?, onLastPair: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(744, 80).size(400.dp, 56.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (first != null) {
            // what to do first, then which app is on the left: a long name used to push the instruction out of the box
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.End) {
                Txt("Now pick the right app", 19, 23, p.text, weight = FontWeight.SemiBold, maxLines = 1)
                Txt("Left: ${first.label}", 17, 21, p.dim, maxLines = 1)
            }
        } else {
            if (lastPair != null) {
                Box(Modifier.height(44.dp).key(border = p.cyan).tap(onLastPair).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Txt(lastPair, 19, 21, p.cyan, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Txt(if (lastPair != null) "or pick two" else "Pick the left app", 19, 21, p.dim)
        }
    }
}

/** Cyan "recent" marker: a 10 px square turned 45 degrees. */
@Composable
private fun Diamond(modifier: Modifier) {
    val c = LocalPalette.current.cyan
    Canvas(modifier) { rotate(45f) { drawRect(c, size = size) } }
}
