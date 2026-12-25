package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/** The Drive faces in every look and while the owner changes a setting by voice: the main reading is whole, and the shift light follows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveFacesFitTest {
    private val st = mutableStateOf(VehicleUiState())
    private var settings by mutableStateOf(Settings())
    private var look by mutableStateOf(Themes.all.first().palette)
    private var page: Page? = null

    @After fun close() { page?.close(); ShadowChoreographer.setPaused(false) }

    private fun show(face: DriveVariant): Page = Page {
        CompositionLocalProvider(LocalSettings provides settings) {
            DesignCanvas(look) {
                when (face) {
                    DriveVariant.Cluster -> DriveScreen(st)
                    DriveVariant.Boost -> DriveBoostScreen(st, DriveExtras()) {}
                    DriveVariant.Cruise -> DriveCruiseScreen(st, DriveExtras()) {}
                }
            }
        }
    }.also { page = it }

    @Test fun theCruiseSpeedIsWholeInEveryLook() {
        val p = show(DriveVariant.Cruise)
        val short = mutableListOf<String>()
        for (t in Themes.all) for (kmh in listOf(8, 88, 100, 118, 188)) {
            look = t.palette; st.value = VehicleUiState(sample = VehicleSample(1, speedKmh = kmh.toDouble())); p.frames(3)
            if (p.cut("$kmh")) short += "${t.name} at $kmh"
        }
        assertEquals("the speed is cut", emptyList<String>(), short)
    }

    @Test fun theBoostReadingIsWholeInEveryLook() {
        val p = show(DriveVariant.Boost)
        val short = mutableListOf<String>()
        val unit = mapOf(PressureUnit.BAR to listOf(-62.0, 95.0, 148.0), PressureUnit.PSI to listOf(-99.9, 137.9), PressureUnit.KPA to listOf(-100.0, 148.0))
        for (t in Themes.all) for ((u, readings) in unit) for (kpa in readings) {
            look = t.palette; settings = Settings(pressureUnit = u)
            st.value = VehicleUiState(sample = VehicleSample(1, mapKpa = 100.0 + kpa, baroKpa = 100.0)); p.frames(3)
            if (p.cut(Fmt.boost(kpa, u))) short += "${t.name}: ${Fmt.boost(kpa, u)}"
        }
        assertEquals("the reading is cut", emptyList<String>(), short)
    }

    @Test fun theBoostReadingKeepsOneSizeAsItChanges() {
        val p = show(DriveVariant.Boost)
        for (t in Themes.all) {
            look = t.palette
            val sizes = listOf(-62.0, 11.0, 0.0, 95.0).map { kpa ->
                st.value = VehicleUiState(sample = VehicleSample(1, mapKpa = 100.0 + kpa, baroKpa = 100.0)); p.frames(3)
                p.laid(p.node(Fmt.boost(kpa, PressureUnit.BAR))).layoutInput.style.fontSize
            }
            assertEquals("${t.name}: $sizes", 1, sizes.distinct().size)
        }
    }

    @Test fun theShiftHintFollowsAShiftLightSetByVoice() {
        settings = Settings(shiftRpm = 5_200)
        st.value = VehicleUiState(sample = VehicleSample(1, rpm = 4_300.0, speedKmh = 40.0), gear = 3)
        val p = show(DriveVariant.Cruise)
        assertFalse("${p.texts()}", p.texts().any { it.startsWith("Shift up") })
        settings = Settings(shiftRpm = 4_500); p.frames()
        assertTrue("${p.texts()}", p.texts().any { it.startsWith("Shift up") })
    }

    @Test fun theShiftBarFollowsAShiftLightAndARedlineSetByVoice() {
        look = FordPalette
        settings = Settings(shiftRpm = 5_200, redlineRpm = 6_000)
        st.value = VehicleUiState(sample = VehicleSample(1, rpm = 4_300.0, speedKmh = 40.0), gear = 3)
        val p = show(DriveVariant.Cluster).also { it.frames(GLIDE) }
        val cyan = FordPalette.cyan.toArgb(); val warn = FordPalette.warn.toArgb()
        // the bar runs from x 48 to 1008 over the 2,000 rpm below the shift light: 4,300 is a good half of the way to 5,200, near the end to 4,500
        fun lit(ink: Int) = p.picture().let { b -> (840..900).any { b.getPixel(it, BAR_Y) == ink } }
        assertFalse("not lit that far for 5,200", lit(cyan))
        settings = Settings(shiftRpm = 4_500, redlineRpm = 6_000); p.frames(GLIDE)
        assertTrue("lit that far for 4,500", lit(cyan))
        settings = Settings(shiftRpm = 4_500, redlineRpm = 4_200); p.frames()
        assertTrue("past the new redline", lit(warn))
    }

    private companion object { const val BAR_Y = 81; const val GLIDE = 60 }
}
