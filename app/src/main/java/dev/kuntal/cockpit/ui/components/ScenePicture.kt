package dev.kuntal.cockpit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.hero
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.shades

/**
 * The picture Home stands on. When Home opens, the world settles back while the hero comes forward (once, under a second; not with
 * reduced motion); after that nothing moves and nothing is drawn again. The soft dark along the edges is where the readings stand.
 */
@Composable
fun ScenePicture(scene: HomeScene, modifier: Modifier = Modifier, between: @Composable () -> Unit = {}) {
    val still = LocalSettings.current.motion == MotionMode.Reduced
    val k = remember { Animatable(if (still) 1f else 0f) }
    val here = scene.back != null
    LaunchedEffect(still, scene.back) {               // from the frame the picture is there, and again when another look is put on
        k.snapTo(if (still && here) 1f else 0f)
        if (here) k.animateTo(1f, tween(ENTER_MS, easing = FastOutSlowInEasing))
    }
    val ground = LocalPalette.current.bg
    val after = LocalPalette.current.after
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { val z = 1f + FAR * (1 - k.value); scaleX = z; scaleY = z; alpha = (k.value * 3).coerceAtMost(1f) }) {
            scene.back?.let { filling(it) }
        }
        between()
        Canvas(Modifier.fillMaxSize().graphicsLayer { val z = 1f - NEAR * (1 - k.value); scaleX = z; scaleY = z; alpha = k.value }) {
            scene.fore?.let { filling(it) }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (after && !scene.dark) drawRect(ground.copy(alpha = DUSK))
            shades(scene.layout, ground)
        }
    }
}

/** The hero of the look's scene, cut to this place's shape and dimmed to [alpha]; nothing for a look without one. */
@Composable
fun SceneCrop(alpha: Float, modifier: Modifier = Modifier) {
    val scene = homeScene() ?: return
    val shape = LocalPalette.current.skin?.shape ?: return
    Spacer(modifier.drawWithCache {
        val page = with(shape) { page() }
        onDrawBehind { clipPath(page) { for (layer in listOf(scene.back, scene.fore)) layer?.let { filling(it, alpha, scene.hero) } } }
    })
}

private const val ENTER_MS = 850
private const val DUSK = .26f          // after dark the picture is dimmed with the words on it
private const val FAR = .05f
private const val NEAR = .06f
