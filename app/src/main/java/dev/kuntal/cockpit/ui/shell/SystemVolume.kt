package dev.kuntal.cockpit.ui.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.ShellNav
import dev.kuntal.cockpit.data.VolumeMemory

/** The unit's real music volume (no permission needed to change it). Snapshot mode freezes it on the design's 18 of 30. */
class SystemVolume(private val am: AudioManager?, private val frozen: Boolean, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    val max: Int = if (frozen) 30 else (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    private val _level = mutableIntStateOf(if (frozen) DebugHooks.VOLUME else am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0)
    val level: State<Int> get() = _level

    /** The stream's own mute, as last read (a binder call: read on a refresh, never per frame or per recomposition). */
    private var streamMute = readStreamMute()
    private val _muted = mutableStateOf(false)

    /**
     * Muted: the stream's mute, or level 0. Snapshot state of its own, so a reader (the quick panel's Mute tile) is told when it
     * changes, including a mute by another app that keeps the level, and is not recomposed by every volume step.
     */
    val muted: Boolean get() = _muted.value

    /** What unmuting brings back: the level that stood before, not the last step a slide or the knob passed on its way to 0. */
    private val memory = VolumeMemory(_level.intValue)

    /**
     * The level Meg's "louder" and "quieter" start from (night M8): while muted the level reads 0 (Android 11 reports a muted stream
     * as 0, and the fallback mute sets 0), and "louder" came back at 2 of 30; it starts from the level before the mute.
     */
    val stepFrom: Int get() = if (muted) memory.restore(clock()) ?: 0 else _level.intValue

    /** Meg's step: louder while muted unmutes from the level before; quieter while muted leaves it muted. */
    fun step(step: Int) {
        if (frozen || (muted && step < 0)) return
        val wasMuted = muted
        if (wasMuted) runCatching { am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
        set(ShellNav.stepped(stepFrom, step, max))
        if (wasMuted) refresh()
    }

    init { sync() }

    private fun readStreamMute() = !frozen && runCatching { am?.isStreamMute(AudioManager.STREAM_MUSIC) == true }.getOrDefault(false)
    private fun sync() { _muted.value = !frozen && (streamMute || _level.intValue == 0) }

    fun refresh() {
        if (!frozen && am != null) {
            _level.intValue = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            streamMute = readStreamMute()
        }
        remember()
        sync()
    }
    fun set(v: Int) {
        val n = v.coerceIn(0, max)
        if (n == _level.intValue) return              // a slider drag reports every pixel: no binder call for an unchanged level (PERF-21)
        if (!frozen) runCatching { am?.setStreamVolume(AudioManager.STREAM_MUSIC, n, 0) }
        _level.intValue = n
        streamMute = readStreamMute()                 // a level set on a muted stream can unmute it: the card must not show both
        remember()
        sync()
    }
    /** How many volume sliders are on screen ([ShowsVolumeSlider]). */
    internal var sliders = 0

    /** A volume slider is on screen: it shows the level itself, so the volume card stays away (night M6). */
    val sliderShown: Boolean get() = sliders > 0

    /** The level Cockpit itself last set with [setQuietly] (louder with speed): its change shows no volume card (team media). */
    var quietLevel: Int? = null
    /** Sets [v] as Cockpit's own change: the volume card stays away (a step of louder with speed must not cover the map). */
    fun setQuietly(v: Int) { quietLevel = v.coerceIn(0, max); set(v) }

    private fun remember() = memory.changed(_level.intValue, clock())

    /** Mute is the real stream mute where the unit allows it; otherwise volume 0 (and back to [restore]). */
    fun toggleMute(restore: Int) = setMuted(!muted, restore)

    /** Mutes, or unmutes back to the level before the mute ([restore] only when there never was one). Already in that state: no change. */
    fun setMuted(on: Boolean, restore: Int = max / 2) {
        if (frozen || on == muted) return
        if (on) memory.muting()
        val back = (memory.restore(clock()) ?: restore).coerceAtLeast(1)
        val a = am
        if (a == null) { set(if (on) 0 else back); return }          // no audio service to ask: the volume-0 mute is all there is
        if (on) {
            runCatching { a.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0) }
            refresh()
            if (!muted) set(0)                        // a unit that ignores the stream mute: volume 0 instead, as promised above
        } else {
            runCatching { a.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
            if (a.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) set(back)
            refresh()
        }
    }
}

/** Marks a volume slider as on screen while this is composed: the volume card is shown wherever none is. */
@Composable
fun ShowsVolumeSlider(volume: SystemVolume) {
    DisposableEffect(volume) { volume.sliders++; onDispose { volume.sliders-- } }
}

/**
 * One SystemVolume for the app. Hardware keys, the steering wheel and other apps change the level too: the system says so with a
 * broadcast, so it is re-read then and on every return to the app, never polled (it was two binder calls a second, PERF-20).
 */
@Composable
fun rememberSystemVolume(): SystemVolume {
    val ctx = LocalContext.current
    val v = remember { SystemVolume(ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager, DebugHooks.snapshot) }
    DisposableEffect(v) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = v.refresh() }
        ctx.registerReceiver(r, IntentFilter().apply { addAction(VOLUME_CHANGED); addAction(MUTE_CHANGED) })
        onDispose { ctx.unregisterReceiver(r) }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) v.refresh() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return v
}

// AudioManager's own broadcasts (hidden constants, sent on every Android version this app runs on)
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
private const val MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
