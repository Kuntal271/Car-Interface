package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.DriveScore
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripStory
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.ui.theme.pictureLight
import dev.kuntal.cockpit.ui.theme.rememberDrawing
import java.time.ZoneId

/**
 * A finished drive as a postcard from the world it was driven in (its look, saved with it): the picture, the names, and the road,
 * whose hills are how fast the car went, with what happened on it. Everything on it was recorded; what was not is left out.
 */
@Composable
internal fun TripPostcard(t: TripRecord, nowMs: Long, zone: ZoneId, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalPalette provides (drivenIn(t) ?: LocalPalette.current)) { Card(t, nowMs, zone, modifier) }
}

/** The look [t] was driven in, as bright as the look in use now; null when the trip does not know it or this version no longer has it. */
@Composable
internal fun drivenIn(t: TripRecord): Palette? {
    val after = LocalPalette.current.after
    val own by OwnLook.colours.collectAsState()                // My picture's colours follow the picture; the list has only its first ones
    return remember(t.look, after, own) {
        val look = if (t.look == OwnLook.ID) own else Themes.all.firstOrNull { it.id == t.look }?.palette
        look?.let { if (after) it.night() else it }
    }
}

@Composable
private fun Card(t: TripRecord, nowMs: Long, zone: ZoneId, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val u = st.speedUnit
    val day = TripFmt.title(t.startMs, nowMs, zone, st.clock).substringBefore(" \u00B7")
    val stops = remember(t, u) { TripStory.stops(t) { "Top speed \u00B7 ${Fmt.speed(it, u)} ${Units.label(u)}" } }
    val score = remember(t) { DriveScore.of(t) }
    Box(modifier.size(POST_W.dp, POST_H.dp).clip(RoundedCornerShape(Radius.Card.dp))) {
        CardPicture()
        val name = t.ends?.label()
        Txt(name ?: day, 46, 50, p.text, Modifier.at(28, 24).width(560.dp), displayFont(46), FontWeight.SemiBold, maxLines = 1)
        val whenText = listOfNotNull(day.takeIf { name != null }, TripFmt.range(t.startMs, t.endMs, zone, st.clock)).joinToString(" \u00B7 ")
        Txt(whenText, 22, 26, p.text, Modifier.at(28, 80))
        val sums = listOfNotNull(
            "${Fmt.distance(t.distanceKm, u)} ${Fmt.distUnit(u)}", TripFmt.duration(t.durationSec), score?.let { "Score ${it.total}" },
            if (t.demo) "Demo trip" else null,
        )
        Txt(sums.joinToString(" \u00B7 "), 22, 26, p.text, Modifier.at(28, 110), weight = FontWeight.SemiBold)
        Road(t, stops)
        stops.forEachIndexed { i, s ->
            val x = column(i, stops.size)
            Txt(TripFmt.clockAt(t, s.atSec, zone, st.clock), 26, 30, p.text, Modifier.at(x, 532), displayFont(), FontWeight.SemiBold, tnum = true)
            Para(s.words.replace(" \u00B7 ", "\n"), 18, 22, p.text, COLUMN, Modifier.at(x, 564))
        }
    }
}

/** The left edge of column [i] of [n]: the stops share the card's width, however close together they happened. */
private fun column(i: Int, n: Int): Int = SIDE + i * (POST_W - 2 * SIDE) / n

/** The look's picture, darkened where the words and the road are; a look without one has its plain card. */
@Composable
private fun CardPicture() {
    val p = LocalPalette.current
    val scene = homeScene()
    val art = p.skin?.art?.takeIf { scene == null }?.let { rememberDrawing(it.figures.wide) }
    val light = pictureLight()
    Canvas(Modifier.fillMaxSize()) {
        drawRect(p.s2)
        scene?.back?.let { filling(it, light = light) }
        scene?.fore?.let { filling(it, light = light) }
        art?.let { filling(it, light = light) }
        if (scene != null || art != null) {
            drawRect(Brush.verticalGradient(0f to p.bg.copy(alpha = .86f), TOP_CLEAR to p.bg.copy(alpha = .5f), TOP_CLEAR * 1.5f to Color.Transparent))
            drawRect(Brush.verticalGradient(FOOT_FROM to Color.Transparent, FOOT_DARK to p.bg.copy(alpha = .84f), 1f to p.bg.copy(alpha = .92f)))
        }
    }
}

/** The road over the drive's own hills, a mark for each stop where it happened, and a line from each down to its words. */
@Composable
private fun Road(t: TripRecord, stops: List<TripStory.Stop>) {
    val p = LocalPalette.current
    val hills = remember(t) { TripStory.road(t, POINTS) }
    fun x(share: Float) = SIDE + share * (POST_W - 2 * SIDE)
    fun y(share: Float) = ROAD_Y - hills[(share * (hills.size - 1)).toInt().coerceIn(0, hills.size - 1)] * HILL
    fun share(s: TripStory.Stop) = if (t.durationSec <= 0) 0f else s.atSec / t.durationSec.toFloat()
    Canvas(Modifier.fillMaxSize().drawWithCache {
        val d = 1.dp.toPx()
        val way = Path().apply {
            moveTo(0f, y(0f) * d)
            for (i in hills.indices) { val k = i / (hills.size - 1f); lineTo(x(k) * d, y(k) * d) }
            lineTo(size.width, y(1f) * d)
        }
        val ground = Path().apply { addPath(way); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        val dashes = Stroke(2.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12 * d, 12 * d)))
        onDrawBehind {
            drawPath(ground, p.bg.copy(alpha = .55f))
            drawPath(way, p.bg, style = Stroke(20 * d, cap = StrokeCap.Round))
            drawPath(way, p.s3, style = Stroke(15 * d, cap = StrokeCap.Round))
            drawPath(way, p.text.copy(alpha = .8f), style = dashes)
            stops.forEachIndexed { i, s ->
                val at = Offset(x(share(s)) * d, y(share(s)) * d)
                val to = Offset((column(i, stops.size) + 9) * d, 526 * d)
                drawLine(p.text.copy(alpha = .55f), at, Offset(to.x, to.y - 12 * d), 1.5f * d)
                drawLine(p.text.copy(alpha = .55f), Offset(to.x, to.y - 12 * d), to, 1.5f * d)
            }
        }
    }) {}
    stops.forEach { s ->
        val icon = when (s.kind) {
            TripStory.Kind.SetOff -> Ic.Car
            TripStory.Kind.LongestStop -> Ic.Clock
            TripStory.Kind.TopSpeed -> Ic.Gauge
            TripStory.Kind.Arrived -> Ic.Flag
        }
        Box(Modifier.at(x(share(s)).toInt() - MARK / 2, y(share(s)).toInt() - MARK / 2).size(MARK.dp)) {
            Canvas(Modifier.fillMaxSize()) { drawCircle(p.bg); drawCircle(p.accent, size.minDimension / 2 - 3.dp.toPx()) }
            Icon(icon, 20, p.onAccent, Modifier.at((MARK - 20) / 2, (MARK - 20) / 2))
        }
    }
}

private const val POST_W = 626
private const val POST_H = 620
private const val SIDE = 32
private const val COLUMN = 134
private const val ROAD_Y = 470f
private const val HILL = 96f
private const val POINTS = 72
private const val MARK = 38
private const val TOP_CLEAR = .24f
private const val FOOT_FROM = .5f
private const val FOOT_DARK = .8f
