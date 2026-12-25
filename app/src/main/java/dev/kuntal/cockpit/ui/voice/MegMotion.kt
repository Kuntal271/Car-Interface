package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.voice.core.MegLook
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** One clock and one smoothed level for the marks drawn together, so the orb and the line move as one. */
@Stable
class MegMotion internal constructor(val look: MegLook) {
    internal val time = mutableFloatStateOf(0f)         // seconds since this look began
    internal val energy = mutableFloatStateOf(0f)       // 0..1: the driver's voice, an approximation of hers, or nothing
}

/**
 * A motion for [look]. [level] is read once a frame (0..1, e.g. [dev.kuntal.cockpit.voice.core.MegLevel]); give it where the mic is
 * open. A still look without a level runs no frames at all, nor does any under Reduced motion: each then has one pose that says what
 * it is. In Light mode it moves at every second frame, as the gauges do, at the same speed.
 */
@Composable
fun rememberMegMotion(look: MegLook, level: (() -> Float)? = null): MegMotion {
    val reduced = LocalSettings.current.motion == MotionMode.Reduced
    val motion = remember(look, reduced) { MegMotion(look).also { if (reduced) pose(it) } }
    val heard by rememberUpdatedState(level)
    val live = !reduced && (look.moves || level != null)
    LaunchedEffect(motion, live) {
        if (!live) return@LaunchedEffect
        var start = -1L
        var last = 0L
        var e = 0f
        var skip = false
        val onFrame: (Long) -> Unit = frame@{ now ->
            if (start < 0) { start = now; last = now } else if (Perf.mode.value == PerfMode.Light) {
                skip = !skip
                if (skip) return@frame                  // writes nothing, so nothing is drawn; the next step covers both frames
            }
            val dt = ((now - last) / NANOS).coerceIn(0f, MAX_DT)
            last = now
            val t = (now - start) / NANOS
            val target = voice(look, t, heard)
            e += (target - e) * (1f - exp(-dt / if (target > e) ATTACK_S else RELEASE_S))
            motion.time.floatValue = t
            motion.energy.floatValue = e
        }
        while (true) withFrameNanos(onFrame)
    }
    return motion
}

/** What the mark's light moves to at [t]: her own voice, the driver's as [heard], or nothing. */
private fun voice(look: MegLook, t: Float, heard: (() -> Float)?): Float = when (look) {
    MegLook.Speaking -> speech(t)
    MegLook.Alert -> CALM_BASE + CALM_SPAN * speech(t)
    MegLook.Thinking -> 0f
    else -> heard?.invoke()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 0f
}

/** How [m] stands under Reduced motion: part of the way through its movement, with the light of a voice where there is one. */
private fun pose(m: MegMotion) {
    m.time.floatValue = POSE_S
    m.energy.floatValue = when (m.look) { MegLook.Speaking, MegLook.Alert, MegLook.Listening -> POSE_VOICE; else -> 0f }
}

/** An approximate speaking voice, 0..1: syllables about 4 a second, grouped in words and phrases, never fully silent. */
private fun speech(t: Float): Float {
    val syllable = .5f + .5f * sin(TAU * SYLLABLE_HZ * t)
    val word = .5f + .5f * sin(TAU * WORD_HZ * t + WORD_PHASE)
    val phrase = .5f + .5f * sin(TAU * PHRASE_HZ * t + PHRASE_PHASE)
    return SPEECH_FLOOR + SPEECH_SYL * syllable * word + SPEECH_PHRASE * phrase
}

private const val NANOS = 1e9f
private const val POSE_S = .6f
private const val POSE_VOICE = .5f
private const val MAX_DT = .1f                  // after a stall, smooth over at most 100 ms instead of jumping
private const val ATTACK_S = .05f               // the mark rises with a word within a frame or three...
private const val RELEASE_S = .22f              // ...and settles between words instead of flickering
private const val TAU = 2f * PI.toFloat()

private const val SYLLABLE_HZ = 4.1f
private const val WORD_HZ = 1.3f
private const val WORD_PHASE = 1.1f
private const val PHRASE_HZ = .37f
private const val PHRASE_PHASE = .4f
private const val SPEECH_FLOOR = .2f
private const val SPEECH_SYL = .5f
private const val SPEECH_PHRASE = .3f
private const val CALM_BASE = .25f              // an alert speaks as clearly, but the mark moves less: it should not add urgency by itself
private const val CALM_SPAN = .45f
