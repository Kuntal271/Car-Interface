package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kuntal.cockpit.data.CarAlerts
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/** A reading of Home in amber when it is one to worry about: the reading that stands there now, in every kind of Home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeVitalInkTest {
    private var ts = 1_000L
    private val st = mutableStateOf(VehicleUiState())
    private var settings by mutableStateOf(Settings())
    private var page: Page? = null

    @After fun close() { page?.close(); ShadowChoreographer.setPaused(false) }

    private fun home(palette: Palette, vararg vitals: HomeVital): Page {
        page?.close(); choose(*vitals)
        return Page {
            CompositionLocalProvider(LocalSettings provides settings) { DesignCanvas(palette) { HomeScreen(st, HomeContent.EMPTY, onAction = {}) } }
        }.also { page = it }
    }

    private fun choose(vararg vitals: HomeVital) { settings = Settings(home = HomeLayout(vitals = vitals.toList())) }

    /** The engine running at these figures for longer than the battery's hold. */
    private fun Page.drive(volts: Double, coolant: Double = 90.0) = repeat(3) {
        ts += CarAlerts.HOLD_MS
        st.value = VehicleUiState(sample = VehicleSample(ts, rpm = 2_000.0, speedKmh = 40.0, coolantC = coolant, loadPct = 33.0, batteryV = volts, fuelPct = 50.0))
        frames(3)
    }

    @Test fun aReadingSwappedInByVoiceBringsItsOwnRule() {
        val p = home(FordPalette, HomeVital.Coolant, HomeVital.EngineLoad)
        p.drive(volts = 12.0)
        choose(HomeVital.Coolant, HomeVital.Battery); p.frames()
        p.drive(volts = 12.0)
        assertEquals("the alternator is dead", FordPalette.warn, p.ink("12.0"))
    }

    @Test fun aReadingThatTakesTheHotCoolantsPlaceIsNotAmber() {
        val p = home(FordPalette, HomeVital.Coolant, HomeVital.EngineLoad)
        p.drive(volts = 14.2, coolant = 118.0)
        assertEquals(FordPalette.warn, p.ink("118"))
        choose(HomeVital.Battery, HomeVital.EngineLoad); p.frames()
        assertNotEquals("14.2 V is well", FordPalette.warn, p.ink("14.2"))
    }

    @Test fun aBatteryNotChargingIsAmberOnAPictureToo() {
        for (id in listOf("FourColour", "Vitrail", "Highway")) {                 // one look for each layout
            val palette = Themes.byId(id).palette
            val p = home(palette, HomeVital.Battery, HomeVital.Coolant)
            p.drive(volts = 14.2)
            assertNotEquals("$id: 14.2 V is well", palette.warn, p.ink("14.2"))
            p.drive(volts = 12.0)
            assertEquals("$id: 12.0 V with the engine running", palette.warn, p.ink("12.0"))
        }
    }
}
