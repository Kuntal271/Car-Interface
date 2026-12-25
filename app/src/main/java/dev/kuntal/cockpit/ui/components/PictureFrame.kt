package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.pictureLight

/** One of the driver's own pictures, filling the box (cut evenly at the sides, never stretched) in the look's own frame. */
@Composable
fun PictureFrame(picture: ImageBitmap, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = p.skin?.shape
    val light = pictureLight()
    if (shape == null) return Canvas(modifier.clip(RoundedCornerShape(Radius.Card.dp))) { filling(picture, light = light) }
    Box(
        modifier.drawWithCache {
            val frame = with(shape) { card(p.text, p) }
            val ground = p.s2          // behind a see-through picture
            val page = with(shape) { page() }
            val line = Stroke(5.dp.toPx())
            onDrawBehind { frame(); clipPath(page) { drawRect(ground); filling(picture, light = light); drawPath(page, p.text, style = line) } }
        },
    )
}
