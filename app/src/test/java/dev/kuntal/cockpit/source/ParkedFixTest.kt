package dev.kuntal.cockpit.source

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.Parking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Item 10: the spot is taken from a fix no older than two minutes; an older one, or location switched off, gives none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ParkedFixTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lm = app.getSystemService(LocationManager::class.java)

    private fun fix(ageMs: Long) = Location(LocationManager.GPS_PROVIDER).apply {
        latitude = 12.9716; longitude = 77.5946; time = System.currentTimeMillis() - ageMs
        elapsedRealtimeNanos = TimeUnit.MILLISECONDS.toNanos(SystemClock.elapsedRealtime() - ageMs)
    }

    @Test fun `a fix a minute old is the spot, one ten minutes old is not, and none without permission`() {
        val feed = LocationFeed(app)
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix(60_000))
        assertNull("no permission, no position", feed.fresh(Parking.MAX_FIX_AGE_MS))
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        assertEquals(LatLon(12.9716, 77.5946), feed.fresh(Parking.MAX_FIX_AGE_MS))
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix(10 * 60_000))
        assertNull("ten minutes old may be the last turn but one", feed.fresh(Parking.MAX_FIX_AGE_MS))
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix(10_000))
        shadowOf(lm).setLocationEnabled(false)
        assertNull("location switched off", feed.fresh(Parking.MAX_FIX_AGE_MS))
    }
}
