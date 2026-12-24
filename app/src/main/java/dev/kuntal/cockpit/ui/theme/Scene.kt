package dev.kuntal.cockpit.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.max
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** How Home is laid out on a picture that fills the screen: where the picture has its hero, and so where the readings may stand. */
enum class SceneLayout {
    /** The hero in the middle, coming at you; a dial at the top right. */
    Leap,
    /** The hero inside the rev counter, which is one big ring; readings left and right of it. */
    Halo,
    /** A wide view: the speed in the sky, everything to press along the bottom. */
    Vista,
}

/** A look's own full-screen picture for Home, in two layers that slide a little against each other: the world, and who stands in front of it. */
@Immutable
class SceneArt(val layout: SceneLayout, @DrawableRes val back: Int, @DrawableRes val fore: Int)

/** What fills Home: the look's scene, or the driver's own picture; null for the plain Home of cards. */
@Immutable
class HomeScene(val layout: SceneLayout, val back: ImageBitmap?, val fore: ImageBitmap?)

/** Home's "things to set up" line, moved to where this layout has room for it. */
internal fun HomeScene?.setupLine(): Modifier = when (this?.layout) {
    null -> Modifier
    SceneLayout.Leap -> Modifier.offset(y = (-116).dp)
    SceneLayout.Halo -> Modifier.offset(y = (-176).dp)
    SceneLayout.Vista -> Modifier.offset(y = (-88).dp)
}

/** The scene Home stands on. Its pictures are null for the frames until they are read; its layout is known at once, so nothing jumps. */
@Composable
fun homeScene(): HomeScene? {
    val skin = LocalPalette.current.skin
    val own by OwnLook.scene.collectAsState()
    if (skin === OwnLook.skin) return own.also { ownPicture(PictureSlot.Screen) }          // the first look at it reads the file
    val art = skin?.art?.home ?: return null
    return HomeScene(art.layout, rememberDrawing(art.back), rememberDrawing(art.fore))
}

/** On a display wider than Home ([canvas] px): [img] goes on at both sides as its own mirror image, darker towards the edge. */
internal fun DrawScope.wings(img: ImageBitmap, canvas: Float, ground: Color) {
    val side = (size.width - canvas) / 2
    if (side < 1f) return
    for (left in listOf(true, false)) {
        val seam = if (left) side else size.width - side
        withTransform({ clipRect(if (left) 0f else seam, 0f, if (left) seam else size.width, size.height); scale(-1f, 1f, Offset(seam, 0f)) }) {
            translate(side) { inset(0f, 0f, size.width - canvas, 0f) { filling(img) } }
        }
        val edge = if (left) 0f else size.width
        drawRect(
            Brush.horizontalGradient(listOf(ground.copy(alpha = .45f), ground.copy(alpha = .92f)), startX = seam, endX = edge),
            Offset(minOf(seam, edge), 0f), Size(side, size.height),
        )
    }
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
