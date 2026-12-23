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
    val rule = remember(ctx) { LouderOnce.of(ctx) }
    LaunchedEffect(Unit) {
        if (!StartVolumeOnce.done && StartVolumeOnce.firstSinceBoot(ctx)) {
            StartVolumeOnce.done = true
            volume.refresh()
            // a restart on the motorway: the music is still raised by louder with speed, and its kept base is the driver's level
            // (start-up volume would be taken for theirs); parked, the rule brings it back to that base (qa-monkey 24)
            if (!rule.boostOnRecord(volume.level.value)) LouderWithSpeed.startLevel(volume.level.value, start, volume.max)?.let(volume::set)
        }
    }
    DisposableEffect(gps, setting) {
        if (setting != SpeedVolume.Off) gps.hold(HOLDER)
        onDispose { gps.release(HOLDER) }
    }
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
            rule.tick(tick)?.let(volume::setQuietly)            // no volume card over the map for its own steps (qa-drive 32)
            if (setting == SpeedVolume.Off) break    // switched off: the one tick above put the music back to the base
            delay(tickMs)
        }
    }
}

/**
 * One rule per process (a screen built again must not take the raised level for the driver's own), its memory in the app's
 * preferences so a new process does not either (qa-monkey 14). A new application (each Robolectric test) gets its own.
 */
internal object LouderOnce {
    private var rule: Pair<Context, LouderWithSpeed>? = null

    @Synchronized fun of(ctx: Context): LouderWithSpeed {
        val app = ctx.applicationContext
        rule?.takeIf { it.first === app }?.let { return it.second }
        return LouderWithSpeed(PrefsMemory(app)).also { rule = app to it }
    }

    private class PrefsMemory(ctx: Context) : LouderWithSpeed.Memory {
        private val prefs = ctx.getSharedPreferences("media", Context.MODE_PRIVATE)
        override fun read(): Pair<Int, Int>? = try {
            val b = prefs.getInt(BASE, -1); val a = prefs.getInt(APPLIED, -1)
            if (b < 0 || a < 0) null else b to a
        } catch (_: ClassCastException) { null }
        override fun write(base: Int, applied: Int) { prefs.edit().putInt(BASE, base).putInt(APPLIED, applied).apply() }
        override fun clear() { prefs.edit().remove(BASE).remove(APPLIED).apply() }
    }

    private const val BASE = "louder_base"
    private const val APPLIED = "louder_applied"
}

/** Start-up volume is for a cold start only: the activity coming back (rotation, from behind Maps) must not lower it again. */
internal object StartVolumeOnce {
    @Volatile var done = false

    /**
     * True only for the first start of Cockpit since the unit started (qa-drive 28): Android may end Cockpit mid-drive and start it
     * again, and start-up volume then turned the music down on the road. The boot is told by the system's boot count, else by the
     * boot time to the minute; kept in the app's preferences.
     */
    fun firstSinceBoot(ctx: Context): Boolean {
        val boot = runCatching { android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }
            .getOrNull()?.toLong() ?: ((System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) / MINUTE_MS)
        val prefs = ctx.getSharedPreferences("media", Context.MODE_PRIVATE)
        if (runCatching { prefs.getLong(BOOT, Long.MIN_VALUE) }.getOrDefault(Long.MIN_VALUE) == boot) return false
        prefs.edit().putLong(BOOT, boot).apply()
        return true
    }

    private const val BOOT = "start_volume_boot"
    private const val MINUTE_MS = 60_000L
}

private const val HOLDER = "louder-with-speed"
private const val TICK_MS = 1_000L
