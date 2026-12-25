package dev.kuntal.cockpit.source

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLocationManager

/** QA breaks for the GPS feed: who holds it, providers coming and going, and nonsense fixes. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class LocationFeedBreak2Test {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val lm = app.getSystemService(LocationManager::class.java)
    private val shadow: ShadowLocationManager get() = shadowOf(lm)

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
    }

    private fun loc(provider: String, lat: Double = 12.97, lon: Double = 77.6, ageMs: Long = 0) = Location(provider).apply {
        latitude = lat
        longitude = lon
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = (SystemClock.elapsedRealtime() - ageMs) * 1_000_000L
    }

    private fun send(l: Location) {
        shadow.simulateLocation(l)
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The unit just booted, no GPS fix yet: the network's fix must show the car (it is all there is). */
    @Test fun aNetworkFixShowsBeforeTheGpsHasOne() {
        val f = LocationFeed(app)
        assertTrue(f.hold("map"))
        send(loc(LocationManager.NETWORK_PROVIDER))
        assertNotNull(f.fix.value)
    }

    /** A fresh GPS fix wins over the network's for a while; a stale one does not. */
    @Test fun gpsWinsWhileFreshThenTheNetworkTakesOver() {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1))          // well after boot
        val f = LocationFeed(app)
        f.hold("map")
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.0))
        send(loc(LocationManager.NETWORK_PROVIDER, lat = 13.0))
        assertEquals(12.0, f.fix.value!!.lat, 0.0)
    }

    /** A mock-location app or a broken receiver sends a point off the earth: the last real fix stays. */
    @Test fun aFixOffTheEarthDoesNotReplaceTheLastGoodOne() {
        val f = LocationFeed(app)
        f.hold("map")
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.97))
        send(loc(LocationManager.GPS_PROVIDER, lat = 200.0, lon = 500.0))
        assertEquals(12.97, f.fix.value!!.lat, 0.0)
    }

    /** A speed that is not a number would let the driver type while moving (the typing lock compares it); it is no speed. */
    @Test fun aNonsenseSpeedOrBearingIsDropped() {
        val f = LocationFeed(app)
        f.hold("map")
        send(loc(LocationManager.GPS_PROVIDER).apply { speed = Float.NaN })
        val s = f.fix.value!!.speedMps
        assertTrue("speed $s", s == null || (s.isFinite() && s >= 0f))
        send(loc(LocationManager.GPS_PROVIDER).apply { speed = -5f })
        val s2 = f.fix.value!!.speedMps
        assertTrue("speed $s2", s2 == null || (s2.isFinite() && s2 >= 0f))
    }

    /** Two holders: the GPS runs until the last lets go, and fixes stop reaching the feed after that. */
    @Test fun theGpsRunsUntilTheLastHolderLetsGo() {
        val f = LocationFeed(app)
        f.hold("map")
        f.hold("nav")
        f.release("map")
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.5))
        assertEquals(12.5, f.fix.value!!.lat, 0.0)
        f.release("nav")
        assertTrue(shadow.getLocationUpdateListeners().isEmpty())
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.6))
        assertEquals(12.5, f.fix.value!!.lat, 0.0)
    }

    /** Location turned off and on again while the map is open: fixes come back without reopening it. */
    @Test fun providersOffThenOnStillDeliver() {
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        val f = LocationFeed(app)
        assertTrue(f.hold("map"))
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.4))
        assertEquals(12.4, f.fix.value!!.lat, 0.0)
    }

    /** Not allowed: holding says so and starts nothing; allowed later, the next hold starts. */
    @Test fun notAllowedThenAllowed() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val f = LocationFeed(app)
        assertFalse(f.hold("map"))
        send(loc(LocationManager.GPS_PROVIDER))
        assertNull(f.fix.value)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        assertTrue(f.hold("map"))
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.3))
        assertEquals(12.3, f.fix.value!!.lat, 0.0)
    }

    /** Location switched off for the whole unit: the last fix the feed holds is not where the car is now (honest navigation). */
    @Test fun locationOffKnowsNoPosition() {
        val f = LocationFeed(app)
        f.hold("map")
        send(loc(LocationManager.GPS_PROVIDER))
        assertNotNull(f.lastKnown())
        shadow.setLocationEnabled(false)
        assertEquals(null, f.lastKnown())
    }

    /** With an adapter the GPS rests on a long stretch; another app's newer position is nearer the truth than our fix from the start. */
    @Test fun anOldFixGivesWayToANewerOneButNotWhileFresh() {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1))
        val f = LocationFeed(app)
        f.hold("start-fix")
        send(loc(LocationManager.GPS_PROVIDER, lat = 12.0))
        f.release("start-fix")
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5))
        shadow.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, loc(LocationManager.NETWORK_PROVIDER, lat = 12.1))
        assertEquals("a recent fix of ours is the car's place", 12.0, f.lastKnown()!!.lat, 0.0)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(40))
        assertEquals(12.1, f.lastKnown()!!.lat, 0.0)
        shadow.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, loc(LocationManager.NETWORK_PROVIDER, lat = 12.2, ageMs = 60 * 60_000L))
        assertEquals("an older one is not", 12.0, f.lastKnown()!!.lat, 0.0)
    }

    /** Android fixes how exact a request is when it is made: "Make precise" while the GPS runs makes it again, for the same holders. */
    @Test fun preciseAllowedLaterIsTakenUpByAGpsAlreadyRunning() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val f = LocationFeed(app)
        fun registered() = shadow.getLegacyLocationRequests(LocationManager.GPS_PROVIDER)
        assertTrue(f.hold("speed"))
        val first = registered().single()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        f.refresh()
        val second = registered().single()
        assertTrue("the rough request is still the one running", first !== second)
        f.refresh()
        assertTrue("made again for nothing", registered().single() === second)
        f.release("speed")
        f.refresh()
        assertTrue("nobody holds it: it stays off", shadow.getLocationUpdateListeners().isEmpty())
    }
}
