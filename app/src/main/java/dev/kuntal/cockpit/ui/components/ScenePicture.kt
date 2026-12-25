package dev.kuntal.cockpit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.hero
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.shades

/**
 * The picture Home stands on. When Home opens, the world settles back while the hero comes forward (once, under a second; not with
 * reduced motion or in Light mode, where it is there at once); after that nothing moves, and the pictures and their shades are kept as
 * one, so that a frame lays one picture under the readings instead of blending some four screens of them again. The soft dark along the
 * edges is where the readings stand. [between] the two, something that moves: only what is over it is kept as one then.
 */
@Composable
fun ScenePicture(scene: HomeScene, modifier: Modifier = Modifier, between: (@Composable () -> Unit)? = null) {
    val here = scene.back != null
    val k = rememberEntrance(scene)
    val ground = LocalPalette.current.bg
    val after = LocalPalette.current.after
    // Each draws one picture, so its strength can go into the picture's own: no buffer the size of the screen to fade it in.
    val back = Modifier.fillMaxSize().graphicsLayer {
        val z = 1f + FAR * (1 - k.value); scaleX = z; scaleY = z; alpha = (k.value * 3).coerceAtMost(1f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    val fore = Modifier.fillMaxSize().graphicsLayer {
        val z = 1f - NEAR * (1 - k.value); scaleX = z; scaleY = z; alpha = k.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    // kept as a texture once it rests; while it moves it would be made anew at every frame
    val asOne = Modifier.fillMaxSize().graphicsLayer {
        compositingStrategy = if (here && k.value == 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    Box(modifier.fillMaxSize()) {
        if (between != null) {
            Canvas(back) { scene.back?.let { filling(it) } }
            between()
        }
        Box(asOne) {
            if (between == null) Canvas(back) { scene.back?.let { filling(it) } }
            Canvas(fore) { scene.fore?.let { filling(it) } }
            Canvas(Modifier.fillMaxSize()) {
                if (after && !scene.dark) drawRect(ground.copy(alpha = DUSK))
                shades(scene.layout, ground)
            }
        }
    }
}

/** How far the entrance of [scene] is, 0..1: from the frame its picture is there, and again when another look is put on. */
@Composable
private fun rememberEntrance(scene: HomeScene): Animatable<Float, AnimationVector1D> {
    val still = LocalSettings.current.motion == MotionMode.Reduced
    val k = remember { Animatable(if (still || Perf.mode.value == PerfMode.Light) 1f else 0f) }
    LaunchedEffect(still, scene.back) {
        val here = scene.back != null
        val once = still || Perf.mode.value == PerfMode.Light       // not a key: a change of mode while Home is up plays nothing again
        k.snapTo(if (once && here) 1f else 0f)
        if (here) k.animateTo(1f, tween(ENTER_MS, easing = FastOutSlowInEasing))
    }
    return k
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

private const val ENTER_MS = 460        // the most docs/PERF.md allows an entrance
private const val DUSK = .26f          // after dark the picture is dimmed with the words on it
private const val FAR = .05f
private const val NEAR = .06f
