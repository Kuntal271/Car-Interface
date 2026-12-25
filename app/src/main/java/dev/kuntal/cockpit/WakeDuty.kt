package dev.kuntal.cockpit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.RouteRunning
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.voice.android.MegService
import dev.kuntal.cockpit.voice.android.WakeRests
import dev.kuntal.cockpit.voice.core.WakeRest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * What tells [WakeRest] that the unit is in use, and what ends the rest: the screen on, the charger in, a trip, a route (ours or Google
 * Maps') or the car link. Meg's service stays up meanwhile, so she can listen again without Cockpit being opened. Main thread.
 */
class WakeDuty(ctx: Context, private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate)) : WakeRests {
    private val app: Context = ctx.applicationContext ?: ctx
    private val power = app.getSystemService(PowerManager::class.java)
    private val rule = WakeRest()
    private var receiver: BroadcastReceiver? = null
    private var watching: Job? = null

    override fun due(): Boolean =
        rule.rests(SystemClock.elapsedRealtime(), power?.isInteractive != false || charging() || driving()).also { MegService.resting(app, it) }

    override fun used() = rule.used()

    override fun begin(back: () -> Unit) {
        end()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = back()
        }
        app.registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_POWER_CONNECTED) })
        receiver = r
        watching = scope.launch { drives().first { it }; back() }
    }

    override fun end() {
        receiver?.let(app::unregisterReceiver); receiver = null
        watching?.cancel(); watching = null
    }

    /** Unknown counts as charging: a head unit without a battery must never go deaf. */
    private fun charging(): Boolean =
        app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

    private fun driving(): Boolean {
        val core = CockpitCore.current()
        val linked = core?.hub?.states?.replayCache?.lastOrNull()?.link == Link.Connected
        val trip = core != null && core.hub.tripOpen.value && core.source != SourceKind.Simulator
        return linked || trip || RouteRunning.on.value || NavWatch.guide.value != null
    }

    /** A drive starts. The car's state is watched for an adapter only: watching it would keep the simulator or the GPS running. */
    private fun drives(): Flow<Boolean> {
        val core = CockpitCore.current()
        val simulated = core == null || core.source == SourceKind.Simulator
        val trip = if (core == null || simulated) flowOf(false) else core.hub.tripOpen
        val link = if (core == null || simulated || core.source == SourceKind.Gps) flowOf(false)
            else core.hub.states.map { it.link == Link.Connected }.onStart { emit(false) }
        return combine(trip, link, RouteRunning.on, NavWatch.guide) { t, l, ours, google -> t || l || ours || google != null }
    }

    private val CockpitCore.source: SourceKind get() = settings.flow.value.source
}
