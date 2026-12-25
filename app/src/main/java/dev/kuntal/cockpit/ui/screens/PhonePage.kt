package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.CallPhase
import dev.kuntal.cockpit.data.PhoneDemo
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.minHit
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.components.tapOrHold
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.PhoneIndex
import dev.kuntal.cockpit.voice.core.PhoneRow

/** The call going on: who (null: Cockpit does not know, it was not placed here) and whether it still rings for the driver to answer. */
data class CallNow(val phase: CallPhase, val who: String?)

/** What the Phone screen shows. [book]: null while the phone book is read; [mayRead]: contacts are allowed; [covered]: calls cover Cockpit. */
class PhoneView(val book: PhoneIndex?, val mayRead: Boolean, val call: CallNow?, val covered: Boolean)

/** What the Phone screen's taps do. */
interface PhoneActs {
    fun call(number: String)
    fun end()
    fun answer()
    /** The phone's own calling app: only ever by this button. */
    fun phoneApp()
    fun allowContacts()
    /** Android's page for "Show over other apps". */
    fun allowFront()
}

/**
 * Phone: the unit's own contacts and a keypad that both dials and finds a name, so nothing is typed on a keyboard and the phone's
 * calling app never has to cover Cockpit. A call going on takes the top of the list, with End.
 */
@Composable
fun PhonePage(view: PhoneView, acts: PhoneActs, modifier: Modifier = Modifier) {
    var keyed by rememberSaveable { mutableStateOf("") }
    Box(modifier.fillMaxSize()) {
        KeypadCard(keyed, { keyed = it }) { if (keyed.any(Char::isDigit)) { acts.call(keyed); keyed = "" } }
        view.call?.let { CallCard(it, acts) }
        val top = if (view.call != null) LIST_IN_CALL else LIST_TOP
        val bottom = if (view.covered) LIST_ABOVE_NOTE else LIST_BOTTOM
        Box(Modifier.at(RIGHT_X, top).size(RIGHT_W.dp, (bottom - top).dp).card()) {
            when {
                !view.mayRead -> NoContacts(acts::allowContacts)
                view.book == null -> ListLine("Reading your contacts")
                view.book.rows.isEmpty() -> ListLine("No contacts on this unit yet")
                else -> Contacts(view.book, keyed, acts::call)
            }
        }
        if (view.covered) FrontNote(acts::allowFront)
    }
}

@Composable
private fun KeypadCard(keyed: String, onKeys: (String) -> Unit, onCall: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(25, 80).size(468.dp, 695.dp).card()) {
        if (keyed.isEmpty()) Txt("Name or number", 30, 36, p.dim, Modifier.at(21, 38), CockpitFonts.Condensed)
        else Txt(keyed, 46, 54, p.text, Modifier.at(21, 29).width(350.dp), CockpitFonts.Condensed, FontWeight.SemiBold, tnum = true)
        if (keyed.isNotEmpty()) DeleteKey(389, 28) { onKeys(PhoneDemo.key(keyed, '<')) }
        Keypad(left = 15, top = 110, plus = keyed.isEmpty()) { onKeys(PhoneDemo.key(keyed, it)) }
        PillBtn(15, 512, 438, "Call", onCall, h = 160, ic = Ic.Phone, primary = true, enabled = keyed.any(Char::isDigit), size = 28)
    }
}

/** Backspace: one digit, 76 px to hit. */
@Composable
internal fun DeleteKey(x: Int, y: Int, onTap: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(x, y).size(62.dp, 56.dp).minHit().tap(true, label = "Delete digit", onClick = onTap), contentAlignment = Alignment.Center) {
        Box(Modifier.size(62.dp, 56.dp).background(p.chip, RoundedCornerShape(Radius.Card.dp)), contentAlignment = Alignment.Center) {
            Icon(Ic.Backspace, 26, p.text)
        }
    }
}

/** The twelve keys, from [left], [top]. Holding 0 gives the "+" under it while a number may still begin with one ([plus]). */
@Composable
internal fun Keypad(left: Int, top: Int, plus: Boolean, onKey: (Char) -> Unit) {
    val p = LocalPalette.current
    KEYS.forEachIndexed { i, (d, l) ->
        val x = left + 149.5f * (i % 3)
        val hold = { onKey('+') }.takeIf { d == '0' && plus }
        Box(
            Modifier.at(x.toInt(), top + 97 * (i / 3)).size(139.dp, 84.dp)
                .background(p.chip, RoundedCornerShape(Radius.Card.dp)).tapOrHold("Plus", hold) { onKey(d) },
            contentAlignment = Alignment.Center,
        ) {
            Txt(d.toString(), 44, 44, p.text, Modifier.at(0, -14), CockpitFonts.Condensed, FontWeight.Bold, align = TextAlign.Center)
            if (l.isNotEmpty()) Txt(l, 18, 22, p.dim, Modifier.at(0, 24), align = TextAlign.Center)
        }
    }
}

private val KEYS = listOf(
    '1' to "", '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ",
    '*' to "", '0' to "+", '#' to "",
)

@Composable
private fun CallCard(call: CallNow, acts: PhoneActs) {
    val p = LocalPalette.current
    val ringing = call.phase == CallPhase.Ringing
    Box(Modifier.at(RIGHT_X, 80).size(RIGHT_W.dp, 204.dp).card()) {
        Icon(Ic.Phone, 30, p.cyan, Modifier.at(24, 30))
        val who = call.who ?: if (ringing) "Incoming call" else "On a call"
        Txt(who, 36, 44, p.text, Modifier.at(70, 22).width(530.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        if (ringing) {
            PillBtn(24, 88, 282, "Answer", acts::answer, h = 92, ic = Ic.Phone, primary = true)
            EndButton(322, 282, "Decline", acts::end)
        } else {
            EndButton(24, 360, "End call", acts::end)
            PillBtn(400, 88, 202, "Phone app", acts::phoneApp, h = 92)
        }
    }
}

@Composable
private fun EndButton(x: Int, w: Int, label: String, onTap: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(x, 88).size(w.dp, 92.dp).background(p.warn, RoundedCornerShape(Radius.Key.dp)).tap(onTap),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) { Icon(Ic.Phone, 28, p.onWarn, Modifier.rotate(135f)); Txt(label, 23, 28, p.onWarn, weight = FontWeight.SemiBold) }
}

@Composable
private fun Contacts(book: PhoneIndex, keyed: String, onCall: (String) -> Unit) {
    val found = remember(book, keyed) { book.find(keyed) }
    val list = rememberLazyListState()
    LaunchedEffect(keyed) { list.scrollToItem(0) }             // the best match is at the top, wherever the list was
    if (found.isEmpty()) { ListLine("No name or number like that. Call rings it."); return }
    LazyColumn(Modifier.fillMaxSize(), list) { items(found) { ContactRow(it) { onCall(it.number) } } }
}

/** The whole row rings: 80 px high, nothing small to aim at. */
@Composable
private fun ContactRow(row: PhoneRow, onCall: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(RIGHT_W.dp, 80.dp).tap(true, label = "Call ${row.name}", onClick = onCall)) {
        Txt(row.name, 24, 29, p.text, Modifier.at(24, 14).width(460.dp), weight = FontWeight.SemiBold)
        val line = (if (row.starred) "Favourite \u00B7 " else "") + "${kind(row.type)} \u00B7 ${row.number}"
        Txt(line, 19, 23, p.dim, Modifier.at(24, 44).width(460.dp), weight = FontWeight.Normal)
        Box(Modifier.at(546, 12).size(56.dp).background(p.s2, CircleShape).key(border = p.blue), contentAlignment = Alignment.Center) {
            Icon(Ic.Phone, 26, p.blue)
        }
        Box(Modifier.at(24, 79).size((RIGHT_W - 48).dp, 1.dp).background(p.hairSoft))
    }
}

private fun kind(type: NumberType) = when (type) {
    NumberType.Mobile -> "Mobile"
    NumberType.Work -> "Work"
    NumberType.Home -> "Home"
    NumberType.Other -> "Phone"
}

@Composable
private fun ListLine(text: String) = Txt(text, 23, 28, LocalPalette.current.dim, Modifier.at(24, 28).width((RIGHT_W - 48).dp), maxLines = 2)

@Composable
private fun NoContacts(onAllow: () -> Unit) {
    ListLine("Allow Contacts to see your people here and call them with one tap.")
    PillBtn(24, 104, 240, "Allow", onAllow, h = 76, primary = true)
}

/** Without "Show over other apps" Android keeps Cockpit behind the phone's call screen: said where calls are made, with its fix. */
@Composable
private fun FrontNote(onAllow: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(RIGHT_X, LIST_ABOVE_NOTE + 12).size(RIGHT_W.dp, 100.dp).card()) {
        Txt(
            "The phone's call screen covers Cockpit until you allow \u201CShow over other apps\u201D.", 20, 26, p.text,
            Modifier.at(24, 24).width(410.dp), maxLines = 2,
        )
        PillBtn(462, 12, 140, "Allow", onAllow, h = 76, primary = true)
    }
}

private const val RIGHT_X = 518
private const val RIGHT_W = 626
private const val LIST_TOP = 80
private const val LIST_IN_CALL = 296
private const val LIST_BOTTOM = 775
private const val LIST_ABOVE_NOTE = 663
