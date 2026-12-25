package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.shell.ShowsVolumeSlider
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.data.Artwork
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.ui.components.AlbumArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The player's own cover when it sent one with this track, else the drawn placeholder: never the previous track's cover (the cover
 * travels in the track's own MediaState). Read through a derived state, so a position tick does not redraw it. [corner] in px.
 */
@Composable
internal fun Cover(st: State<MediaState?>, modifier: Modifier = Modifier, corner: Int = COVER_CORNER) {
    val art by remember { derivedStateOf { st.value?.art } }
    val image = remember(art) { art?.let(::coverBitmap) }
    if (image == null) AlbumArt(modifier)
    else Image(image, contentDescription = null, modifier.clip(RoundedCornerShape(corner.dp)), contentScale = ContentScale.Crop)
}

/** Plain pixels to a drawable image; null for pixels Android will not take (never a crash on a player screen). */
private fun coverBitmap(a: Artwork): ImageBitmap? = try {
    android.graphics.Bitmap.createBitmap(a.argb, a.width, a.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
} catch (_: IllegalArgumentException) { null }

/**
 * A song bar the driver can drag: [frac] for the bar (the dragged place while a seek is on its way, so the knob does not snap
 * back), [onFrac] for its touches. A drag reports every move; the player gets one seek once the finger rests [SETTLE_MS], sized with
 * the track playing then, never dozens a second over IPC. A live stream or a player without seeking takes none.
 */
@Stable
internal class SeekBar(private val st: State<MediaState?>, private val media: MediaSource, private val scope: CoroutineScope) {
    private var pending: Job? = null
    val dragged: MutableState<Float?> = mutableStateOf(null)
    val frac: () -> Float = { dragged.value ?: st.value?.progress?.toFloat() ?: 0f }
    /** The elapsed time to print: the dragged place while a finger moves the knob, else the player's position (night M18). */
    val sec: () -> Int = {
        val s = st.value
        val d = dragged.value
        if (d != null && s != null) (d * (s.track?.durationSec ?: 0)).toInt() else s?.positionSec ?: 0
    }
    val onFrac: (Float) -> Unit = { f ->
        if (st.value?.canSeek == true) {
            dragged.value = f
            pending?.cancel()
            pending = scope.launch {
                delay(SETTLE_MS)
                st.value?.takeIf { it.canSeek }?.track?.let { media.seekTo((f * it.durationSec).toInt()) }
                delay(SHOW_MS); dragged.value = null
            }
        }
    }

    /** A new track: no seek and no knob left over from the old one. */
    fun reset() { pending?.cancel(); pending = null; dragged.value = null }

    companion object {
        const val SETTLE_MS = 150L
        /** How long the dragged place stays drawn after the seek went out, while the player answers with its new position. */
        const val SHOW_MS = 600L
    }
}

@Composable
internal fun rememberSeekBar(media: MediaSource, st: State<MediaState?>): SeekBar {
    val scope = rememberCoroutineScope()
    val bar = remember(media) { SeekBar(st, media, scope) }
    val track by remember { derivedStateOf { st.value?.track } }
    LaunchedEffect(track) { bar.reset() }
    return bar
}

private const val COVER_CORNER = 22

/** One size of the Media card's song title: font and line height in sp, and the lines it may take. */
internal data class TitleSize(val sp: Int, val line: Int, val lines: Int)

/**
 * The Media card's song title in the world's display face (night M3). It was always 64 sp: "Brahmastra" is wider than the 292 px
 * line in several faces and broke between letters, and "Ae Dil Hai Mushkil" was cut. The title steps down until every word fits
 * the line and the whole fits its lines; at the last step (3 lines, inside the 122 px slot) the ellipsis stays.
 */
internal object MediaTitle {
    const val WIDTH = 292
    val SIZES = listOf(TitleSize(64, 61, 2), TitleSize(54, 52, 2), TitleSize(46, 46, 2), TitleSize(38, 40, 3))

    fun style(s: TitleSize, face: FontFamily, color: Color = Color.Unspecified) = TextStyle(
        color = color, fontSize = s.sp.sp, fontFamily = face, fontWeight = FontWeight.SemiBold,
        lineHeight = s.line.sp, letterSpacing = 0.em, platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    /** The first size at which no word is wider than [widthPx] and nothing overflows its lines; else the smallest. */
    fun pick(tm: TextMeasurer, title: String, face: FontFamily, widthPx: Int): TitleSize = SIZES.firstOrNull { s ->
        val st = style(s, face)
        title.split(' ').filter { it.isNotEmpty() }.all { tm.measure(it, st, softWrap = false, maxLines = 1).size.width <= widthPx } &&
            !tm.measure(title, st, maxLines = s.lines, constraints = Constraints(maxWidth = widthPx)).hasVisualOverflow
    } ?: SIZES.last()
}

/** [MediaTitle.pick] for the title shown, measured once per title and face. */
@Composable
internal fun rememberTitleSize(title: String): TitleSize {
    val tm = rememberTextMeasurer()
    val d = LocalDensity.current
    val face = displayFont()
    return remember(title, face, d, tm) { MediaTitle.pick(tm, title, face, with(d) { MediaTitle.WIDTH.dp.roundToPx() }) }
}

/**
 * The music volume as one row (night M6): "Volume", the slider, and "level / max" at the right, in a 56 px band from [y]. Where
 * Media has nothing playing, and on Sound outside the demo, there was no volume at all, and the volume card was switched off there.
 */
@Composable
internal fun VolumeRow(volume: SystemVolume, x: Int, y: Int, w: Int) {
    ShowsVolumeSlider(volume)
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {      // one node: placed absolutely on the canvas
        Txt("Volume", 22, 26, p.dim, Modifier.at(x, y + 15), weight = FontWeight.SemiBold)
        LiveTxt({ "${volume.level.value} / ${volume.max}" }, 22, 26, p.text, Modifier.at(x + w - 90, y + 15).width(90.dp), CockpitFonts.Condensed,
            FontWeight.SemiBold, TextAlign.End, tnum = true)
        SegSlider(x + 96, y + 17, w - 204, 22, 16, frac = { volume.level.value / volume.max.toFloat() }, knob = true) { f ->
            volume.set(Math.round(f * volume.max))
        }
    }
}
