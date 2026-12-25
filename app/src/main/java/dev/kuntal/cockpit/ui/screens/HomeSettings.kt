package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.HomeContacts
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingToggle
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import kotlinx.coroutines.withContext

/** Which slot of Home is being chosen for. */
private enum class SlotKind(val title: String) { Tile("Big tile"), Link("Shortcut"), Vital("Reading") }

private data class Slot(val kind: SlotKind, val index: Int)

/** The phone book to choose from (id and name), and who the shortcuts shown now mean ([HomeContacts]: the id alone may be out of date). */
private class People(val all: List<Pair<Long, String>>, val shown: Map<Long, String>)

/** One choice in the chooser: its stored id and the words on its pill. */
private data class Choice(val id: String, val label: String)

/**
 * Settings > Home: the three big tiles, the five shortcuts (any screen, or any installed app) and the two readings, each a pill that
 * opens a chooser. "Original layout" puts the design's choice back. Choosing what another slot shows swaps the two (HomeLayout).
 */
@Composable
internal fun HomePage(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    // null while the first read of the app list runs (a unit with no other apps reads an empty list: then "Not installed", not "Loading")
    val read by produceState(InstalledApps.lastQuery.ifEmpty { null }) { value = withContext(InstalledApps.iconDispatcher) { InstalledApps.query(ctx) } }
    val apps = read.orEmpty()
    // the phone book of this unit, for "Call ..." shortcuts: names and ids only, read off main; empty without the contacts permission
    var people by remember { mutableStateOf<People?>(null) }
    LaunchedEffect(s.home.links) {
        people = withContext(InstalledApps.iconDispatcher) {
            val all = if (!ContactsReader.granted(ctx)) emptyList() else ContactsReader.read(ctx).mapNotNull { c -> c.id?.let { it to c.name } }
            People(all, HomeContacts.names(ctx, s.home.links))
        }
    }
    var editing by remember { mutableStateOf<Slot?>(null) }
    // BACK closes the chooser first; registered after the app's own handler, so it wins while the chooser is open
    BackHandler(enabled = editing != null) { editing = null }
    val home = s.home
    Box {
        Txt("Big tiles", 21, 26, p.text, Modifier.at(X, 166), weight = FontWeight.SemiBold)
        home.tiles.forEachIndexed { i, t -> SlotPill(X + 240 * i, 202, 228, t.label) { editing = Slot(SlotKind.Tile, i) } }
        Txt("Shortcuts", 21, 26, p.text, Modifier.at(X, 290), weight = FontWeight.SemiBold)
        home.links.forEachIndexed { i, id ->
            val label = callLabel(id, people) ?: homeLinkLabel(id, read, s.carData)
            SlotPill(X + 144 * i, 326, 132, label, warn = isMissing(id, read) || label == MISSING) {
            editing = Slot(SlotKind.Link, i)
        } }
        if (s.carData) {
            Txt("Readings", 21, 26, p.text, Modifier.at(X, 414), weight = FontWeight.SemiBold)
            home.vitals.forEachIndexed { i, v -> SlotPill(X + 240 * i, 450, 228, v.label) { editing = Slot(SlotKind.Vital, i) } }
        }
        val up = if (s.carData) 0 else VITALS_H          // no readings to choose in Cockpit Lite: the rest moves up
        Txt("Tap a slot to change what Home shows there.", 18, 22, p.dim, Modifier.at(X, 546 - up))
        Txt(HOME_WORK_HELP, 18, 22, p.dim, Modifier.at(X, 568 - up), maxLines = 1)          // night review M9
        PillBtn(X, 590 - up, 260, "Original layout", { set { it.copy(home = HomeLayout.defaultFor(it.carData)) } }, ic = Ic.Repeat)
        // round four: the last drive's music plays again at the start (data/CarryOn.kt); off unless the driver turns it on
        SettingToggle(X, 666 - up, "Carry on with the music at the start", s.carryOnMusic, { set { it.copy(carryOnMusic = !it.carryOnMusic) } },
            help = "Plays what was playing when you last stopped", last = true)
        editing?.let { slot ->
            Chooser(slot, choices(slot.kind, apps, s.carData, people?.all.orEmpty()), current(home, slot), onClose = { editing = null }) { id ->
                set { it.copy(home = pick(it.home, slot, id)) }
                editing = null
            }
        }
    }
}

private const val X = 412
private const val VITALS_H = 124

/** A shortcut's words: the screen's name, the app's name, or (never a piece of the package) loading / not installed. */
/** An app shortcut whose app is gone (once the app list has been read): the one slot that needs action. */
private fun isMissing(id: String, apps: List<AppEntry>?): Boolean =
    apps != null && id.startsWith(HomeLayout.APP) && apps.none { it.pkg == id.removePrefix(HomeLayout.APP) }

/** "Missing" rather than "Not installed": the 132 px pill cut that to "Not instal…". */
internal fun homeLinkLabel(id: String, apps: List<AppEntry>?, car: Boolean = true): String =
    HomeLink.entries.firstOrNull { it.name == id }?.label(car)
        ?: id.removePrefix(HomeLayout.APP).let { pkg ->
            apps?.firstOrNull { it.pkg == pkg }?.label ?: if (apps == null) "Loading\u2026" else "Missing"
        }

private fun choices(kind: SlotKind, apps: List<AppEntry>, car: Boolean, people: List<Pair<Long, String>>): List<Choice> = when (kind) {
    SlotKind.Tile -> HomeTile.choices(car).map { Choice(it.name, it.label) }
    SlotKind.Vital -> HomeVital.entries.map { Choice(it.name, it.label) }
    SlotKind.Link -> HomeLink.choices(car).map { Choice(it.name, it.label(car)) } +
        apps.filter { HomeLayout.validLink(HomeLayout.APP + it.pkg) }.distinctBy { it.pkg }.map { Choice(HomeLayout.APP + it.pkg, it.label) } +
        people.map { (id, name) -> Choice(HomeLayout.CALL + id, "Call $name") }
}

/** A "Call ..." shortcut's words: the contact's name, or "Missing" once the phone book was read and the contact is gone. */
private fun callLabel(id: String, people: People?): String? {
    val contact = HomeLayout.callId(id) ?: return null
    if (people == null) return "Loading\u2026"
    val name = people.shown[contact] ?: people.all.firstOrNull { it.first == contact }?.second
    return name?.let { "Call $it" } ?: MISSING
}

private const val MISSING = "Missing"

private fun current(home: HomeLayout, slot: Slot): String = when (slot.kind) {
    SlotKind.Tile -> home.tiles[slot.index].name
    SlotKind.Link -> home.links[slot.index]
    SlotKind.Vital -> home.vitals[slot.index].name
}

private fun pick(home: HomeLayout, slot: Slot, id: String): HomeLayout = when (slot.kind) {
    SlotKind.Tile -> HomeTile.entries.firstOrNull { it.name == id }?.let { home.withTile(slot.index, it) } ?: home
    SlotKind.Link -> if (HomeLayout.validLink(id)) home.withLink(slot.index, id) else home
    SlotKind.Vital -> HomeVital.entries.firstOrNull { it.name == id }?.let { home.withVital(slot.index, it) } ?: home
}

@Composable
private fun SlotPill(x: Int, y: Int, w: Int, label: String, warn: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    val pill = if (warn) Modifier.key(fill = p.s2, border = p.warn.copy(alpha = .6f)) else Modifier.key(fill = p.s2)
    Box(Modifier.at(x, y).size(w.dp, 56.dp).then(pill).tap(onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Txt(label, 19, 23, if (warn) p.warn else p.text, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1)
    }
}

/** The choices for one slot, over the detail card: the current one is filled; any other replaces it. */
@Composable
private fun Chooser(slot: Slot, options: List<Choice>, current: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(388, 80).size(756.dp, 696.dp).card().tap {}) {
        Txt("${slot.kind.title} ${slot.index + 1} shows…", 32, 36, p.text, Modifier.at(24, 18), CockpitFonts.Condensed, FontWeight.SemiBold)
        Box(Modifier.at(684, 12).size(56.dp).tap(onClose), contentAlignment = Alignment.Center) { Icon(Ic.Close, 26, p.dim) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(4), modifier = Modifier.at(24, 84).size(708.dp, 592.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(options, key = { it.id }) { c ->
                val on = c.id == current
                Box(
                    Modifier.fillMaxWidth().height(56.dp).key(fill = if (on) p.text else p.s2, border = if (on) Color.Transparent else p.hair)
                        .tap { onPick(c.id) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(
                        c.label, 18, 22, if (on) p.bg else p.text, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold,
                        align = TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Where the saved places are, for the owner who never opens the map's search (night review M9). */
internal const val HOME_WORK_HELP = "Saved Home and Work are one tap away on the Maps screen."
