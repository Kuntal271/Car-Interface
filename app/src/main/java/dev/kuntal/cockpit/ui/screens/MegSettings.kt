package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.MemoStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.MemoryReplies
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings > Meg: what she says by herself (car alerts, usual trips) and the notes she keeps, each of which can be deleted here as
 * well as by voice ("forget that"). Notes live only on the unit.
 */
@Composable
internal fun MegPage(
    s: Settings, set: ((Settings) -> Settings) -> Unit, notes: MemoStore?, wake: StateFlow<WakeCheck>?, retryWake: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
    WakeRow(wake, retryWake)
    MegRows(s, set)
    NoteList(notes)
}

/**
 * "Hey Meg": whether the listener runs and, if not, why (no model yet, mic held by another app...), a live mic level, and the words
 * it last made out. Saying "Hey Meg" here shows at once whether she heard the phrase and turned it down, or heard nothing.
 */
@Composable
private fun WakeRow(wake: StateFlow<WakeCheck>?, retry: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val c = wake?.collectAsState()?.value ?: WakeCheck()
    Txt("Hey Meg", 21, 26, p.text, Modifier.at(X, WAKE_Y + 10), weight = FontWeight.SemiBold)
    Txt(c.state(), 18, 22, if (c.listening) p.dim else p.warn, Modifier.at(X, WAKE_Y + 38).width(480.dp), maxLines = 1)
    Txt(c.heardLine(), 18, 22, p.dim, Modifier.at(X, WAKE_Y + 62).width(480.dp), maxLines = 1)
    if (c.listening) {
        repeat(WakeCheck.LEVELS) { i ->
            val lit = i < c.level
            Box(Modifier.at(X + METER_X + i * BAR_STEP, WAKE_Y + 30).size(10.dp, 34.dp)
                .background(if (lit) p.accent else p.s2, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
        }
    } else if (c.status != "paused" && c.status != "loading" && c.status != "downloading") {
        PillBtn(X + 512, WAKE_Y + 24, 196, "Try again", retry, h = 48, size = 19)
    }
    Box(Modifier.at(X, WAKE_Y + WAKE_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

@Composable
private fun MegRows(s: Settings, set: ((Settings) -> Settings) -> Unit) = Box(Modifier.fillMaxSize()) {
    SettingRow(X, WAKE_Y + WAKE_H, "Car alerts", "Engine hot, battery, low fuel and new fault codes") {
        Chips(listOf(true, false), s.spokenAlerts, { if (it) "On" else "Off" }) { v -> set { it.copy(spokenAlerts = v) } }
    }
    SettingRow(X, WAKE_Y + WAKE_H + 72, "Usual trips", "Offers the route when you usually leave for a place") {
        Chips(listOf(true, false), s.megRoutines, { if (it) "On" else "Off" }) { v -> set { it.copy(megRoutines = v) } }
    }
}

/** The notes Meg keeps, newest first, each with a delete button; "Forget all" asks for a second tap. */
@Composable
private fun NoteList(notes: MemoStore?) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    var version by remember { mutableIntStateOf(0) }
    var armed by remember { mutableStateOf(false) }
    val list = remember(notes, version) { notes?.all().orEmpty() }
    Txt("Notes", 21, 26, p.text, Modifier.at(X, NOTES_Y), weight = FontWeight.SemiBold)
    Txt("Kept on this unit only", 18, 22, p.dim, Modifier.at(X, NOTES_Y + 28))
    if (list.isNotEmpty()) {
        PillBtn(X + 512, NOTES_Y - 2, 196, if (armed) "Tap to confirm" else "Forget all", {
            if (armed) { notes?.delete(list.map { it.id }.toSet()); version++; armed = false } else armed = true
        }, h = 48, size = 19)
    }
    if (list.isEmpty()) {
        Txt("Nothing yet. Say “remember I parked on level 3”, then ask “where did I park?”", 19, 24, p.dim,
            Modifier.at(X, NOTES_Y + 72).width(700.dp), maxLines = 2)
        return@Box
    }
    val now = System.currentTimeMillis()
    val replies = MemoryReplies(Lang.En)
    list.take(ROWS).forEachIndexed { i, m ->
        val y = NOTES_Y + 68 + ROW_H * i
        Box(Modifier.at(X, y).size(708.dp, 64.dp).background(p.s2, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)))
        Txt(Memory.toYou(m.text, Lang.En).replaceFirstChar { it.uppercase() }, 19, 24, p.text, Modifier.at(X + 18, y + 9).width(560.dp),
            weight = FontWeight.SemiBold, maxLines = 1)
        Txt(replies.ago(now - m.atMs).replaceFirstChar { it.uppercase() }, 17, 20, p.dim, Modifier.at(X + 18, y + 36))
        Box(Modifier.at(X + 644, y).size(64.dp).tap { notes?.delete(setOf(m.id)); version++; armed = false }, contentAlignment = Alignment.Center) {
            Icon(Ic.Close, 22, p.dim)
        }
    }
    if (list.size > ROWS) Txt("And ${list.size - ROWS} more", 18, 22, p.dim, Modifier.at(X, NOTES_Y + 72 + ROW_H * ROWS))
}

private const val X = 412
private const val WAKE_Y = 150
private const val WAKE_H = 96
private const val NOTES_Y = 416
private const val METER_X = 568
private const val BAR_STEP = 14
private const val ROWS = 3
private const val ROW_H = 72
