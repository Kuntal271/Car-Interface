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
