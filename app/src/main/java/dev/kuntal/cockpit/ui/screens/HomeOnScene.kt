package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.ui.components.ScenePicture
import dev.kuntal.cockpit.ui.components.SegBar
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.settleRpm
import dev.kuntal.cockpit.ui.components.smoothed
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.SceneLayout

/** Home on a picture that fills the screen: no cards, the readings stand in the picture where [HomeScene.layout] left them room. */
@Composable
internal fun HomeOnScene(scene: HomeScene, h: SceneHome) = Box(Modifier.fillMaxSize()) {
    ScenePicture(scene, between = if (scene.layout != SceneLayout.Halo) null else { { Layer { SceneRing(h, 586, 400, RING) } } })
    when (scene.layout) {
        SceneLayout.Leap -> LeapHome(h)
        SceneLayout.Halo -> HaloHome(h)
        SceneLayout.Vista -> VistaHome(h)
    }
}

/** Tiles down the left, music under them, the dial at the top right, readings below it, shortcuts along the foot. */
@Composable
private fun LeapHome(h: SceneHome) = Box(Modifier.fillMaxSize()) {
    val readings = rememberReadings(h)
    StaticLayer {
        h.home.tiles.forEachIndexed { i, t -> SceneTile(h, t, Spot(24, 84 + i * 82, 270, 70)) }
        SceneMusic(h, 24, 560, 430)
        Links(h.home.links, h.does.act, h.does.pair, List(LINKS) { Spot(486 + it * 134, 692, 128, 92) })
        SceneDialFace(LEAP_DIAL)
    }
    Layer { SceneDialArc(h, LEAP_DIAL) }
    Layer {
        SceneDialSpeed(h, LEAP_DIAL)
        SceneProgress(h, 24, 664, 430)
        SceneReading(h, readings[0], 812, 478, 334)
        for (i in 1..2) SceneReading(h, readings[i], 812, 508 + i * 56, 334)
    }
}

/** Three and two; the third is the widest, for "Diagnostics". */
private val ROUND_THE_FOOT = listOf(884 to 78, 962 to 78, 1040 to 108, 926 to 88, 1018 to 88).mapIndexed { i, (x, w) -> Spot(x, 584 + i / 3 * 100, w, 92) }

/** The ring round the hero; speed and music on its left, everything else on its right. */
@Composable
private fun HaloHome(h: SceneHome) = Box(Modifier.fillMaxSize()) {
    val readings = rememberReadings(h)
    StaticLayer {
        h.home.tiles.forEachIndexed { i, t -> SceneTile(h, t, Spot(900, 84 + i * 80, 246, 68)) }
        SceneMusic(h, 24, 556, 300)
        Links(h.home.links, h.does.act, h.does.pair, ROUND_THE_FOOT)
    }
    Layer {
        SceneSpeed(h, 24, 232, 170, unitBelow = true)
        SceneTrip(h, 28, 318)
        SceneProgress(h, 24, 660, 300)
        SceneReading(h, readings[0], 900, 336, 246)
        for (i in 1..2) SceneReading(h, readings[i], 900, 366 + i * 58, 246)
    }
}

/** The speed high in the sky with the revs as one long stroke under it; music and readings, then eight keys, along the foot. */
@Composable
private fun VistaHome(h: SceneHome) = Box(Modifier.fillMaxSize()) {
    val st = LocalSettings.current
    val readings = rememberReadings(h)
    val m = h.content.media
    StaticLayer {
        if (m == null) VistaQuiet(h) else {
            HomeCover(m.art, Modifier.at(24, 604).size(72.dp))
            SongTitle(m, 112, 600, 206)
            SceneKeys(h, m.playing, 330, 606, 62, 66)
        }
        h.home.tiles.forEachIndexed { i, t -> SceneTile(h, t, Spot(24 + i * 184, 702, 174, 78)) }
        Links(h.home.links, h.does.act, h.does.pair, List(LINKS) { Spot(584 + it * 114, 694, 108, 92) })
    }
    Layer {
        SceneSpeed(h, 30, 256, 210)
        if (st.carData) RevStroke(h)
        SceneTrip(h, 34, 344)
        SceneProgress(h, 24, 682, 516)
        for (i in 0..2) SceneBlock(h, readings[i], 600 + i * 190, 598, 180)
    }
}

@Composable
private fun RevStroke(h: SceneHome) {
    val st = LocalSettings.current
    val rpm = smoothed(.06f, settleRpm(st.tachMaxRpm)) { (h.s.value.sample?.rpm ?: 0.0).toFloat() }
    SegBar(REVS, 16.dp, Modifier.at(34, 284).width(430.dp), litCount = { Fmt.lit((rpm.value / st.tachMaxRpm).toDouble().coerceIn(0.0, 1.0), REVS) })
}

@Composable
private fun VistaQuiet(h: SceneHome) {
    val p = LocalPalette.current
    val blind = h.content.mediaAccess
    Box(Modifier.at(24, 600).size(520.dp, 84.dp).tap { if (blind) h.does.act(HomeAction.AllowMedia) else h.does.openMedia() }) {
        Txt(if (blind) "Allow music access" else "Nothing playing", 38, 44, p.text, Modifier.width(520.dp), CockpitFonts.Condensed, FontWeight.Medium)
        Txt((if (blind) "To show and control what plays" else "Open Media, or ask Meg for a song") + " \u203A", 22, 27, p.dim, Modifier.at(0, 55).width(520.dp))
    }
}

private const val LINKS = 5
private val LEAP_DIAL = Dial(975, 262, 190)
private const val RING = 334          // the band of the 700 px dial then lies on a radius of 296
private const val REVS = 40
