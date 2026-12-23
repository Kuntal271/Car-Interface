package dev.kuntal.cockpit.monkey

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SaveWait
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.random.Random

/** "Set this as home" asked for from two sides (the map's Here button and Meg), cancelled, answered and run out at random. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class HereStormTest {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private var now = 1_000_000L
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private var gpsOn = false                                       // as LocationFeed keeps it: one holder by name, on or off

    private fun TestScope.nav(): OpenNav {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("here-storm", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { null }, prefs, fixes, CoroutineScope(backgroundScope.coroutineContext + Job() + d), d, { now }, { 1_766_480_000_000L },
            hereGps = { gpsOn = it })
    }

    private fun good() = GeoFix(12.9719, 77.6412, speedMps = 0f, atMs = now, accuracyM = 8f)

    /** Here on the map, five seconds later "set this as work" to Meg: when the first has waited its ten, the second still needs the GPS. */
    @Test fun twoWaitsAtOnceTheFirstToEndLeavesTheGpsOnForTheOther() = runTest {
        val n = nav()
        val said = mutableListOf<SaveHere>()
        n.saveHere(SavedKind.Home, replace = true) { }
        testScheduler.advanceTimeBy(5_000); now += 5_000
        n.saveHere(SavedKind.Work, replace = true) { said += it }
        testScheduler.advanceTimeBy(5_001); now += 5_001
        assertTrue("the second still waits: $said", said.isEmpty())
        assertTrue("but its GPS was let go", gpsOn)
    }

    @Test fun oneWaitAtATimeTheGpsIsAlwaysGivenBackAndEachAnswersOnce() = runTest {
        val rnd = Random(seed)
        repeat(ROUNDS) { round ->
            fixes.value = null; gpsOn = false
            val n = nav()
            var wait: SaveWait? = null
            var asked = 0; var answered = 0; var cancelled = 0
            repeat(rnd.nextInt(3, 30)) {
                when (rnd.nextInt(6)) {
                    0, 1 -> {                                         // as the banner: a second tap cancels the first wait, then asks
                        if (wait != null) { wait!!.cancel(); cancelled++; wait = null }
                        asked++
                        val w = n.saveHere(SavedKind.entries.random(rnd), replace = true) { answered++; wait = null }
                        if (w.waiting) wait = w
                    }
                    2 -> wait?.let { it.cancel(); cancelled++; wait = null }
                    3 -> { fixes.value = good().copy(accuracyM = if (rnd.nextBoolean()) 120f else 8f) }
                    4 -> { fixes.value = good().copy(atMs = now - 500_000) }
                    else -> { val ms = rnd.nextLong(1, 7_000); now += ms; testScheduler.advanceTimeBy(ms) }
                }
                testScheduler.runCurrent()
                assertEquals("seed $seed round $round: waiting and the GPS disagree", wait != null, gpsOn)
            }
            now += 10_001; testScheduler.advanceTimeBy(10_001)
            assertEquals("seed $seed round $round: the GPS stays on", false, gpsOn)
            assertEquals("seed $seed round $round: each asked is answered or cancelled, once", asked, answered + cancelled)
        }
    }

    private companion object { const val ROUNDS = 400 }
}
