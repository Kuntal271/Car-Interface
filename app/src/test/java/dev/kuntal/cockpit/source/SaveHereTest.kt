package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SavedKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Set this as home": where the car stands is saved as Home or Work only from a fresh, close enough fix. A resting GPS is woken and
 * given up to 10 s; a wait can be cancelled; the GPS rests again however it ends. Nothing is asked of any server: the place is named
 * after a recent destination within 50 m, else "Saved here, 23 Dec". A saved one is not replaced unasked; it survives a restart, and
 * "take me home" goes there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class SaveHereTest {
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private val wall = 1_766_480_000_000L                                    // 23 Dec 2025, in any zone from UTC-9 to UTC+14
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private val asked = mutableListOf<String>()
    private val held = mutableListOf<Boolean>()
    private val drive = requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText()
    private val here = GeoFix(12.9719, 77.6412, speedMps = 0f, atMs = now - 2_000, accuracyM = 8f)
    private val answers = mutableListOf<SaveHere>()

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-here", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private var precise = true

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { url -> asked += url; drive }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + kotlinx.coroutines.Job() + d), d, { now }, { wall },
            hereGps = { held += it }, precise = { precise })
    }

    private val day = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(wall))

    @Test fun aFreshFixIsSavedAtOnceWithNoRequestKeptOverARestartAndDrivenTo() = runTest {
        val n = nav()
        fixes.value = here
        val w = n.saveHere(SavedKind.Home) { answers += it }
        assertFalse("answered at once", w.waiting)
        assertEquals("Saved here, $day", (answers.single() as SaveHere.Saved).place.name)
        assertTrue("nothing left the unit: $asked", asked.isEmpty())
        assertTrue("the GPS was not woken", held.isEmpty())
        val home = n.saved.value.home!!
        assertEquals(LatLon(12.9719, 77.6412), home.at)
        val again = nav()
        assertEquals(home, again.saved.value.home)
        fixes.value = here.copy(lat = 12.9756, lon = 77.6066, atMs = now)
        again.navigateTo("home")                                                  // "take me home", as Meg passes it
        assertEquals(home, (again.state.value as NavState.Guiding).route.to)
    }

    @Test fun aRecentDestinationWithin50MetresLendsItsName() = runTest {
        val n = nav()
        fixes.value = GeoFix(12.9756, 77.6066, atMs = now)
        n.go(Destination("Toit Brewpub", "100 Feet Road, Indiranagar", LatLon(12.97205, 77.64120)))       // ~17 m from here
        n.stop()
        asked.clear()
        fixes.value = here
        n.saveHere(SavedKind.Work) { answers += it }
        assertEquals("Toit Brewpub", n.saved.value.work!!.name)
        assertEquals(LatLon(12.9719, 77.6412), n.saved.value.work!!.at)
        assertTrue(asked.isEmpty())
    }

    @Test fun aRestingGpsIsWokenAndTheFirstFreshFixIsSavedThenItRests() = runTest {
        val n = nav()
        val w = n.saveHere(SavedKind.Home) { answers += it }
        assertTrue(w.waiting)
        assertEquals(listOf(true), held)
        assertTrue(answers.isEmpty())
        testScheduler.advanceTimeBy(3_000)
        fixes.value = here.copy(accuracyM = 90f)                                   // a first rough fix: not yet
        assertTrue(answers.isEmpty())
        fixes.value = here
        assertTrue(answers.single() is SaveHere.Saved)
        assertEquals(listOf(true, false), held)
        assertTrue(asked.isEmpty())
    }

    @Test fun tenSecondsWithNoFixOrOnlyARoughOneSaysSoSavesNothingAndTheGpsRests() = runTest {
        val n = nav()
        n.saveHere(SavedKind.Home) { answers += it }
        testScheduler.advanceTimeBy(10_001)
        assertEquals(listOf<SaveHere>(SaveHere.NoFix), answers)
        n.saveHere(SavedKind.Home) { answers += it }
        fixes.value = here.copy(accuracyM = 120f)
        testScheduler.advanceTimeBy(10_001)
        assertEquals(SaveHere.Rough(120f), answers.last())
        assertNull(n.saved.value.home)
        assertEquals(listOf(true, false, true, false), held)
    }

    @Test fun aCancelledWaitSavesNothingAnswersNothingAndTheGpsRests() = runTest {
        val n = nav()
        val w = n.saveHere(SavedKind.Home) { answers += it }
        w.cancel()
        assertEquals(listOf(true, false), held)
        fixes.value = here
        testScheduler.advanceTimeBy(10_001)
        assertTrue(answers.isEmpty())
        assertNull(n.saved.value.home)
    }

    @Test fun closingTheMapWhileItWaitsLetsTheGpsRest() = runTest {
        val n = nav()
        n.saveHere(SavedKind.Home) { answers += it }
        n.close()
        assertEquals(false, held.last())
        assertTrue(answers.isEmpty())
    }

    @Test fun aSavedPlaceIsReplacedOnlyWhenAskedToAndAskingWakesNothing() = runTest {
        val n = nav()
        val old = Destination("Mum's", "Jayanagar", LatLon(12.93, 77.58))
        n.save(SavedKind.Home, old)
        n.saveHere(SavedKind.Home) { answers += it }
        assertEquals(listOf<SaveHere>(SaveHere.Taken(old)), answers)
        assertTrue(held.isEmpty())
        fixes.value = here
        n.saveHere(SavedKind.Home, replace = true) { answers += it }
        assertTrue(answers.last() is SaveHere.Saved)
        assertEquals(LatLon(12.9719, 77.6412), n.saved.value.home!!.at)
    }

    /** Drive finding 61: with only "approximate" location allowed no fix is ever close enough; it says so at once, no waiting. */
    @Test fun withOnlyApproximateLocationItSaysSoAtOnce() = runTest {
        precise = false
        val n = nav()
        val w = n.saveHere(SavedKind.Home) { answers += it }
        assertFalse(w.waiting)
        assertEquals(listOf<SaveHere>(SaveHere.Imprecise), answers)
        assertTrue("the GPS was not woken", held.isEmpty())
        assertTrue(dev.kuntal.cockpit.ui.screens.hereWhy(SaveHere.Imprecise).contains("precise"))
    }

    /** Home and Work are places to park: a moving car saves nothing, whether it was moving already or the fix waited for says so. */
    @Test fun whileDrivingNothingIsSaved() = runTest {
        val n = nav()
        fixes.value = here.copy(speedMps = 11f)                                     // 40 km/h
        n.saveHere(SavedKind.Home) { answers += it }
        assertEquals(listOf<SaveHere>(SaveHere.Moving), answers)
        assertTrue(held.isEmpty())
        fixes.value = null
        n.saveHere(SavedKind.Work) { answers += it }
        fixes.value = here.copy(speedMps = 8f)
        assertEquals(SaveHere.Moving, answers.last())
        assertEquals(listOf(true, false), held)
        fixes.value = here.copy(speedMps = 1.5f)                                    // creeping into the parking space: that is parked
        n.saveHere(SavedKind.Home) { answers += it }
        assertTrue(answers.last() is SaveHere.Saved)
        assertNull(n.saved.value.work)
    }

    @Test fun theBannerSaysWhyInWords() {
        assertEquals("No position yet: is location on?", dev.kuntal.cockpit.ui.screens.hereWhy(SaveHere.NoFix))
        assertEquals("Only within 120 m: wait a moment", dev.kuntal.cockpit.ui.screens.hereWhy(SaveHere.Rough(120f)))
    }
}
