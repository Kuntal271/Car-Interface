package dev.kuntal.cockpit.perf

import android.content.Intent
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.GearEstimator
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import dev.kuntal.cockpit.vehicle.DriveCycle
import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * What a screen did for [readings] readings of the car: [frames] drawn, composables run ([ran], by name) and [bytes] made on the main
 * thread. Counts, not times: a busy machine changes none of them. [cpuNs] is a time, for the probe's report only.
 */
class ScreenWork(val readings: Int, val frames: Int, val ran: Map<String, Int>, val bytes: Long, val cpuNs: Long) {
    val composables get() = ran.values.sum() / readings.toDouble()
    val kb get() = bytes / BYTES_PER_KB / readings
    val framesEach get() = frames / readings.toDouble()
    fun most(n: Int = TOP): String = ran.entries.sortedByDescending { it.value }.take(n).joinToString { "${it.key.removePrefix("dev.kuntal.cockpit.")} x${it.value}" }
    override fun toString() = "a reading: %.2f frames, %.1f composables, %.1f KB; most run in all %d: %s".format(framesEach, composables, kb, readings, most())

    private companion object { const val BYTES_PER_KB = 1024.0; const val TOP = 5 }
}

/**
 * Counts [ScreenWork] under Robolectric. The runtime has no surface, so nothing is ever drawn there by itself; and a view that was not
 * drawn since it last asked for a frame does not ask again. That is why the old probe saw no frame at all while driving. Here each frame
 * asked for is drawn, into a recording canvas as on a device, so the next change asks again, and only what changed is recorded anew.
 */
@OptIn(InternalComposeTracingApi::class)
object ScreenMeter {
    private const val FRAME_MS = 16L
    const val FRAMES_A_READING = 3
    private const val PERIOD_MS = FRAME_MS * FRAMES_A_READING          // 21 readings a second; the app passes on 20 at most
    private const val SETTLE_MS = 3_000L
    const val READINGS = 60
    private const val DRIVE_FROM_MS = 5_000L
    private const val KM_A_READING = 0.001

    private val looper get() = shadowOf(Looper.getMainLooper())

    private object Tracer : CompositionTracer {
        var on = false
        val ran = HashMap<String, Int>()
        override fun isTraceInProgress() = on
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { ran.merge(info.substringBefore(" ("), 1, Int::plus) }
        override fun traceEventEnd() = Unit
    }

    // com.sun.management is not on the Android compile classpath; the test JVM has it.
    private val threads = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    private val cpu = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    private val cpuNs: Long get() = cpu.invoke(threads) as Long
    private val bytes: Long get() = allocated.invoke(threads, Thread.currentThread().id) as Long

    /** Gives [readings] readings ([read], told which), one each [PERIOD_MS] of virtual time, drawing each frame [root] asks for. */
    fun watch(root: View, readings: Int, read: (Int) -> Unit): ScreenWork {
        val node = RenderNode("meter").apply { setPosition(0, 0, root.width, root.height) }
        var asked = false
        var frames = 0
        val listener = ViewTreeObserver.OnPreDrawListener { asked = true; true }
        root.viewTreeObserver.addOnPreDrawListener(listener)
        fun draw() { root.draw(node.beginRecording(root.width, root.height)); node.endRecording() }
        draw()                                                 // whatever was asked for before now
        Tracer.ran.clear(); Composer.setTracer(Tracer); Tracer.on = true
        val b0 = bytes
        val c0 = cpuNs
        try {
            repeat(readings) { i ->
                read(i)
                repeat(FRAMES_A_READING) {
                    looper.idleFor(FRAME_MS, TimeUnit.MILLISECONDS)
                    if (asked) { asked = false; frames++; draw() }
                }
            }
            return ScreenWork(readings, frames, HashMap(Tracer.ran), bytes - b0, cpuNs - c0)
        } finally {
            Tracer.on = false                                 // stays set, and says it is off: Compose has no way to take it out
            root.viewTreeObserver.removeOnPreDrawListener(listener)
        }
    }

    /**
     * The real app on [screen], settled, then watched for [readings] readings of the car: one each [PERIOD_MS] of virtual time, [driving]
     * (speed and revs new each time) or parked (all the same). They are put where the screens read them, the ViewModel's state: the
     * app's own source waits in real time in this runtime, so how many came would depend on how busy the machine is. [change] alters each.
     */
    fun screen(screen: String, driving: Boolean, readings: Int = READINGS, change: (VehicleSample) -> VehicleSample = { it }): ScreenWork {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        // No adapter chosen: nothing else reads the car. No alerts: Meg says one a few (real) seconds after the start, and her mark moves
        // at every frame while she talks, on whichever screen is being measured then.
        SettingsStore.get(app).update { it.copy(source = SourceKind.ObdBluetooth, btAddress = "", spokenAlerts = false, megRoutines = false) }
        ComposeMain.unstick()
        FreshViewModels.reset()
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).putExtra("screen", screen)).setup()
        try {
            val car = carOf(ViewModelProvider(controller.get())[CockpitViewModel::class.java])
            val root = controller.get().window.decorView
            val settle = (SETTLE_MS / PERIOD_MS).toInt()
            watch(root, settle) { car.value = reading(if (driving) it else 0, change) }
            return watch(root, readings) { car.value = reading(if (driving) settle + it else 0, change) }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /** What the car says [i] readings into the drive: pulling away from a stop, up through the gears. */
    private fun reading(i: Int, change: (VehicleSample) -> VehicleSample): VehicleUiState {
        val s = change(DriveCycle.at(DRIVE_FROM_MS + i * PERIOD_MS))
        val still = DebugHooks.driveState
        val trip = still.trip.copy(distanceKm = still.trip.distanceKm + i * KM_A_READING, elapsedSec = still.trip.elapsedSec + i * PERIOD_MS / 1_000)
        return still.copy(sample = s, trip = trip, gear = GearEstimator.estimate(s.speedKmh, s.rpm))
    }

    /** The flow behind the ViewModel's read-only [CockpitViewModel.state]. */
    @Suppress("UNCHECKED_CAST")
    private fun carOf(vm: CockpitViewModel): MutableStateFlow<VehicleUiState> {
        val f = vm.state.javaClass.declaredFields.single { StateFlow::class.java.isAssignableFrom(it.type) }.apply { isAccessible = true }
        return f.get(vm.state) as MutableStateFlow<VehicleUiState>
    }
}
