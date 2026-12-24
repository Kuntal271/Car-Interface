package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette

/**
 * Grow a control's touch area to at least [min] dp each way without moving anything: the layout keeps the size it was given just
 * before this modifier, and the extra area overflows evenly around it (nothing clips it, so it still takes touches). Put it after
 * the size and before [tap]; draw the visible control in a child centred in it.
 */
fun Modifier.minHit(min: Int = MIN_HIT): Modifier = requiredSizeIn(minWidth = min.dp, minHeight = min.dp)

/** Touch floor for anything a driver taps: 76 px of hit area (the visible control may be smaller, 64 and up where it fits). */
const val MIN_HIT = 76

/** How much a disabled control's content fades (on top of the dim colour): visibly off, still readable. */
const val DISABLED_ALPHA = .55f

/** One-of-N pills. The pill is 46 dp; the touch target is 76 high (it overflows the 56 dp layout box, see [minHit]). The selected one is solid in
 * the text colour: a page of settings has many, and the accent is kept for the one thing to press. */
@Composable
fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (o in options) {
            val on = o == selected
            Box(Modifier.height(56.dp).minHit().tapSelect(on, Role.RadioButton) { onSelect(o) }, contentAlignment = Alignment.Center) {
                Row(
                    Modifier.height(46.dp).key(fill = if (on) p.text else p.chip, border = Color.Transparent)
                        .padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Txt(label(o), 20, 24, if (on) p.bg else p.text, weight = FontWeight.SemiBold) }
            }
        }
    }
}

/** - value + control. Both buttons are 64 x 56 with a 76 x 76 touch area; the value is right-aligned next to the + button. */
@Composable
fun Stepper(value: String, unit: String, onMinus: () -> Unit, onPlus: () -> Unit) = Stepper(value, unit, onMinus, onPlus, canMinus = true, canPlus = true)

/** [Stepper] whose - or + is greyed out and inert at the end of its range ([canMinus] / [canPlus] false), so a limit is visible. */
@Composable
fun Stepper(value: String, unit: String, onMinus: () -> Unit, onPlus: () -> Unit, canMinus: Boolean, canPlus: Boolean) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(Ic.Minus, "Decrease", canMinus, onMinus)
        // The unit has a fixed slot, so the values of stacked steppers (rpm, km/h) share one right edge.
        Row(Modifier.width(STEP_VALUE_W.dp), verticalAlignment = Alignment.Bottom) {
            Txt(
                value, 34, 38, p.text, Modifier.weight(1f).alignByBaseline(), CockpitFonts.Condensed, FontWeight.Bold,
                align = TextAlign.End, tnum = true,
            )
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Txt(unit, 23, 28, p.dim, Modifier.width(STEP_UNIT_W.dp).alignByBaseline(), CockpitFonts.Condensed)
            }
        }
        StepButton(Ic.Plus, "Increase", canPlus, onPlus)
    }
}

private const val STEP_VALUE_W = 170
private const val STEP_UNIT_W = 52

@Composable
private fun StepButton(ic: Ic, label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(64.dp, 56.dp).minHit().tap(enabled, label = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(64.dp, 56.dp).key(fill = if (enabled) p.chip else Color.Transparent, border = if (enabled) null else p.hairSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(ic, 22, if (enabled) p.text else p.dim.copy(alpha = DISABLED_ALPHA)) }
    }
}

/**
 * A settings row: title (+ optional help line) on the left, [content] right-aligned, hairline underneath. 72 dp high, 708 wide.
 * Placed at design coordinates by the caller. [helpWidth] keeps a long help line clear of a wide control on the right.
 */
@Composable
fun SettingRow(x: Int, y: Int, title: String, help: String? = null, last: Boolean = false, helpWidth: Int = 460, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Txt(title, 21, 26, p.text, Modifier.at(x, y + if (help == null) 23 else 12), weight = FontWeight.SemiBold)
    if (help != null) Para(help, 18, 22, p.dim, helpWidth, Modifier.at(x, y + 39), FontWeight.Normal)
    Row(Modifier.at(x, y).size(708.dp, 72.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { content() }
    if (!last) Box(Modifier.at(x, y + 71).size(708.dp, 1.dp).background(p.hairSoft))
}

/**
 * An on / off setting: a [SettingRow] with the state in words ("On" / "Off", dim) and a switch on the right, one 76 px touch area
 * for both. It replaces an "On | Off" pair of [Chips], where a selected "Off" was a solid accent pill that read as on, so a page of
 * settings that were off looked all on. TalkBack says the title, "switch" and the state.
 */
@Composable
fun SettingToggle(
    x: Int, y: Int, title: String, on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, help: String? = null, last: Boolean = false,
) {
    val p = LocalPalette.current
    Box(modifier) {
        SettingRow(x, y, title, help, last) {}
        Row(
            Modifier.at(x + 708 - TOGGLE_W, y + 8).size(TOGGLE_W.dp, 56.dp).minHit()
                .tapToggle(on) { onToggle() }.semantics { contentDescription = title },
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(if (on) "On" else "Off", 19, 23, if (on) p.text else p.dim, weight = FontWeight.SemiBold)
            SwitchTrack(on)
        }
    }
}

private const val TOGGLE_W = 150

/** A small heading above a group of rows or cards: 18 SemiBold, dim, slightly tracked. Leave 24 above it and 8 below. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Txt(text, 18, 22, LocalPalette.current.dim, modifier, weight = FontWeight.SemiBold, letterSpacing = 0.04.em)
}

@Composable
fun Label(text: String, color: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Txt(text, 21, 26, color, modifier, weight = FontWeight.SemiBold, align = align)
