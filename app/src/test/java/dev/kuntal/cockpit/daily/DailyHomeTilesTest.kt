package dev.kuntal.cockpit.daily

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.TripCheckpoint
import dev.kuntal.cockpit.data.TripCheckpointStore
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.io.File
import java.time.Duration

/**
 * Everyday: Home's record tiles are live (last trip, mileage, drive score). A drive that ends while Home is on shows at once, a
 * fill-up logged by voice moves the mileage, coming back to Home never flashes "Loading", and a trip the process was killed in the
 * middle of (core's checkpoint) shows whole on the next start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyHomeTilesTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val tiles = HomeLayout().withTile(0, HomeTile.LastTrip).withTile(1, HomeTile.Mileage).withTile(2, HomeTile.DriveScore)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false, home = tiles) }
        Meg.get(app).cancel()
        listOf("trips.tsv", "fuel.tsv", "service.tsv", "trip-open.txt").forEach { File(app.filesDir, it).delete() }
    }

    @After fun tearDown() {
        Meg.get(app).cancel()
        harnesses.forEach { runCatching { it.finish() } }
        SettingsStore.get(app).update { Settings() }
    }

    private fun rig(): DailyRig = DailyRig(MonkeyHarness(0).also { harnesses += it })
    private fun DailyRig.data() = ViewModelProvider(m.activity)[CockpitViewModel::class.java].data.value

    /** Real time for the store's writer thread and the IO read, with the main looper pumped meanwhile. */
    private fun DailyRig.until(ok: () -> Boolean) = waitFor(WAIT_MS, ok)

    private fun trip(id: Long, startMs: Long, km: Double) = TripRecord(
        id, startMs, startMs + 24 * 60_000L, km, 42.0, 88.0, null, null, emptyList(), emptyList(),
    )

    @Test fun finishADriveLookAtHomeTheLastTripIsThereAtOnce() {
        SettingsStore.get(app).update { it.copy(demoData = false) }            // only the owner's own trips
        val r = rig()
        r.m.start("Home")
        assertTrue("the tiles read once: ${r.texts()}", r.until { "Loading" !in r.texts() })
        val now = System.currentTimeMillis()
        r.data().trips.add(trip(now - 30 * 60_000L, now - 30 * 60_000L, 23.7))       // the drive just ended, Home on screen
        assertTrue("the Last trip tile shows it without leaving Home: ${r.texts()}", r.until { "23.7" in r.texts() })
    }

    @Test fun leavingHomeAndComingBackNeverFlashesLoading() {
        val r = rig()
        r.m.start("Home")
        assertTrue(r.until { "Loading" !in r.texts() })
        r.dock(SETTINGS_SLOT)
        r.dock(HOME_SLOT, settle = MonkeyHarness.FRAME_MS)                          // the very first frame back on Home
        assertFalse("the last values at once, no Loading frame: ${r.texts()}", "Loading" in r.texts())
    }

    @Test fun aColdStartAfterAKillShowsTheRestoredTripWhole() {
        val now = System.currentTimeMillis()
        val open = trip(now - 3 * 3_600_000L, now - 3 * 3_600_000L, 41.2)
        // killed mid-drive hours ago: the trip was over; core puts it into the history on the next start
        TripCheckpointStore(File(app.filesDir, "trip-open.txt")).write(TripCheckpoint(now - 2 * 3_600_000L, "tcp:192.168.0.10:35000", TripState(), open))
        SettingsStore.get(app).update { it.copy(demoData = false) }
        val r = rig()
        r.m.start("Home")
        assertTrue("the restored trip, its distance and its time: ${r.texts()}", r.until { "41.2" in r.texts() })
        assertFalse("no half state left behind", "Loading" in r.texts())
    }

    @Test fun logFuelByVoiceWhileHomeShowsAndTheMileageMoves() {
        dev.kuntal.cockpit.testing.FreshMeg.reset()               // her microphone belongs to this test's Application
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val c = ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService")
        shadowOf(app.packageManager).addServiceIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForService(c, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
        ShadowSpeechRecognizer.reset()
        val r = rig()
        r.m.start("Home")
        // the demo's invented fills are named as such, and the owner's first one replaces them (night review C16)
        assertTrue(r.until { r.texts().any { it == "Demo fill-ups" } })
        val before = "Demo fill-ups"
        val fills = r.data().fuel.all().count { !it.demo }              // the driver's own: the demo's two go once he logs one
        val meg = Meg.get(app)
        meg.begin(byVoice = true); r.m.idle(DailyRig.SETTLE)
        val said = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("umm 30 litre petrol dalwaya 3200 ka")) }
        Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(said)
        val seen = LinkedHashSet<String>()                        // what she went through, for the message
        val logged = r.until { seen += meg.ui.value.toString(); r.data().fuel.all().count { !it.demo } == fills + 1 }
        assertTrue("she logged it: $seen", logged)
        meg.cancel(); r.m.idle(DailyRig.SETTLE)
        assertTrue("the Mileage tile counts it while Home is on ($before before): ${r.texts()}",
            r.until { r.texts().any { it == "1 fill-up logged" } && r.texts().none { it == before } })
    }

    private companion object {
        const val WAIT_MS = 4_000L
        const val SETTINGS_SLOT = 7
        const val HOME_SLOT = 0
    }
}
