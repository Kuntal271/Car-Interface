package dev.kuntal.cockpit

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import dev.kuntal.cockpit.data.LouderWithSpeed
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.CockpitAudio
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.SpeedFeed
import dev.kuntal.cockpit.ui.shell.SystemVolume
import kotlinx.coroutines.delay

/**
 * The music volume's two Driving settings (backlog 8, team media), for as long as the app runs:
 *  - Louder with speed: once a second, the car's speed (the adapter's, else the GPS's; never the simulator's) goes through
 *    [LouderWithSpeed]; the GPS is held while the setting is on, since without an adapter it is the only speed there is.
 *  - Start-up volume: applied once per cold start, at the first composition, before Meg or a prompt can speak; it only lowers.
 * Nothing moves during a call or while Meg or a turn prompt speaks (the audio arbiter says when one does).
 */
@Composable
internal fun MusicVolumeByDriving(
    ctx: Context, volume: SystemVolume, live: State<VehicleUiState>, gps: LocationFeed, setting: SpeedVolume, start: Int, tickMs: Long = TICK_MS,
) {
    LaunchedEffect(Unit) {
        if (!StartVolumeOnce.done) {
            StartVolumeOnce.done = true
            volume.refresh()
            LouderWithSpeed.startLevel(volume.level.value, start, volume.max)?.let(volume::set)
        }
    }
    DisposableEffect(gps, setting) {
        if (setting != SpeedVolume.Off) gps.hold(HOLDER)
        onDispose { gps.release(HOLDER) }
    }
    val rule = remember { LouderWithSpeed() }
    val am = remember(ctx) { ctx.getSystemService(AudioManager::class.java) }
    val audio = remember(ctx) { CockpitAudio.of(ctx) }
    LaunchedEffect(setting) {
        while (true) {
            volume.refresh()                         // the knob, Meg or another app may have changed it: that becomes the base
            val read = SpeedFeed.read(live.value, gps)
            val kmh = read.kmh.takeIf { read.source == SpeedSource.CAR || read.source == SpeedSource.GPS }
            val call = am?.mode == AudioManager.MODE_IN_CALL || am?.mode == AudioManager.MODE_IN_COMMUNICATION
            val tick = LouderWithSpeed.In(
                setting, kmh, volume.level.value, volume.max, volume.muted, hold = call || audio.playing != null,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
            rule.tick(tick)?.let(volume::set)
            if (setting == SpeedVolume.Off) break    // switched off: the one tick above put the music back to the base
            delay(tickMs)
        }
    }
}

/** Start-up volume is for a cold start only: the activity coming back (rotation, from behind Maps) must not lower it again. */
internal object StartVolumeOnce { @Volatile var done = false }

private const val HOLDER = "louder-with-speed"
private const val TICK_MS = 1_000L
