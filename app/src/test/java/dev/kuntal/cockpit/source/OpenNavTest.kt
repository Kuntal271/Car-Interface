package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NetFail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The split screen's own navigation: routing, following, rerouting, arriving, and what survives a restart. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenNavTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val places by lazy { res("nominatim_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private var wall = 1_700_000_000_000L
    private val asked = mutableListOf<String>()
    private var answer: (String) -> String? = { url -> if (url.contains("nominatim")) places else osrm }
    private val fixes = MutableStateFlow<GeoFix?>(null)

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private var known: LatLon? = null

    private fun TestScope.nav(p: SharedPreferences? = prefs): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute { url -> asked += url; answer(url) }, p, fixes, kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall }, lastKnown = { known })
    }

    @Test fun aDestinationBeforeTheFirstFixWaitsForTheGps() = runTest {
        val n = nav()
        n.go(to)
        assertEquals(NavState.Planning(to, waitingForGps = true), n.state.value)
        assertEquals(0, asked.size)
        fixes.value = start
        val g = n.state.value as NavState.Guiding
        assertEquals(4, g.route.steps.size)                                       // the name change is no step (night M19)
        assertTrue(g.progress!!.leftM > 4_000)
        assertEquals(listOf(to), n.recents.value)
    }

    @Test fun leavingTheRouteAsksForANewOneAfterThreeFixes() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        assertEquals(1, asked.size)
        now += 10_000
        val away = GeoFix(12.99, 77.60, 0f, 10f)                                 // ~2 km north of the route
        fixes.value = away
        fixes.value = away.copy(lat = 12.9901)
        assertEquals(1, asked.size)
        fixes.value = away.copy(lat = 12.9902)
        assertEquals(2, asked.size)
        assertTrue(asked.last(), asked.last().contains("12.990200"))
    }

    @Test fun aFailedRerouteKeepsTheOldRouteAndSaysSo() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        answer = { null }
        now += 10_000
        for (i in 0..2) fixes.value = GeoFix(12.99 + i * 1e-4, 77.60, 0f, 10f)
        val g = n.state.value as NavState.Guiding
        assertTrue(g.offline)
        assertTrue(!g.rerouting)
    }

    @Test fun noInternetIsRetriedOnItsOwn() = runTest {
        answer = { null }
        val n = nav()
        fixes.value = start
        n.go(to)
        assertEquals(NavState.Failed(to, NetFail.Offline), n.state.value)
        answer = { osrm }
        fixes.value = start.copy(lat = 12.97561)
        assertEquals(1, asked.size)                                              // too soon
        now += 25_000
        fixes.value = start.copy(lat = 12.97562)
        assertTrue(n.state.value is NavState.Guiding)
    }

    @Test fun arrivingEndsTheDriveAndForgetsIt() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        assertTrue(prefs.contains("nav.to"))
        fixes.value = GeoFix(12.97192, 77.64118)
        assertEquals(NavState.Arrived(to), n.state.value)
        assertTrue(!prefs.contains("nav.to"))
        now += 61_000
        fixes.value = GeoFix(12.97193, 77.64118)
        assertEquals(NavState.Idle, n.state.value)
    }

    @Test fun aRestartMidDriveCarriesOn() = runTest {
        nav().let { fixes.value = start; it.go(to) }
        fixes.value = null
        val again = nav()
        assertEquals(NavState.Planning(to, waitingForGps = true), again.state.value)
        assertEquals(listOf(to), again.recents.value)
        fixes.value = start
        assertTrue(again.state.value is NavState.Guiding)
    }

    @Test fun anOldDriveIsNotResumed() = runTest {
        nav().let { fixes.value = start; it.go(to) }
        wall += 3 * 60 * 60 * 1000L
        assertEquals(NavState.Idle, nav().state.value)
        assertTrue(!prefs.contains("nav.to"))
    }

    @Test fun stopForgetsTheDestinationButNotTheRecents() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        n.stop()
        assertEquals(NavState.Idle, n.state.value)
        assertEquals(NavState.Idle, nav().state.value)
        assertEquals(listOf(to), nav().recents.value)
    }

    @Test fun recentsAreFewAndUnique() = runTest {
        val n = nav()
        fixes.value = start
        for (i in 0..8) n.go(Destination("Place $i", "", LatLon(12.9 + i * 0.01, 77.6)))
        n.go(Destination("Place 3", "", LatLon(12.93, 77.6)))
        assertEquals(listOf("Place 3", "Place 8", "Place 7", "Place 6", "Place 5"), n.recents.value.map { it.name })
    }

    @Test fun corruptStoredPlacesAreIgnored() = runTest {
        prefs.edit().putString("nav.recents", "\n\tonly\tthree\nGood\t\t12.9\t77.6\nNaN\t\tNaN\t1\nBad\t\t1\t999").putString("nav.to", "x").commit()
        val n = nav()
        assertEquals(listOf("Good"), n.recents.value.map { it.name })
        assertEquals(NavState.Idle, n.state.value)
    }

    @Test fun tabsAndNewlinesInANameCannotBreakTheStore() = runTest {
        val n = nav()
        fixes.value = start
        n.go(Destination("Café\t\"Blue\"\nTokai 🚗", "a\tb", LatLon(12.95, 77.6)))
        assertEquals("Café \"Blue\" Tokai 🚗", nav().recents.value.single().name)
    }

    @Test fun searchFindsPlacesAndSaysWhenItCannot() = runTest {
        val n = nav()
        n.find("Indiranagar")
        assertEquals(3, n.search.value.results.size)
        answer = { "[]" }
        n.find("zzzz")
        assertEquals(NetFail.NotFound, n.search.value.failed)
        answer = { null }
        n.find("x")
        assertEquals(NetFail.Offline, n.search.value.failed)
        n.find("   ")
        assertEquals("", n.search.value.query)
    }

    /**
     * A spoken destination is driven to without a tap: the place named exactly so, else the search's best match (the owner's report:
     * "set the destination" was answered and nothing was set, because several matches waited for a pick on a screen not shown).
     */
    @Test fun aSpokenPlaceIsDrivenToWithoutATap() = runTest {
        val n = nav()
        fixes.value = start
        val got = mutableListOf<Destination?>()
        n.navigateTo("indiranagar") { got += it }                               // three places, the first named exactly so
        assertTrue(n.state.value is NavState.Guiding)
        assertEquals("Indiranagar", n.recents.value.first().name)
        n.stop()
        n.navigateTo("Indira") { got += it }                                    // three places, none named so: the best match
        assertTrue(n.state.value is NavState.Guiding)
        answer = { url -> if (url.contains("nominatim")) """[{"lat":"12.9","lon":"77.6","name":"Kempegowda International Airport"}]""" else osrm }
        n.stop()
        n.navigateTo("the airport") { got += it }                               // one answer: no doubt
        assertTrue(n.state.value is NavState.Guiding)
        assertEquals(listOf("Indiranagar", "Indiranagar", "Kempegowda International Airport"), got.map { it?.name })
    }

    /** Meg asked from another screen: the map's GPS is not running, so the place is looked up around where the car was last known. */
    @Test fun withNoFixTheSearchIsAroundTheLastKnownPosition() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        val scope = kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d)
        val n = OpenNav(OpenRoute { url -> asked += url; answer(url) }, prefs, fixes, scope, d, { now }, { wall }, lastKnown = { LatLon(12.97, 77.6) })
        n.find("Indiranagar")
        assertTrue(asked.toString(), asked.first { it.contains("nominatim") }.contains("&viewbox="))
    }

    /** Nothing found, or no internet: no drive, and the caller hears null (Meg then hands the trip to Google Maps). */
    @Test fun aSpokenPlaceThatCannotBeFoundSaysSo() = runTest {
        val n = nav()
        fixes.value = start
        val got = mutableListOf<Destination?>()
        answer = { url -> if (url.contains("nominatim")) "[]" else osrm }
        n.navigateTo("zzzz") { got += it }
        answer = { null }
        n.navigateTo("Indiranagar") { got += it }
        assertEquals(listOf<Destination?>(null, null), got)
        assertEquals(NavState.Idle, n.state.value)
    }

    @Test fun nonsenseFixesAndPlacesAreIgnored() = runTest {
        val n = nav()
        fixes.value = GeoFix(Double.NaN, Double.NaN)
        n.go(Destination("Nowhere", "", LatLon(Double.NaN, 1.0)))
        assertEquals(NavState.Idle, n.state.value)
        n.go(to)
        assertEquals(NavState.Planning(to, waitingForGps = true), n.state.value)
    }

    @Test fun aSpokenPlaceWithNoPositionAtAllGoesToGoogleMapsNotAcrossTheWorld() = runTest {
        val n = nav()
        var outcome: Destination? = Destination("unset", "", LatLon(0.0, 0.0))
        n.navigateTo("airport") { outcome = it }
        assertEquals(null, outcome)                         // handed on (Meg's "lost": Google Maps), nothing looked up
        assertEquals(0, asked.size)
        assertEquals(NavState.Idle, n.state.value)
    }

    @Test fun aTripFromAnotherScreenStartsFromTheLastKnownPositionAtOnce() = runTest {
        known = LatLon(12.9756, 77.6066)                    // the GPS rests (the map is not on screen); the phone knows where the car was
        val n = nav()
        var outcome: Destination? = null
        n.navigateTo("Indiranagar") { outcome = it }
        assertEquals("Indiranagar", outcome?.name)
        assertTrue(n.state.value.toString(), n.state.value is NavState.Guiding)      // routed now, not "Waiting for GPS"
        assertTrue(asked.first(), asked.first().contains("viewbox=77.1066"))         // searched around the car
    }

    // ---- honest navigation: the answer is the route's, not the place's ----

    @Test fun routedIsTrueOnlyOnceTheRouteCameBack() = runTest {
        known = LatLon(12.9756, 77.6066)
        val n = nav()
        val routed = mutableListOf<Boolean>()
        n.navigateTo("Indiranagar", routed = { routed += it })
        assertEquals(listOf(true), routed)
        assertTrue(n.state.value is NavState.Guiding)
        // a reroute later on is no second answer
        n.retry()
        assertEquals(listOf(true), routed)
    }

    @Test fun aPlaceFoundButNoRouteIsRoutedFalse() = runTest {
        known = LatLon(12.9756, 77.6066)
        answer = { url -> if (url.contains("nominatim")) places else null }        // the router is down
        val n = nav()
        val routed = mutableListOf<Boolean>()
        var place: Destination? = null
        n.navigateTo("Indiranagar", routed = { routed += it }) { place = it }
        assertEquals("Indiranagar", place?.name)                                    // the place was found...
        assertEquals(listOf(false), routed)                                         // ...but there is no route to drive
        assertTrue(n.state.value is NavState.Failed)
    }

    @Test fun nothingFoundNoPositionAndAnOldFixAreRoutedFalse() = runTest {
        val n = nav()
        val routed = mutableListOf<Boolean>()
        n.navigateTo("airport", routed = { routed += it })                          // no position at all
        assertEquals(listOf(false), routed)
        known = LatLon(12.9756, 77.6066)
        answer = { url -> if (url.contains("nominatim")) "[]" else osrm }
        n.navigateTo("Xyzzy Plaza", routed = { routed += it })
        assertEquals(listOf(false, false), routed)
        // the GPS stopped with the map long ago and the phone remembers nothing newer: no position, nothing searched
        answer = { url -> if (url.contains("nominatim")) places else osrm }
        known = null
        fixes.value = start
        now += 120_000                                                              // that fix is two minutes old: no place to start from
        val late = mutableListOf<Boolean>()
        n.navigateTo("Indiranagar", routed = { late += it })
        assertEquals("a two-minute-old fix is no position to search around", listOf(false), late)
    }

    @Test fun aStaleFixIsNotWhereTheRouteStarts() = runTest {
        val n = nav()
        fixes.value = start
        now += 120_000                                      // the GPS stopped with the map two minutes ago
        known = LatLon(12.9352, 77.6245)                    // the phone's own last known position is newer (Koramangala)
        n.navigateTo("Indiranagar")
        assertTrue(asked.first(), asked.first().contains("viewbox=77.1245"))       // searched around Koramangala, not the old fix
    }

    // ---- item 1: "take me home" really goes home ----

    private val home = Destination("Koramangala 5th Block", "Bengaluru", LatLon(12.9352, 77.6245))

    @Test fun aSavedHomeIsDrivenToWithNoSearch() = runTest {
        known = LatLon(12.9756, 77.6066)
        val n = nav()
        n.save(dev.kuntal.cockpit.data.SavedKind.Home, home)
        val routed = mutableListOf<Boolean>()
        var place: Destination? = null
        n.navigateTo("home", routed = { routed += it }) { place = it }
        assertEquals(home, place)
        assertEquals(listOf(true), routed)
        assertEquals(home, (n.state.value as NavState.Guiding).route.to)
        assertTrue("no place search for the word: $asked", asked.none { it.contains("nominatim") })
        assertTrue("routed to Home's exact position: ${asked.single()}", asked.single().contains("77.624500,12.935200"))
    }

    @Test fun noHomeSavedMeansNoSearchAndNoRoute() = runTest {
        known = LatLon(12.9756, 77.6066)
        val n = nav()
        val routed = mutableListOf<Boolean>()
        n.navigateTo("office", routed = { routed += it })
        assertEquals(listOf(false), routed)
        assertTrue(asked.toString(), asked.isEmpty())
        assertEquals(NavState.Idle, n.state.value)
        // a shop with the word in its name is still looked up as a name
        n.navigateTo("Home Centre")
        assertTrue(asked.toString(), asked.first().contains("nominatim") && asked.first().contains("Home"))
    }

    @Test fun savedPlacesSurviveARestartAndADamagedLineIsDropped() = runTest {
        val n = nav()
        n.save(dev.kuntal.cockpit.data.SavedKind.Home, home)
        n.save(dev.kuntal.cockpit.data.SavedKind.Work, home.copy(name = "Office"))
        assertEquals(home, nav().saved.value.home)                                   // a new navigator over the same storage
        prefs.edit().putString("nav.saved.work", "Office\tno position").commit()
        val after = nav().saved.value
        assertEquals(home, after.home)
        assertEquals("the damaged line reads as not saved", null, after.work)
        n.save(dev.kuntal.cockpit.data.SavedKind.Home, null)                         // removed
        assertEquals(null, nav().saved.value.home)
    }

    // ---- drive findings 4 and 13, guard G-13: the ends nobody taps ----

    private val held = mutableListOf<Boolean>()

    private fun TestScope.navWithGps(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(
            OpenRoute { url -> asked += url; answer(url) }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall }, { held += it },
        ) { known }
    }

    @Test fun aDriveLeftOpenWhenParkedEndsItselfAndTheGpsRests() = runTest {
        val n = navWithGps()
        fixes.value = start
        n.go(to)
        assertTrue(n.state.value is NavState.Guiding)
        fixes.value = start.copy(speedMps = 0f)                                     // parked a street short, End never tapped
        testScheduler.advanceTimeBy(39 * 60_000L)
        assertTrue("not yet: a long jam is still a drive", n.state.value is NavState.Guiding)
        testScheduler.advanceTimeBy(2 * 60_000L)
        assertEquals(NavState.Idle, n.state.value)
        assertEquals(false, held.last())
        assertTrue("forgotten, so a restart does not bring it back", !prefs.contains("nav.to"))
    }

    @Test fun movingKeepsTheDriveOn() = runTest {
        val n = navWithGps()
        fixes.value = start
        n.go(to)
        repeat(6) { i -> testScheduler.advanceTimeBy(20 * 60_000L); fixes.value = start.copy(lat = 12.9756 + i * 1e-5, speedMps = 12f) }
        assertTrue("two hours of driving: ${n.state.value}", n.state.value is NavState.Guiding)
    }

    @Test fun withNoInternetTheRouterIsAskedLessAndLessThenNotAtAll() = runTest {
        answer = { null }
        val n = navWithGps()
        fixes.value = start
        n.go(to)
        // six hours parked with a fix every second minute, no internet: the guard counted 1,029 requests before
        repeat(180) { i -> now += 120_000; testScheduler.advanceTimeBy(120_000); fixes.value = start.copy(lat = 12.9756 + (i % 2) * 1e-6, speedMps = 0f) }
        assertTrue("asked ${asked.size} times", asked.size <= 12)
        assertEquals(NavState.Idle, n.state.value)
        assertEquals(false, held.last())
    }

    @Test fun afterArrivingTheGpsRestsWithNoFurtherFix() = runTest {
        val n = navWithGps()
        fixes.value = start
        n.go(to)
        fixes.value = GeoFix(12.97192, 77.64118)
        assertEquals(NavState.Arrived(to), n.state.value)
        testScheduler.advanceTimeBy(61_000)                                          // underground: no fix comes
        assertEquals(NavState.Idle, n.state.value)
        assertEquals(false, held.last())
    }
}
