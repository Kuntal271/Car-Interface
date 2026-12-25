package dev.kuntal.cockpit.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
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

/** A look's own full-screen picture for Home: the world and, on a layer that comes a little forward when Home opens, who stands before it.
 *  [dark]: painted for the hours after dark, so it is not dimmed again. */
@Immutable
class SceneArt(val layout: SceneLayout, @DrawableRes val back: Int, @DrawableRes val fore: Int? = null, val dark: Boolean = false)

/** What fills Home: the look's scene, or the driver's own picture; null for the plain Home of cards. */
@Immutable
class HomeScene(val layout: SceneLayout, val back: ImageBitmap?, val fore: ImageBitmap?, val dark: Boolean = false)

/** Home's "things to set up" line, moved to where this layout has room for it. */
internal fun setupLine(on: HomeScene?): Modifier = when (on?.layout) {
    null -> Modifier
    SceneLayout.Leap -> Modifier.offset(y = (-116).dp)
    SceneLayout.Halo -> Modifier.offset(y = (-176).dp)
    SceneLayout.Vista -> Modifier.offset(y = (-88).dp)
}

/** Where the hero stands, from the left edge (0) to the right (1): what to keep when the picture is cut to an upright shape. */
internal val HomeScene.hero: Float get() = when (layout) {
    SceneLayout.Leap -> .45f
    SceneLayout.Halo -> .46f
    SceneLayout.Vista -> .68f
}

/** The scene Home stands on. Its pictures are null for the frames until they are read; its layout is known at once, so nothing jumps. */
@Composable
fun homeScene(): HomeScene? {
    val skin = LocalPalette.current.skin
    val own by OwnLook.scene.collectAsState()
    if (skin === OwnLook.skin) return own.also { ownPicture(PictureSlot.Screen) }          // the first look at it reads the file
    val art = skin?.scene ?: return null
    val back = rememberDrawing(art.back); val fore = art.fore?.let { rememberDrawing(it) }
    return remember(art, back, fore) { HomeScene(art.layout, back, fore, art.dark) }        // the same one: a new one draws three full screens again
}

/** Under the status bar and the dock always, then wherever this layout puts its words. */
internal fun DrawScope.shades(layout: SceneLayout, c: Color) {
    val w = size.width; val h = size.height; val u = w / DESIGN_W
    fun tones(a: Float) = listOf(c.copy(alpha = a), c.copy(alpha = a * .78f), Color.Transparent)
    fun top(deep: Float, a: Float) = drawRect(Brush.verticalGradient(tones(a), startY = 0f, endY = deep), size = Size(w, deep))
    fun foot(deep: Float, a: Float) = drawRect(Brush.verticalGradient(tones(a), startY = h, endY = h - deep), Offset(0f, h - deep), Size(w, deep))
    fun left(wide: Float, a: Float) = drawRect(Brush.horizontalGradient(tones(a), startX = 0f, endX = wide), size = Size(wide, h))
    fun right(wide: Float, a: Float) = drawRect(Brush.horizontalGradient(tones(a), startX = w, endX = w - wide), Offset(w - wide, 0f), Size(wide, h))
    top(84 * u, .8f)
    when (layout) {
        SceneLayout.Leap -> { left(430 * u, .5f); right(540 * u, .65f); foot(290 * u, .8f) }
        SceneLayout.Halo -> { left(390 * u, .65f); right(470 * u, .8f) }
        SceneLayout.Vista -> { left(620 * u, .35f); right(170 * u, .8f); foot(280 * u, .95f) }
    }
}

/** How much of a scene's own edge (a part of its width) is drawn out to fill a side: little enough that nothing in it is seen twice. */
private const val EDGE = .055f

/**
 * On a display wider than Home ([canvas] px): the scene goes on at both sides, its outermost strip turned over and drawn out to the
 * screen's edge like wet paint, darker on the way. A plain mirror image showed a second inn beside the inn on the S24.
 */
internal fun DrawScope.wings(scene: HomeScene, canvas: Float, ground: Color) {
    val img = scene.back ?: return
    val side = (size.width - canvas) / 2
    if (side < 1f) return
    for (left in listOf(true, false)) {
        val seam = if (left) side else size.width - side
        val drawn = max(1f, side / (canvas * EDGE))
        withTransform({ clipRect(if (left) 0f else seam, 0f, if (left) seam else size.width, size.height); scale(-drawn, 1f, Offset(seam, 0f)) }) {
            translate(side) { inset(0f, 0f, size.width - canvas, 0f) {
                filling(img); scene.fore?.let { filling(it) }; shades(scene.layout, ground)
            } }
        }
        val edge = if (left) 0f else size.width
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, ground.copy(alpha = .6f), ground.copy(alpha = .95f)), startX = seam, endX = edge),
            Offset(minOf(seam, edge), 0f), Size(side, size.height),
        )
    }
}

/** [img] scaled to cover the whole area; of what does not fit across, the part round [across] (0 left, 1 right) is kept. */
fun DrawScope.filling(img: ImageBitmap, alpha: Float = 1f, across: Float = .5f, light: ColorFilter? = null) {
    val k = max(size.width / img.width, size.height / img.height)
    if (!k.isFinite()) return
    val seen = Size(size.width / k, size.height / k)
    val at = Offset(((img.width * across) - seen.width / 2).coerceIn(0f, max(0f, img.width - seen.width)), (img.height - seen.height) / 2)
    drawImage(
        img, srcOffset = IntOffset(at.x.toInt(), at.y.toInt()), srcSize = IntSize(seen.width.toInt().coerceAtLeast(1), seen.height.toInt().coerceAtLeast(1)),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha, colorFilter = light, filterQuality = FilterQuality.Medium,
    )
}
