package dev.kuntal.cockpit.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.NavState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import android.location.Location
import android.location.LocationManager
import org.robolectric.annotation.Config

/** Meg's "navigate to …", "find …" and "stop navigation" reach the open map (the seam MegHost.navigator), and nothing starts early. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenMapsNavigatorTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test fun megsRouteGoesToTheOpenMapAndShowsIt() {
        // the car's last known position, as a phone that has had a fix keeps it (the map's GPS rests while it is not on screen)
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = ctx.getSystemService(LocationManager::class.java)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.9716; longitude = 77.5946; time = 1L
        })
        var built = 0
        var shown = 0
        val lost = mutableListOf<String>()
        val maps = lazy { built++; OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps, lost = { lost += it }) { shown++ }
        // before Meg asks for anything, the map is not built and cannot tell whether a route runs
        assertNull(n.active)
        n.stop()
        assertEquals(0, built)

        assertTrue(n.navigate("Toit Indiranagar"))
        assertEquals(1, shown)
        assertEquals("Toit Indiranagar", maps.value.nav.search.value.query)     // looked up around the car, to drive to
        assertEquals(false, n.active)                                            // nothing found yet: no drive
        assertEquals(emptyList<String>(), lost)

        assertTrue(n.search("petrol pump"))
        assertEquals(2, shown)
        assertEquals("petrol pump", maps.value.nav.search.value.query)

        n.stop()
        assertEquals(NavState.Idle, maps.value.nav.state.value)
        maps.value.nav.close()
    }

    @Test fun withNoPositionAtAllASpokenTripGoesToGoogleMaps() {
        val lost = mutableListOf<String>()
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps, lost = { lost += it }) { }
        assertTrue(n.navigate("airport"))
        assertEquals(listOf("airport"), lost)                                    // Meg says so and hands it to Google Maps
        assertEquals("", maps.value.nav.search.value.query)                      // nothing searched across the world
        maps.value.nav.close()
    }

    @Test fun aStopIsTakenOffOurRouteOnlyWhenThereIsOne() {
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { }
        assertFalse("no stops on the trip", n.removeStop(next = false))
        maps.value.nav.stops.restore(listOf(dev.kuntal.cockpit.data.Destination("A", "", dev.kuntal.cockpit.data.LatLon(12.97, 77.6)),
            dev.kuntal.cockpit.data.Destination("B", "", dev.kuntal.cockpit.data.LatLon(12.96, 77.61))))
        assertTrue(n.removeStop(next = false))
        assertEquals(listOf("A"), maps.value.nav.stops.list.value.map { it.name })
        assertTrue(n.removeStop(next = true))
        assertTrue(maps.value.nav.stops.list.value.isEmpty())
        maps.value.nav.close()
    }

    @Test fun whatTheOpenMapCannotDoGoesBackToGoogleMaps() {
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { }
        assertFalse(n.navigate("   "))
        assertFalse(n.search(""))
        assertFalse(maps.isInitialized())
    }

    // ---- Google Maps guiding already ----

    private class Said : NavSpeaker {
        val lines = mutableListOf<String>()
        override fun say(text: String) { lines += text }
        override fun stop() = Unit
        override fun shutdown() = Unit
    }

    private val exit = "test.google.exit"
    private fun exits() = shadowOf(ctx as android.app.Application).broadcastIntents.count { it.action == exit }

    private fun googleGuides(button: String?) {
        val n = android.app.Notification.Builder(ctx, "x").setContentTitle("250 m").setContentText("Turn left onto MG Road").setOngoing(true)
            .setCategory(android.app.Notification.CATEGORY_NAVIGATION)
        if (button != null) n.addAction(android.app.Notification.Action.Builder(null as android.graphics.drawable.Icon?, button,
            android.app.PendingIntent.getBroadcast(ctx, 1, android.content.Intent(exit), android.app.PendingIntent.FLAG_IMMUTABLE)).build())
        val maps = dev.kuntal.cockpit.data.NavGuide.MAPS
        NavWatch.posted(android.service.notification.StatusBarNotification(maps, maps, 1, null, android.os.Process.myUid(), 0, 0, n.build(),
            android.os.Process.myUserHandle(), 0L), ctx)
    }

    private fun waitFor(what: String, ok: () -> Boolean) {
        val until = System.nanoTime() + 10_000_000_000L
        while (!ok()) { assertTrue("timed out: $what", System.nanoTime() < until); Thread.sleep(10); shadowOf(android.os.Looper.getMainLooper()).idle() }
    }

    /** Our map with a router answering [routes] in turn, the car standing at MG Road. */
    private fun ourMap(said: Said, vararg routes: dev.kuntal.cockpit.data.Fetched<dev.kuntal.cockpit.data.Route>): OpenMaps {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(ctx.getSystemService(LocationManager::class.java)).setLastKnownLocation(LocationManager.GPS_PROVIDER,
            Location(LocationManager.GPS_PROVIDER).apply { latitude = 12.9756; longitude = 77.6066; time = 1L })
        ctx.getSharedPreferences("opennav", Context.MODE_PRIVATE).edit().clear().commit()
        val left = ArrayDeque(routes.toList())
        return OpenMaps.of(ctx) { said }.also { it.nav.routes = dev.kuntal.cockpit.data.RouteSource { _, _, _, _ -> left.removeFirst() } }
    }

    private val indiranagar = dev.kuntal.cockpit.data.Destination("100 Feet Road", "", dev.kuntal.cockpit.data.LatLon(12.9719, 77.6412))
    private fun found() = dev.kuntal.cockpit.data.Fetched.Ok(
        OpenRoute.parseRoute(requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText(), indiranagar)!!)

    @Test fun ourNewRouteEndsGooglesOnceItIsThereAndOnlyThen() {
        val said = Said()
        val maps = ourMap(said, dev.kuntal.cockpit.data.Fetched.Failed(dev.kuntal.cockpit.data.NetFail.NotFound), found(), found())
        try {
            googleGuides("Exit navigation")
            maps.nav.go(indiranagar)
            waitFor("no route") { maps.nav.state.value is NavState.Failed }
            assertEquals("no route of ours: Google's goes on", 0, exits())
            maps.nav.retry()
            waitFor("our route") { maps.nav.state.value is NavState.Guiding }
            assertEquals(1, exits())
            val first = (maps.nav.state.value as NavState.Guiding).route
            maps.nav.retry()
            waitFor("a new route on the way") { (maps.nav.state.value as? NavState.Guiding)?.route.let { it != null && it !== first } }
            assertEquals("only a new trip ends Google's", 1, exits())
            assertTrue("${said.lines}", said.lines.none { it == dev.kuntal.cockpit.data.NavPrompts.GOOGLE_TOO })
        } finally { NavWatch.reset(); maps.nav.stop(); maps.nav.close() }
    }

    @Test fun whenGooglesRouteCannotBeEndedFromHereTheDriverIsTold() {
        val said = Said()
        val maps = ourMap(said, found())
        try {
            googleGuides(button = null)
            maps.nav.go(indiranagar)
            waitFor("our route") { maps.nav.state.value is NavState.Guiding }
            waitFor("told") { dev.kuntal.cockpit.data.NavPrompts.GOOGLE_TOO in said.lines }
        } finally { NavWatch.reset(); maps.nav.stop(); maps.nav.close() }
    }
}
