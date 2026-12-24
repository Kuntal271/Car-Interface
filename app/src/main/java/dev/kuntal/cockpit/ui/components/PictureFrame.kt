package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.ui.theme.panel
import kotlin.math.max

/** One of the driver's own pictures, filling the box (cut evenly at the sides, never stretched) in the look's own frame. */
@Composable
fun PictureFrame(picture: ImageBitmap, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    if (p.ink) Box(
        modifier.drawWithCache {
            val (frame, page) = panel()
            val line = Stroke(3.dp.toPx())
            onDrawBehind { drawPath(frame, p.text); clipPath(page) { filling(picture) }; drawPath(page, p.bg, style = line) }
        },
    ) else Canvas(modifier.clip(RoundedCornerShape(Radius.Card.dp))) { filling(picture) }
}

/** [img] scaled to cover the whole area, its middle kept. */
fun DrawScope.filling(img: ImageBitmap, alpha: Float = 1f) {
    val k = max(size.width / img.width, size.height / img.height)
    if (!k.isFinite()) return
    val seen = Size(size.width / k, size.height / k)
    val at = Offset((img.width - seen.width) / 2, (img.height - seen.height) / 2)
    drawImage(
        img, srcOffset = IntOffset(at.x.toInt(), at.y.toInt()), srcSize = IntSize(seen.width.toInt().coerceAtLeast(1), seen.height.toInt().coerceAtLeast(1)),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha, filterQuality = FilterQuality.Medium,
    )
}
