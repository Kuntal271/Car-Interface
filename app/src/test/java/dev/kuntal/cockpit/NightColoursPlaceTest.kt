package dev.kuntal.cockpit

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NightPlace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cockpit's night colours read the car's last known position each time they check, and hand it to the run overlay ([NightPlace]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class NightColoursPlaceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @After fun clean() { NightPlace.known = null }

    private fun colours(position: () -> LatLon?) = NightColours(SettingsStore.get(app), { null }, mutableStateOf(null), {}, position)

    @Test fun theLastKnownPositionIsWhatTheSunIsReckonedFrom() {
        val guwahati = LatLon(26.14, 91.74)
        colours { guwahati }.refresh()
        assertEquals(guwahati, NightPlace.known)
    }

    @Test fun withoutTheLocationNothingIsKnownAndTheTimeZoneDecides() {
        NightPlace.known = LatLon(26.14, 91.74)            // known a moment ago; then the permission was taken back
        colours { null }.refresh()
        assertNull(NightPlace.known)
    }
}
