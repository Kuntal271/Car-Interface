package dev.kuntal.cockpit

import android.Manifest
import android.app.Application
import android.location.LocationManager
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.Hosted
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The GPS held for the typing lock rests while another app is in front; held for "parked only" it goes on, runs happen there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ScreenSpeedGpsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val gpsOn get() = shadowOf(app.getSystemService(LocationManager::class.java)).locationUpdateListeners.isNotEmpty()
    private val car = mutableStateOf(VehicleUiState())
    private var h: Hosted? = null

    @After fun end() { h?.finish() }

    private fun show(parkedOnly: Boolean, typing: Boolean): Hosted {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        return Hosted { rememberScreenSpeedGps(app, car, parkedOnly, typing) }.also { h = it }
    }

    @Test fun aSearchFieldNobodySeesHoldsNoGps() {
        val h = show(parkedOnly = false, typing = true)
        assertTrue("on the screen", gpsOn)
        h.leave(); assertFalse("YouTube Music is in front", gpsOn)
        h.comeBack(); assertTrue("back", gpsOn)
    }

    @Test fun parkedOnlyKeepsItBehindOtherApps() {
        val h = show(parkedOnly = true, typing = true)
        h.leave(); assertTrue(gpsOn)
    }
}
