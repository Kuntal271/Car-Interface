package dev.kuntal.cockpit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.SceneLayout
import dev.kuntal.cockpit.ui.theme.filling

/**
 * The picture Home stands on. When Home opens, the world settles back while the hero comes forward (once, under a second; not with
 * reduced motion); after that nothing moves and nothing is drawn again. The soft dark along the edges is where the readings stand.
 */
@Composable
fun ScenePicture(scene: HomeScene, modifier: Modifier = Modifier) {
    val still = LocalSettings.current.motion == MotionMode.Reduced
    val k = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) k.snapTo(1f) else k.animateTo(1f, tween(ENTER_MS, easing = FastOutSlowInEasing)) }
    val ground = LocalPalette.current.bg
    val after = LocalPalette.current.after
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { val z = 1f + FAR * (1 - k.value); scaleX = z; scaleY = z }) {
            scene.back?.let { filling(it) }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { val z = 1f - NEAR * (1 - k.value); scaleX = z; scaleY = z; alpha = k.value }) {
            scene.fore?.let { filling(it) }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (after) drawRect(ground.copy(alpha = DUSK))
            shades(scene.layout, ground)
        }
    }
}

/** Under the status bar and the dock always, then wherever this layout puts its words. */
private fun DrawScope.shades(layout: SceneLayout, c: Color) {
    val w = size.width; val h = size.height
    fun tones(a: Float) = listOf(c.copy(alpha = a), c.copy(alpha = a * .78f), Color.Transparent)
    fun top(deep: Float, a: Float) = drawRect(Brush.verticalGradient(tones(a), startY = 0f, endY = deep), size = Size(w, deep))
    fun foot(deep: Float, a: Float) = drawRect(Brush.verticalGradient(tones(a), startY = h, endY = h - deep), Offset(0f, h - deep), Size(w, deep))
    fun left(wide: Float, a: Float) = drawRect(Brush.horizontalGradient(tones(a), startX = 0f, endX = wide), size = Size(wide, h))
    fun right(wide: Float, a: Float) = drawRect(Brush.horizontalGradient(tones(a), startX = w, endX = w - wide), Offset(w - wide, 0f), Size(wide, h))
    top(84.dp.toPx(), .8f)
    when (layout) {
        SceneLayout.Leap -> { left(430.dp.toPx(), .5f); right(540.dp.toPx(), .65f); foot(290.dp.toPx(), .8f) }
        SceneLayout.Halo -> { left(390.dp.toPx(), .65f); right(470.dp.toPx(), .8f) }
        SceneLayout.Vista -> { left(620.dp.toPx(), .35f); right(170.dp.toPx(), .8f); foot(280.dp.toPx(), .95f) }
    }
}

private const val ENTER_MS = 850
private const val DUSK = .42f          // after dark the picture is dimmed with the words on it
private const val FAR = .05f
private const val NEAR = .06f
