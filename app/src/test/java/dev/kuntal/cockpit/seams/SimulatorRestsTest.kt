package dev.kuntal.cockpit.seams

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.SourceKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The simulator ends [dev.kuntal.cockpit.data.VehicleHub.KEEP_MS] after the last screen: the process's own followers of the car
 * (how far it drove, whether it stands) kept it running for good. Night review, architecture 9.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SimulatorRestsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var core: CockpitCore? = null

    @After fun end() { core?.close() }

    private fun until(ok: () -> Boolean): Boolean {
        val end = System.nanoTime() + 10_000_000_000L
        while (!ok() && System.nanoTime() < end) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }
        return ok()
    }

    @Test fun withNoScreenTheSimulatorStops() {
        SettingsStore.get(app).update { it.copy(source = SourceKind.Simulator) }
        val hub = CockpitCore.get(app).also { core = it }.hub
        val screen = CoroutineScope(Dispatchers.Main).launch { hub.states.collect { } }
        assertTrue("control: a screen sees the car", until { hub.states.replayCache.isNotEmpty() })
        screen.cancel()
        assertTrue("still running with nobody watching", until { hub.states.replayCache.isEmpty() })
    }
}
