package dev.kuntal.cockpit.source

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.HubHold
import dev.kuntal.cockpit.data.SourceKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The car link's foreground service (ADR-0008 part 3): up while a real adapter is selected, gone with the simulator, never started
 * on the phone demo, and stopped with the core that started it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class VehicleServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shadow get() = shadowOf(app)
    private var core: CockpitCore? = null

    @After fun end() {
        core?.close()
        SettingsStore.get(app).update { it.copy(carData = true, source = SourceKind.Simulator) }       // the store outlives the test
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun waitFor(what: String, ok: () -> Boolean) {
        val until = System.nanoTime() + 10_000_000_000L
        while (!ok()) { assertTrue("timed out: $what", System.nanoTime() < until); Thread.sleep(20); idle(50) }
    }
    private fun source(kind: SourceKind) =
        SettingsStore.get(app).update { it.copy(source = kind, tcpHost = "127.0.0.1", tcpPort = 1) }     // a port that refuses at once
    private fun started(): Intent? = generateSequence { shadow.nextStartedService }.lastOrNull { it.component?.className == VehicleService::class.java.name }
    private fun stopped(): Boolean = generateSequence { shadow.nextStoppedService }.any { it.component?.className == VehicleService::class.java.name }

    @Test fun onThePhoneDemoWithTheSimulatorNothingIsHeld() {
        source(SourceKind.Simulator)
        core = CockpitCore.get(app)
        idle(60_000)
        assertNull("no service for the simulator: nothing drains the phone", started())
        assertTrue(core!!.running)
    }

    @Test fun theServiceFollowsTheSourceUpWithTheAdapterAndDownWithTheSimulator() {
        core = CockpitCore.get(app)
        idle(1_000)
        assertNull(started())
        source(SourceKind.ObdTcp)
        var up: Intent? = null
        waitFor("the service started for the adapter") { up = up ?: started(); up != null }
        assertEquals(HubHold.Looking.name, up!!.getStringExtra("hold"))
        generateSequence { shadow.nextStoppedService }.count()           // the start-up release, from before the adapter
        source(SourceKind.Simulator)
        waitFor("the service stopped with the simulator") { stopped() }
        idle(1_000)
        assertNull("not started again", started())
    }

    /** Night C25: a route on the simulator holds the service with the location type, and lets it go when the route ends. */
    @Test fun aRouteOnTheSimulatorIsHeldWithLocationAndLetGoWhenItEnds() {
        source(SourceKind.Simulator)
        core = CockpitCore.get(app)
        idle(1_000)
        assertNull(started())
        try {
            dev.kuntal.cockpit.data.RouteRunning.on.value = true
            var up: Intent? = null
            waitFor("held for the route") { up = up ?: started(); up != null }
            assertEquals(HubHold.Guiding.name, up!!.getStringExtra("hold"))
            assertEquals(android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, VehicleService.type(HubHold.Guiding, true))
            assertEquals("an adapter's link and the route's GPS together",
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                VehicleService.type(HubHold.Connected, true))
            dev.kuntal.cockpit.data.RouteRunning.on.value = false
            waitFor("let go when the route ends") { stopped() }
        } finally { dev.kuntal.cockpit.data.RouteRunning.on.value = false }
    }

    @Test fun theServiceStopsWithTheCoreThatStartedIt() {
        source(SourceKind.ObdTcp)
        val c = CockpitCore.get(app).also { core = it }
        waitFor("held") { started() != null }
        generateSequence { shadow.nextStoppedService }.count()
        c.close()
        assertTrue(stopped())
        assertFalse("the hold and the car watch end with the core", c.running)
        core = null
    }

    @Test fun theServiceIsQuietLowAndOpensCockpitAndSaysWhetherTheCarAnswers() {
        val i = Intent(app, VehicleService::class.java).putExtra("hold", HubHold.Looking.name)
        val controller = Robolectric.buildService(VehicleService::class.java, i).create().startCommand(0, 1)
        val n = shadowOf(controller.get()).lastForegroundNotification
        assertNotNull("promoted to the foreground", n)
        assertEquals(VehicleService.LOOKING, n.extras.getString("android.title"))
        assertNotNull("a tap opens Cockpit", n.contentIntent)
        val ch = (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).getNotificationChannel(VehicleService.CHANNEL)
        assertEquals(NotificationManager.IMPORTANCE_LOW, ch.importance)
        assertNull("no sound", ch.sound)
        controller.withIntent(Intent(i).putExtra("hold", HubHold.Connected.name)).startCommand(0, 2)
        assertEquals(VehicleService.TITLE, shadowOf(controller.get()).lastForegroundNotification.extras.getString("android.title"))
        controller.destroy()
        core = CockpitCore.current()                        // the service's onCreate started the core, as after a restart by Android
    }

    // ---- a route under way when Android stopped Cockpit behind another app ----

    private val toit = dev.kuntal.cockpit.data.Destination("Toit Brewpub", "Indiranagar", dev.kuntal.cockpit.data.LatLon(12.9719, 77.6412))
    private val navPrefs get() = app.getSharedPreferences("opennav", Context.MODE_PRIVATE)

    private fun notices() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getString("android.title") }

    private fun keptRoute() {
        val body = requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText()
        NavStore(navPrefs) { System.currentTimeMillis() - 60_000 }.save(toit)
        RouteFile(java.io.File(app.filesDir, "nav-route.json")).save(OpenRoute.parseRoute(body, toit))
    }

    /** Only the service comes back, no screen: the route is guided again, and a notice says so. */
    @Test fun aRouteUnderWayGoesOnWhenOnlyTheServiceComesBack() {
        source(SourceKind.ObdTcp)
        keptRoute()
        val controller = Robolectric.buildService(VehicleService::class.java, Intent(app, VehicleService::class.java)).create()
        core = CockpitCore.current()
        try {
            waitFor("guided again") { OpenMaps.running(app)?.nav?.state?.value is dev.kuntal.cockpit.data.NavState.Guiding }
            assertTrue("${notices()}", "Carrying on to Toit Brewpub" in notices())
        } finally {
            OpenMaps.running(app)?.nav?.stop()
            controller.destroy()
        }
    }

    /** Android gives a position behind another app only to a hold taken with Cockpit on screen: opening it takes the hold again. */
    @Test fun openingCockpitRenewsTheHoldOfARouteTakenUpBehindAnotherApp() {
        source(SourceKind.ObdTcp)
        keptRoute()
        val controller = Robolectric.buildService(VehicleService::class.java, Intent(app, VehicleService::class.java)).create()
        val c = CockpitCore.current()!!.also { core = it }
        try {
            waitFor("held for the route") { started()?.getBooleanExtra("route", false) == true }
            idle(1_000)
            generateSequence { shadow.nextStartedService }.count()
            c.front(true)
            waitFor("held again from the screen") { started()?.getBooleanExtra("route", false) == true }
            c.front(true)
            c.front(false)
            idle(1_000)
            assertNull("not taken from the background again", started())
        } finally {
            OpenMaps.running(app)?.nav?.stop()
            controller.destroy()
        }
    }

    /** Google Maps guides by the time the service is back: one route is enough. */
    @Test fun theRouteIsNotTakenUpOverGoogles() {
        keptRoute()
        val n = android.app.Notification.Builder(app, "x").setContentTitle("250 m").setContentText("Turn left onto MG Road").setOngoing(true)
            .setCategory(android.app.Notification.CATEGORY_NAVIGATION).build()
        val maps = dev.kuntal.cockpit.data.NavGuide.MAPS
        try {
            NavWatch.posted(android.service.notification.StatusBarNotification(maps, maps, 1, null, android.os.Process.myUid(), 0, 0, n,
                android.os.Process.myUserHandle(), 0L), app)
            core = CockpitCore.get(app)
            repeat(20) { idle(1_000); Thread.sleep(5) }
            assertNull(OpenMaps.running(app))
        } finally { NavWatch.reset() }
    }

    @Test fun withNoRouteKeptTheMapIsNotBuilt() {
        navPrefs.edit().clear().commit()
        core = CockpitCore.get(app)
        repeat(20) { idle(1_000); Thread.sleep(5) }
        assertNull(OpenMaps.running(app))
    }

    @Test fun withCockpitInFrontItsScreenTakesTheRouteUp() {
        keptRoute()
        core = CockpitCore.get(app).also { it.front(true) }
        repeat(20) { idle(1_000); Thread.sleep(5) }
        assertNull(OpenMaps.running(app))
        assertTrue("${notices()}", notices().none { it?.startsWith("Carrying on") == true })
    }

    /** A drive cut by the process's end a moment ago, as its checkpoint left it. */
    private fun openTrip(sourceKey: String) {
        val now = System.currentTimeMillis()
        val trip = dev.kuntal.cockpit.data.TripRecord(1, now - 600_000, now - 5_000, 9.0, 55.0, 80.0, null, null, emptyList(), emptyList())
        val file = java.io.File(app.filesDir, "trip-open.txt")
        assertTrue(dev.kuntal.cockpit.data.TripCheckpointStore(file)
            .write(dev.kuntal.cockpit.data.TripCheckpoint(now - 5_000, sourceKey, dev.kuntal.cockpit.data.TripState(), trip)))
    }

    /** Android restarted the process behind another app: a hold from there gets no position, so it is taken again on screen. */
    @Test fun openingCockpitTakesTheGpsHoldAgain() {
        shadow.grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        SettingsStore.get(app).update { it.copy(carData = false, source = SourceKind.Gps) }
        openTrip(dev.kuntal.cockpit.data.Settings.GPS_KEY)
        core = CockpitCore.get(app)
        var up: Intent? = null
        waitFor("held for the open trip") { up = up ?: started(); up != null }
        assertEquals(HubHold.Gps.name, up!!.getStringExtra("hold"))
        core!!.front(true); idle(100)
        assertEquals("taken again from the screen", HubHold.Gps.name, started()?.getStringExtra("hold"))
        core!!.front(false); idle(100)
        assertNull(started())
    }

    /** What the hold was before the last process's open trip is read is not known: the service Android restarted is not stopped for it. */
    @Test fun aServiceJustRestartedIsNotStoppedBeforeTheOpenTripIsRead() {
        shadow.grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        SettingsStore.get(app).update { it.copy(carData = false, source = SourceKind.Gps) }
        openTrip(dev.kuntal.cockpit.data.Settings.GPS_KEY)
        val disk = SlowDisk()
        core = CockpitCore::class.java.getDeclaredConstructor(Application::class.java, kotlinx.coroutines.CoroutineDispatcher::class.java)
            .apply { isAccessible = true }.newInstance(app, disk)
        idle(1_000)
        assertFalse("stopped before the trip was read", stopped())
        disk.answer()
        var up: Intent? = null
        waitFor("held for the open trip") { up = up ?: started(); up != null }
        assertEquals(HubHold.Gps.name, up!!.getStringExtra("hold"))
        assertFalse(stopped())
    }

    /** Runs nothing until [answer]. */
    private class SlowDisk : kotlinx.coroutines.CoroutineDispatcher() {
        private val waiting = mutableListOf<Pair<kotlin.coroutines.CoroutineContext, Runnable>>()
        private var ready = false
        @Synchronized override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
            if (ready) kotlinx.coroutines.Dispatchers.IO.dispatch(context, block) else waiting += context to block
        }
        @Synchronized fun answer() { ready = true; waiting.forEach { (c, b) -> dispatch(c, b) } }
    }

    /** The fix asked for at a trip's start or stop, refused for want of permission, was remembered and kept the GPS on later. */
    @Test fun aRefusedFixDoesNotKeepTheGpsOnAfterTheMapIsLeft() {
        source(SourceKind.ObdTcp)
        openTrip(SettingsStore.get(app).flow.value.sourceKey)
        core = CockpitCore.get(app)
        waitFor("the trip is open") { core!!.hub.tripOpen.value }
        idle(5_000)
        shadow.grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val feed = LocationFeed.of(app)
        assertTrue("control: the map gets the GPS", feed.hold("map"))
        feed.release("map")
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        assertEquals(emptyList<Any>(), shadowOf(lm).getLocationUpdateListeners())
    }
}
