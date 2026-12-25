package dev.kuntal.cockpit

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.GoodStart
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Routine
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/** "One good start" on the unit: once on the day's first drive, as a caption through Meg, or not at all (third round). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GoodStartWatchTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences(GoodStartWatch.PREFS, Context.MODE_PRIVATE).apply { edit().clear().commit() }
    private val zone = ZoneId.of("Asia/Kolkata")
    private var up = 0L                 // ms since the app started
    private var wall = ZonedDateTime.of(2026, 12, 21, 8, 10, 0, 0, zone).toInstant().toEpochMilli()
    private var engine = false
    private var fuel = 60.0
    private val said = mutableListOf<Pair<String, Lang>>()

    private val feed = object : GoodStartWatch.Feed {
        override val state get() = VehicleUiState(VehicleSample(tsMs = 1, rpm = if (engine) 900.0 else 0.0, fuelPct = fuel), Link.Simulated)
        override var settings = Settings()
        override var service = emptyList<ServiceLine>()
        override var music = false
        override var guiding = false
        override var reversing = false
        override var routine: Routine? = null
        override var megFree = true
        override fun say(text: String, lang: Lang) { said += text to lang }
    }

    private fun watch() = GoodStartWatch(prefs, feed, { up }, { wall }, { zone })
    private fun run(w: GoodStartWatch, ms: Long) { val end = up + ms; while (up < end) { w.tick(); up += 1_000 } }

    @org.junit.Before fun untouched() { GoodStartWatch.touchedAt = Long.MIN_VALUE }
    @After fun end() { DriverLang.onHeard = null; DriverLang.last = null; GoodStartWatch.touchedAt = Long.MIN_VALUE }

    @Test fun notForADriverAlreadyBusyWithTheScreen() {
        val w = watch(); engine = true
        run(w, 3_000); GoodStartWatch.touchedAt = up
        run(w, 60_000)
        assertTrue(said.toString(), said.isEmpty())
    }

    @Test fun saidOnceOnTheDaysFirstDriveAsTheDemoDrives() {
        val w = watch(); engine = true
        run(w, 30_000)
        assertEquals(1, said.size)
        assertTrue(said[0].first, GoodStart.lines(en = true).any { said[0].first.startsWith(it) })
        assertEquals(Lang.En, said[0].second)
        engine = false; run(w, 5_000); engine = true; run(w, 30_000)          // the second drive of the day
        assertEquals(1, said.size)
    }

    @Test fun notBeforeTheStartUpAlertsHadTheirTurn() {
        val w = watch(); engine = true
        run(w, GoodStartWatch.AFTER_ALERTS_MS - 1_000)
        assertTrue(said.isEmpty())
        run(w, 2_000)
        assertEquals(1, said.size)
    }

    @Test fun silentOverMusicThenSaidWhenItStopsWithinTheMinute() {
        val w = watch(); engine = true; feed.music = true
        run(w, 40_000); assertTrue(said.isEmpty())
        feed.music = false; run(w, 5_000); assertEquals(1, said.size)
    }

    @Test fun droppedNotQueuedAfterAMinute() {
        val w = watch(); engine = true; feed.megFree = false         // a call, an alert or Meg talking the whole minute
        run(w, 61_000)
        feed.megFree = true; run(w, 60_000)
        assertTrue(said.isEmpty())
        engine = false; run(w, 2_000); engine = true; run(w, 30_000)     // and not on the next drive that day either
        assertTrue(said.isEmpty())
    }

    @Test fun silentWhileGuidingOrReversingOrSwitchedOff() {
        for (set in listOf<() -> Unit>({ feed.guiding = true }, { feed.reversing = true }, { feed.settings = Settings(goodStart = false) })) {
            prefs.edit().clear().commit(); said.clear()
            feed.guiding = false; feed.reversing = false; feed.settings = Settings()
            set(); engine = false
            val w = watch(); run(w, 1_000); engine = true; run(w, 70_000)
            assertTrue(said.toString(), said.isEmpty())
        }
    }

    @Test fun neverRepeatsTheStartUpServiceReminder() {
        feed.service = listOf(ServiceLine(ServiceItems.INSURANCE, DueState.Soon, daysLeft = 3))
        feed.settings = Settings(spokenAlerts = true)                    // the reminder says it: she does not
        engine = true; run(watch(), 20_000)
        assertFalse(said.single().first, "Insurance" in said.single().first)
        prefs.edit().clear().commit(); said.clear(); up = 0
        feed.settings = Settings(spokenAlerts = false)                   // no reminder: she does
        run(watch(), 20_000)
        assertTrue(said.single().first, said.single().first.endsWith("Insurance is due this week."))
    }

    @Test fun lowFuelAndTheUsualTripButNoOtherPlaceName() {
        // with "Car alerts" and "Usual trips" on, those say it themselves (EverydayWeekTest): here both are off
        feed.settings = Settings(spokenAlerts = false, megRoutines = false)
        fuel = 8.0; engine = true; run(watch(), 20_000)
        assertTrue(said.single().first.endsWith("Fuel is at 8 percent, so plan a top-up."))
        fuel = 60.0; said.clear(); prefs.edit().clear().commit(); up = 0
        feed.settings = feed.settings.copy(megRoutines = false)         // the offer itself is off: the hello may say it
        feed.routine = Routine("Priya's place", "Priya's place", 8 * 60 + 20, 4)
        run(watch(), 20_000)
        assertTrue(said.single().first, GoodStart.lines(en = true).contains(said.single().first))
        said.clear(); prefs.edit().clear().commit(); up = 0
        feed.routine = Routine("office", "Office", 8 * 60 + 20, 4)
        run(watch(), 20_000)
        assertTrue(said.single().first.endsWith("You usually leave for work around 8:20."))
        // "Usual trips" on: its own offer says it seconds later and asks, so the hello leaves it out
        said.clear(); prefs.edit().clear().commit(); up = 0; feed.settings = feed.settings.copy(megRoutines = true)
        run(watch(), 20_000)
        assertTrue(said.single().first, GoodStart.lines(en = true).contains(said.single().first))
    }

    @Test fun inTheLanguageTheDriverLastSpokeEvenAfterARestart() {
        watch(); DriverLang.heard(Lang.Hinglish)
        DriverLang.last = null; DriverLang.onHeard = null              // the app restarts overnight
        engine = true; run(watch(), 20_000)
        assertEquals(Lang.Hinglish, said.single().second)
        assertTrue(said.single().first, GoodStart.lines(en = false).any { said.single().first.startsWith(it) })
    }

    @Test fun anotherLineEachDayOfTheWeek() {
        val day = 24 * 3_600_000L
        repeat(7) {
            val w = watch(); engine = true; run(w, 20_000); engine = false; run(w, 1_000)
            wall += day; up += 3_600_000
        }
        assertEquals(said.toString(), 7, said.map { it.first }.toSet().size)
    }

    // ---- a unit that starts without the time (1970 until the GPS or the network tells it) ------------------------------------------

    private fun startsAtDawnOfTime(setAfterMs: Long): Long {
        val real = wall + 11 * 3_600_000L                                // 19:10 on the same day
        wall = 0L; engine = true
        val w = watch(); run(w, setAfterMs)
        assertTrue("no time of day, no hello: $said", said.isEmpty())
        wall = real; run(w, 90_000)
        return real
    }

    @Test fun withoutTheTimeSheWaitsForItThenSaysOneHello() {
        startsAtDawnOfTime(setAfterMs = 20_000)
        assertEquals(said.toString(), 1, said.size)
        assertFalse("it is evening", "morning" in said[0].first.lowercase())
        val history = prefs.getString("said", null)
        engine = false; up += 3_600_000                                   // the next start that evening, at 1970 again
        startsAtDawnOfTimeAgain()
        assertEquals("once a day", 1, said.size)
        assertEquals("the week's lines are kept", history, prefs.getString("said", null))
    }

    private fun startsAtDawnOfTimeAgain() {
        val real = wall
        wall = 0L; engine = true
        val w = watch(); run(w, 20_000)
        wall = real; run(w, 90_000)
    }

    @Test fun aClockSetAfterAMinuteIsTooLateForTheHello() {
        startsAtDawnOfTime(setAfterMs = 65_000)
        assertTrue(said.toString(), said.isEmpty())
    }

    /** Some units start at their firmware's date instead: older than this very build, so it is not the time either. */
    @Test fun aClockOlderThanTheAppIsNotSet() {
        val built = wall
        assertEquals(1_767_000_000_000L, dev.kuntal.cockpit.data.BuildStamp.madeMs("29450000 f6803b7"))
        assertEquals(null, dev.kuntal.cockpit.data.BuildStamp.madeMs(""))
        wall = ZonedDateTime.of(2025, 3, 1, 5, 30, 0, 0, zone).toInstant().toEpochMilli(); engine = true
        val w = GoodStartWatch(prefs, feed, { up }, { wall }, { zone }, earliest = built)
        run(w, 20_000); assertTrue(said.toString(), said.isEmpty())
        wall = built + 60_000; run(w, 5_000); assertEquals(1, said.size)
    }

    @Test fun theSwitchIsKeptAndOnByDefault() {
        assertTrue(Settings().goodStart)
        assertFalse(Settings.fromMap(Settings(goodStart = false).toMap()).goodStart)
        assertTrue(Settings.fromMap(emptyMap()).goodStart)
    }
}
