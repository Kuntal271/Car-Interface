package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.DriveReminders
import dev.kuntal.cockpit.data.DriveTimes
import dev.kuntal.cockpit.data.FakeOfflineDevice
import dev.kuntal.cockpit.data.FakeOfflineStore
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.OfflineArea
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.StopNote
import dev.kuntal.cockpit.data.Voice
import dev.kuntal.cockpit.ui.screens.SplitHost
import dev.kuntal.cockpit.voice.android.MegReminders
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Reminder
import dev.kuntal.cockpit.voice.core.ReminderReplies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.time.Duration

/**
 * The owner's week, round four, the rules under it (docs/teams/findings/drive.md): timed reminders, stops, kept areas and learned
 * arrival times where one day brings them together. The screens are in daily/DriveWeekFourTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class DriveWeekFourRulesTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private var wall = 1_766_400_000_000L
    private val book get() = ReminderBook.get(app)
    private val said = mutableListOf<String>()

    @Before fun setUp() {
        prefs = app.getSharedPreferences("opennav-week4", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        book.remove(book.all().map { it.id })
    }
    @After fun end() { book.remove(book.all().map { it.id }) }

    // ---- timed reminders -----------------------------------------------------------------------------------------------------------

    private fun reminders(free: () -> Boolean = { true }) =
        MegReminders(app, Handler(Looper.getMainLooper()), free, { s, _ -> said += s }, { wall })

    /** Every write is a moment in which the engine can cut the power, and this one is not even needed: nothing in the list changed. */
    @Test fun aReminderForLaterIsNotWrittenAgainEveryFifteenSeconds() {
        book.add(wall + 3_600_000L, "call Rahul", Lang.En)
        val f = File(app.filesDir, "reminders.tsv")
        assertTrue(f.setLastModified(LONG_AGO))
        val r = reminders()
        repeat(4) { r.look(); wall += MegReminders.TICK_MS }
        assertEquals("the file was written although nothing changed", LONG_AGO, f.lastModified())
    }

    /** The unit stood for a day: the reminder was missed and stays in the list, which she then reads out. */
    @Test fun aMissedReminderIsReadOutAsMissed() {
        val rem = Reminder(1, wall - 20 * 3_600_000L, "call Rahul", wall - 21 * 3_600_000L, missed = true)
        val says = ReminderReplies(Lang.En).list(listOf(rem), wall, "Asia/Kolkata")
        assertFalse(says, "-1 days" in says)
        assertTrue(says, "missed" in says.lowercase() || "yesterday" in says.lowercase())
    }

    @Test fun oneDueInACallIsSaidAfterItOnce() {
        book.add(wall - 1_000, "call Rahul", Lang.En)
        var calling = true
        val r = reminders { !calling }
        repeat(8) { r.look(); wall += MegReminders.TICK_MS }
        assertEquals("nothing in the call", emptyList<String>(), said)
        calling = false
        repeat(3) { r.look(); wall += MegReminders.TICK_MS }
        assertEquals(1, said.size)
        assertTrue(said.single(), "call Rahul" in said.single())
    }

    /**
     * A unit with no text-to-speech engine (or one that crashed): the first direction is asked for and cannot be said. Meg has her own
     * voice, and must still be heard: her reminders, her answers, "you're over 100". The music must come back too.
     */
    @Test fun aDirectionThatCannotBeSaidDoesNotSilenceMegAndTheMusic() {
        CockpitAudio.reset()
        val audio = CockpitAudio.of(app)
        TtsNavSpeaker(app).say("In 300 metres, turn left")
        val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        engine.onInitListener.onInit(TextToSpeech.ERROR)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        audio.say(AudioArbiter.Part(Voice.Meg, play = { said += "You asked me to remind you: call Rahul." }))
        assertEquals("30 s later still \"speaking\": ${audio.playing}, music lowered: ${audio.holds}", 1, said.size)
    }

    // ---- the break ------------------------------------------------------------------------------------------------------------------

    /** Said at two hours; ten minutes later a petrol stop with the engine off for three. The next word is due at four hours. */
    @Test fun theBreakSaidBeforeAPetrolStopIsNotSaidAgainAfterIt() {
        val first = DriveReminders()
        val says = (0..(130 * 60)).mapNotNull { first.tick(it * 1_000L, 60.0, 0, 2, false, SpeedUnit.KMH) }
        assertEquals(1, says.size)
        // the restart brings back the drive's time and, from the trip checkpoint, when the break was said in it (finding 44's fix)
        val again = DriveReminders().apply { resume(130 * 60_000L, first.breakSaidAtMs) }
        val after = (0..600).mapNotNull { again.tick(it * 1_000L, 60.0, 0, 2, false, SpeedUnit.KMH) }
        assertEquals("told to rest ten minutes after the last time", emptyList<String>(), after.map { it.says })
    }

    // ---- learned arrival times --------------------------------------------------------------------------------------------------------

    /** 6 pm in Bengaluru: 40 minutes for the router's 20, twelve red lights of a minute each, no stop anywhere. This is what is to be learned. */
    @Test fun aDriveThroughRedLightsIsLearnedFrom() {
        val log = TripLog({ now }, { wall })
        log.routed(route(durationS = 1_200.0), 0.0)
        repeat(12) {
            repeat(140) { now += 1_000; log.fix(GeoFix(12.97, 77.6, speedMps = 6f)) }
            repeat(60) { now += 1_000; log.fix(GeoFix(12.97, 77.6, speedMps = 0f)) }
        }
        val d = requireNotNull(log.arrived())
        assertTrue("a rush-hour drive is thrown away, so only the easy evenings are learned: $d", DriveTimes.counts(d))
    }

    // ---- stops ------------------------------------------------------------------------------------------------------------------------

    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.9828, 77.6186))
    private val pump = Destination("HP Petrol", "MG Road", LatLon(12.9756, 77.6126))
    private val cafe = Destination("Third Wave", "100 Feet Road", LatLon(12.9780, 77.6186))
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private fun route(durationS: Double) = SplitHost.route().let { dev.kuntal.cockpit.data.Route(it.points, it.steps, it.distanceM, durationS, toit) }

    private fun search(name: String) = listOf(pump, cafe).filter { it.name.contains(name, true) }.joinToString(",", "[", "]") {
        """{"lat":"${it.at.lat}","lon":"${it.at.lon}","category":"amenity","type":"fuel","name":"${it.name}","display_name":"${it.name}, Bengaluru"}"""
    }

    /** What the driver does while a route through a stop is on its way. */
    private var onTheWay: () -> Unit = {}

    private fun TestScope.nav(eager: Boolean = true, online: () -> Boolean = { true }): OpenNav {
        val d = if (eager) UnconfinedTestDispatcher(testScheduler) else StandardTestDispatcher(testScheduler)
        val get = { url: String ->
            when {
                !online() -> null
                url.contains("nominatim") -> search(if (url.contains("HP", true)) "HP" else "Third")
                else -> {
                    if (url.substringAfter("/driving/").substringBefore('?').count { it == ';' } > 1) onTheWay().also { onTheWay = {} }
                    requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText()
                }
            }
        }
        return OpenNav(OpenRoute(pause = {}, get = get), prefs, fixes, CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]) + d), d, { now }, { wall })
    }

    private fun TestScope.guiding(eager: Boolean = true): OpenNav {
        val n = nav(eager)
        fixes.value = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
        runCurrent()
        n.go(toit); runCurrent()
        assertTrue("${n.state.value}", n.state.value is NavState.Guiding)
        return n
    }

    @Test fun aStopIsAddedAndKeptOverTheEngineOff() = runTest {
        val n = guiding()
        val notes = mutableListOf<StopNote>()
        n.stops.add("HP Petrol") { notes += it }
        runCurrent()
        assertTrue("$notes", notes.single() is StopNote.Added)
        n.close()
        assertEquals(listOf("HP Petrol"), nav().stops.list.value.map { it.name })
    }

    /** NavStore keeps the destination on purpose when the unit wakes with its clock not set; the stops of the same drive must stay with it. */
    @Test fun aStartWithTheClockNotSetKeepsTheStopsWithTheDestination() = runTest {
        val n = guiding()
        n.stops.add("HP Petrol") { }
        runCurrent()
        n.close()
        fixes.value = null                                         // the GPS has no fix yet either
        val right = wall
        wall = 0L                                                  // 1970, until the network or the GPS tells the time
        nav().also { runCurrent() }.close()
        wall = right + 60_000
        val again = nav()
        runCurrent()
        assertEquals("the drive is still there", toit.name, (again.state.value as? NavState.Planning)?.to?.name)
        assertEquals("and its petrol stop", listOf("HP Petrol"), again.stops.list.value.map { it.name })
    }

    /** "Add HP Petrol", and "no, remove it" while the route is still on its way. */
    @Test fun aStopTakenOffBeforeItsRouteCameIsNotSaidToBeAdded() = runTest {
        val n = guiding(eager = false)
        val notes = mutableListOf<StopNote>()
        var taken = 0
        onTheWay = { taken = n.stops.list.value.size; n.stops.remove(0) }
        n.stops.add("HP Petrol") { notes += it }
        runCurrent()
        assertEquals("it was in the list when taken off", 1, taken)
        assertEquals(emptyList<Destination>(), n.stops.list.value)
        assertFalse("told of a stop that is not on the route: $notes", notes.any { it is StopNote.Added })
    }

    /** Petrol, then coffee, said one after the other: each question gets its answer. */
    @Test fun twoStopsAskedForQuicklyAreBothAnswered() = runTest {
        val n = guiding(eager = false)
        val first = mutableListOf<StopNote>()
        val second = mutableListOf<StopNote>()
        n.stops.add("HP Petrol") { first += it }
        n.stops.add("Third Wave") { second += it }
        runCurrent()
        assertEquals(2, n.stops.list.value.size)
        assertEquals("coffee is answered", 1, second.size)
        assertEquals("petrol is answered", 1, first.size)
    }

    // ---- kept areas --------------------------------------------------------------------------------------------------------------------

    /** Paused "waiting for Wi-Fi", on the phone's hotspot. Resume may ask or refuse, but not spend the driver's data unasked. */
    @Test fun resumeOnMobileDataAsksFirst() {
        val a = OfflineArea(1, "Area of 23 Dec, 14:05", 1, 5L shl 20, 20, 100, AreaState.Paused, mobileOk = false)
        val store = FakeOfflineStore(listOf(a))
        val k = OfflineKeeper(store, FakeOfflineDevice(metered = true)) { wall }
        k.start()
        assertFalse(store.did.any { it.startsWith("resume") })
        k.resume(1)
        assertEquals("downloads on mobile data nobody allowed", emptyList<String>(), store.did.filter { it.startsWith("resume") })
    }

    @Test fun anAreaPausedForWiFiGoesOnByItselfThere() {
        val store = FakeOfflineStore(listOf(OfflineArea(1, "A", 1, 5L shl 20, 20, 100, AreaState.Paused, mobileOk = false)))
        val device = FakeOfflineDevice(metered = true)
        val k = OfflineKeeper(store, device) { wall }
        k.start()
        device.metered = false
        k.connectionChanged()
        assertEquals(listOf("resume 1"), store.did)
        assertNull(k.areas.value.singleOrNull { it.state == AreaState.Paused })
    }

    private companion object { const val LONG_AGO = 1_600_000_000_000L }
}
