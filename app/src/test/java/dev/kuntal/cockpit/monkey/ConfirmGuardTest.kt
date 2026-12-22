package dev.kuntal.cockpit.monkey

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The two-tap guards the monkey found leaking: a Delete armed on one trip must not delete another one. Driven through the real
 * screen, like the monkey (design coordinates of TripsScreen).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ConfirmGuardTest {
    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings() }      // demo data: six demo trips
    }

    private fun MonkeyHarness.trips() = ViewModelProvider(activity)[CockpitViewModel::class.java].data.value.trips.all()

    @Test fun deleteArmedOnOneTripDoesNotDeleteTheTripShownAfterAFilterChange() {
        val m = MonkeyHarness(0)
        m.start("Trips")
        val before = m.trips()
        m.tapDesign(259f, 556f); m.idle(SETTLE)          // the third trip in the list (rows start at 356, under the period tabs)
        m.tapDesign(1067f, 744f); m.idle(SETTLE)         // Delete: armed ("tap Delete again") for that trip
        m.tapDesign(178f, 320f); m.idle(SETTLE)          // the Week tab (head of the list): the newest trip is shown now
        m.tapDesign(1067f, 744f); m.idle(SETTLE)         // one tap on the newest trip's Delete
        assertEquals("one tap must only arm Delete for the trip on screen", before.map { it.id }, m.trips().map { it.id })
        m.tapDesign(1067f, 744f); m.idle(SETTLE)         // the second tap confirms
        assertEquals(before.drop(1).map { it.id }, m.trips().map { it.id })
        m.finish()
    }

    private companion object { const val SETTLE = 400L }
}
