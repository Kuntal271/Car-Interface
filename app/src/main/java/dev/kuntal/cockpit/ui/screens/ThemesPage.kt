package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemeSchedule
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.ownPicture
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.rememberSmallDrawing
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

/** What a tap on a look sets: the look by day, the one after sunset, or the looks a new day picks from. */
internal enum class ThemeEdit(val label: String) { Day("By day"), Night("After sunset"), Daily("Each day") }

/**
 * Settings > Display > Themes: every look as a small picture of itself, in its own colours and lettering, three to a row. Above them,
 * what a tap sets (night round S13, S26): the look by day (the page stays open, so looks can be compared), the look after sunset
 * (tapped again: the same as by day), or a new look each day from the ticked ones. Picking a day look by hand turns "each day" off and
 * says so. An id this version does not know shows (and draws) the default.
 */
@Composable
internal fun ThemesPage(s: Settings, set: ((Settings) -> Settings) -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val shown = ThemeChoices.resolve(s.theme)
    val own = ownPicture(PictureSlot.Screen)
    var edit by rememberSaveable { mutableStateOf(ThemeEdit.Day) }
    var trouble by remember { mutableStateOf<String?>(null) }
    val dayPick: (ThemeId) -> Unit = { id ->
        if (s.themePlan.daily) trouble = DAILY_OFF
        set { it.copy(theme = id, themePlan = it.themePlan.copy(daily = false)) }
    }
    val pick = rememberOwnPick { ok -> trouble = if (ok) null else NOT_A_PICTURE; if (ok) dayPick(ThemeId(OwnLook.ID)) }
    val pool = ThemeSchedule.pool(s.themePlan, ThemeChoices.all.map { it.id }, OwnLook.ID).toSet()
    fun picked(id: ThemeId) = when (edit) {
        ThemeEdit.Day -> when {
            // with "each day" on, My picture is not the look in use even when it is the one kept: a tap picks it, like any other
            id.id != OwnLook.ID || (own != null && (id != shown.id || s.themePlan.daily)) -> dayPick(id)
            else -> trouble = if (pick(PictureSlot.Screen)) null else NO_CHOOSER          // none yet, or a second tap: choose one
        }
        else -> set { ThemeDays.picked(edit, it, pool, id) }
    }
    Box(Modifier.at(X, MODES_Y)) { Chips(ThemeEdit.entries, edit, { it.label }) { edit = it; trouble = null } }
    ThemeLine(edit, s, shown, trouble) { set { it.copy(themePlan = it.themePlan.copy(daily = !it.themePlan.daily)) } }
    val marked: (ThemeChoice) -> Boolean = { t -> ThemeDays.marked(edit, s, pool, t.id, today()) }
    val start = rememberLazyGridState(initialFirstVisibleItemIndex = (ThemeChoices.all.indexOf(shown) / COLUMNS * COLUMNS - COLUMNS).coerceAtLeast(0))
    KeepInView(start, ThemeChoices.all.indexOfFirst { it.id == shown.id })
    LazyVerticalGrid(
        GridCells.Fixed(COLUMNS), Modifier.at(X, TOP).size(708.dp, (776 - TOP - 6).dp), state = start,
        horizontalArrangement = Arrangement.spacedBy(GAP.dp), verticalArrangement = Arrangement.spacedBy(GAP.dp),
    ) {
        items(ThemeChoices.all, key = { it.id.id }) { t -> ThemeCard(t, marked(t)) { picked(t.id) } }
    }
}

private fun today(): LocalDate = LocalDate.now()

/** The line above the looks (or what went wrong), and with "each day" its switch. */
@Composable
private fun ThemeLine(edit: ThemeEdit, s: Settings, shown: ThemeChoice, trouble: String?, flipDaily: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val daily = edit == ThemeEdit.Daily
    Txt(trouble ?: ThemeDays.line(edit, s, shown, today()), 18, 22, if (trouble == null) p.dim else p.warn,
        Modifier.at(X, LINE_Y).width((if (daily) LINE_W_SHORT else 708).dp), maxLines = 2)
    val on = s.themePlan.daily
    if (daily) PillBtn(X + 708 - ON_W, LINE_Y - 10, ON_W, if (on) "Turn off" else "Turn on", flipDaily, h = 44, size = 18, primary = !on)
}

/** The words above the looks, and the ticks of "each day": pure, for tests. */
internal object ThemeDays {
    /** A tap on [id] after sunset (again: the same look as by day) or among the looks of "each day" (ticks it). */
    fun picked(edit: ThemeEdit, s: Settings, pool: Set<ThemeId>, id: ThemeId): Settings = when (edit) {
        ThemeEdit.Night -> s.copy(themePlan = s.themePlan.copy(night = id.takeUnless { id == s.themePlan.night }))
        ThemeEdit.Daily -> s.copy(themePlan = s.themePlan.copy(days = tick(pool, id).map { it.id }.toSet()))
        ThemeEdit.Day -> s.copy(theme = id, themePlan = s.themePlan.copy(daily = false))
    }

    /** The marked looks: the one by day now, the one after sunset, or the ticked ones. */
    fun marked(edit: ThemeEdit, s: Settings, pool: Set<ThemeId>, id: ThemeId, day: LocalDate): Boolean = when (edit) {
        ThemeEdit.Day -> id == ThemeChoices.now(s, false, day).id
        ThemeEdit.Night -> id == s.themePlan.night
        ThemeEdit.Daily -> id in pool
    }

    /** [pool] with [id] ticked or unticked; the last tick stays (a day must have a look to pick). */
    fun tick(pool: Set<ThemeId>, id: ThemeId): Set<ThemeId> = if (id in pool) (pool - id).ifEmpty { pool } else pool + id

    fun line(edit: ThemeEdit, s: Settings, shown: ThemeChoice, day: LocalDate): String = when (edit) {
        ThemeEdit.Day -> if (s.themePlan.daily) "Today: ${ThemeChoices.now(s, false, day).name}, from your ticked looks. Picking one turns that off"
            else shown.about
        ThemeEdit.Night -> "After sunset: " + (s.themePlan.night?.let { ThemeChoices.resolve(it).name } ?: "the same look") +
            ". Tap a look; tap it again for the same look"
        ThemeEdit.Daily -> if (s.themePlan.daily) "On. Today: ${ThemeChoices.now(s, false, day).name}, another tomorrow. Tick the ones to pick from"
            else "Off. A new look each morning, from the ones ticked"
    }
}

/** A theme picked by voice ("next theme") may be off the page: its card, the one [at], comes into view. One tapped is there already. */
@Composable
private fun KeepInView(grid: LazyGridState, at: Int) = LaunchedEffect(at) {
    if (grid.layoutInfo.visibleItemsInfo.let { on -> on.isNotEmpty() && on.none { it.index == at } }) grid.scrollToItem(at / COLUMNS * COLUMNS)
}

/** The look in use on the Display page: its picture, its name in its own lettering, and the way to the others. */
@Composable
internal fun ThemeNow(current: ThemeId, x: Int, y: Int, open: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val t = ThemeChoices.resolve(current)
    Box(Modifier.at(x, y).size(204.dp, NOW_H.dp).tap(onClick = open)) { ThemeThumb(t, Modifier.fillMaxSize()) }
    Txt("Theme", 18, 22, p.dim, Modifier.at(x + 224, y + 4))
    Txt(t.name, 30, 36, p.text, Modifier.at(x + 224, y + 28).width(290.dp), t.palette.skin?.font ?: CockpitFonts.Condensed, FontWeight.SemiBold)
    Txt(t.about, 17, 21, p.dim, Modifier.at(x + 224, y + 72).width(290.dp), maxLines = 2)
    PillBtn(x + 538, y + 26, 170, "All ${ThemeChoices.all.size} themes", open, size = 20)
}

@Composable
private fun ThemeCard(t: ThemeChoice, on: Boolean, onClick: () -> Unit) {
    val c = t.palette
    val mark = LocalPalette.current.cyan
    Box(Modifier.tap(onClick).fillMaxWidth().height((PIC_H + NAME_H).dp).background(c.s1)) {
        ThemeThumb(t, Modifier.fillMaxWidth().height(PIC_H.dp))
        Txt(t.name, 23, 28, c.text, Modifier.offset(y = (PIC_H + 9).dp).padding(start = 12.dp).width(if (on) 170.dp else 200.dp),
            c.skin?.font ?: CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 1)
        if (on) {
            Icon(Ic.Check, 24, c.cyan, Modifier.offset(x = 192.dp, y = (PIC_H + 11).dp))
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.dp.toPx()
                drawRoundRect(mark, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(2.dp.toPx()), style = Stroke(w))
            }
        }
    }
}

/** A look in miniature: its own picture, or for a look drawn in code its backdrop with a small dial. */
@Composable
private fun ThemeThumb(t: ThemeChoice, modifier: Modifier = Modifier) {
    val c = t.palette
    val art = c.skin?.art
    val scene = c.skin?.scene
    val img = (scene?.back ?: art?.figures?.wide)?.let { rememberSmallDrawing(it) }
    val hero = scene?.fore?.let { rememberSmallDrawing(it) }
    val behind = c.skin?.backdrop
    val own = ownPicture(PictureSlot.Screen).takeIf { t.id.id == OwnLook.ID }
    Box(modifier.background(c.bg).clipToBounds()) {
        if (behind != null) Box(Modifier.fillMaxSize().drawWithCache { val draw = with(behind) { behind(c) }; onDrawBehind { draw() } })
        Canvas(Modifier.fillMaxSize()) {
            if (own != null) filling(own)
            else if (art == null && scene == null) miniDial(c)
            else if (img != null) {
                // fills the box; what is cut goes from the top and bottom alike
                val k = max(size.width / img.width, size.height / img.height)
                val w = (img.width * k).roundToInt(); val h = (img.height * k).roundToInt()
                val at = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt())
                clipRect {
                    drawImage(img, dstOffset = at, dstSize = IntSize(w, h))
                    hero?.let { drawImage(it, dstOffset = at, dstSize = IntSize(w, h)) }
                }
            }
        }
    }
}

private fun DrawScope.miniDial(c: Palette) {
    val r = size.height * .36f; val mid = Offset(size.width * .5f, size.height * .56f); val band = Stroke(r * .16f, cap = StrokeCap.Butt)
    val box = Size(r * 2, r * 2); val at = Offset(mid.x - r, mid.y - r)
    drawArc(c.unlit, 140f, 260f, false, at, box, style = band)
    drawArc(c.cyan, 140f, 150f, false, at, box, style = band)
    drawArc(c.warn, 370f, 30f, false, at, box, style = band)
    rotate(290f, mid) { drawLine(c.accent, mid + Offset(r * .35f, 0f), mid + Offset(r * 1.12f, 0f), r * .1f) }
    drawRect(c.accent, Offset(size.width * .5f - r * .4f, mid.y + r * .55f), Size(r * .8f, r * .2f))
}

private const val X = 412
private const val TOP = 236
private const val MODES_Y = 132
private const val LINE_Y = 196
private const val LINE_W_SHORT = 540
private const val ON_W = 150
private const val DAILY_OFF = "\u201cEach day\u201d is now off: this look stays"
private const val COLUMNS = 3
private const val GAP = 12
private const val PIC_H = 136
private const val NAME_H = 46
internal const val NOW_H = 116
