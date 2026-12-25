package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** "One good start": the words, their order and the times she keeps quiet (third round). */
class GoodStartTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 5, 0, 0, zone)
    private val free = GoodStart.Moment(enabled = true, firstToday = true, msSinceStart = 10_000, megFree = true, music = false,
        guiding = false, reversing = false)

    @Test fun twelveLinesOrMoreEachLanguage() {
        assertTrue(GoodStart.lines(en = true).toSet().size >= 12)
        assertTrue(GoodStart.lines(en = false).toSet().size >= 12)
    }

    @Test fun theWordsFollowTheTimeOfDay() {
        assertEquals(0, GoodStart.band(7)); assertEquals(1, GoodStart.band(14)); assertEquals(2, GoodStart.band(19)); assertEquals(3, GoodStart.band(23))
        assertEquals(3, GoodStart.band(2))
        // over a week the band's own line comes up, and never the wrong band's
        val mornings = (1..7).map { GoodStart.line(at(it, 8), Lang.En, GoodStart.Facts(), emptySet()).text }
        assertFalse(mornings.any { "evening" in it.lowercase() || "night" in it.lowercase() || "afternoon" in it.lowercase() })
        val evenings = (1..7).map { GoodStart.line(at(it, 19), Lang.En, GoodStart.Facts(), emptySet()).text }
        assertFalse(evenings.any { "morning" in it.lowercase() })
    }

    @Test fun noLineTwiceInAWeek() {
        for (lang in listOf(Lang.En, Lang.Hinglish)) {
            var history = emptyList<String>()
            val said = mutableListOf<String>()
            for (d in 1..7) {
                val day = at(d, if (d % 2 == 0) 8 else 19)
                val today = day.toLocalDate().toEpochDay()
                val s = GoodStart.line(day, lang, GoodStart.Facts(), GoodStart.recent(history, today))
                said += s.text
                history = GoodStart.said(history, s.id, today)
            }
            assertEquals("$lang: $said", 7, said.toSet().size)
        }
    }

    @Test fun aLineComesBackAfterAWeek() {
        val history = listOf("en-any-0@100", "en-any-1@106")
        assertEquals(setOf("en-any-1"), GoodStart.recent(history, 107))
        assertEquals(listOf("en-any-1@106", "en-any-2@107"), GoodStart.said(history, "en-any-2", 107))
    }

    @Test fun hinglishAsTheDriverLastSpoke() {
        val hi = GoodStart.line(at(3, 8), Lang.Hinglish, GoodStart.Facts(fuelLowPct = 9), emptySet()).text
        assertTrue(hi, hi.endsWith("Fuel 9 percent hai, top-up kar lena."))
        assertTrue(GoodStart.lines(en = false).contains(hi.removeSuffix(" Fuel 9 percent hai, top-up kar lena.")))
        val en = GoodStart.line(at(3, 8), Lang.En, GoodStart.Facts(fuelLowPct = 9), emptySet()).text
        assertTrue(en, en.endsWith("Fuel is at 9 percent, so plan a top-up."))
    }

    @Test fun oneFactAtMostInTheGivenOrder() {
        val all = GoodStart.Facts("Insurance", 9, true, GoodStart.Trip(SavedKind.Work, 8 * 60 + 30))
        assertEquals("Insurance is due this week.", GoodStart.fact(all, en = true))
        assertEquals("Fuel is at 9 percent, so plan a top-up.", GoodStart.fact(all.copy(dueThisWeek = null), en = true))
        assertEquals("Rain is likely on your usual route.", GoodStart.fact(all.copy(dueThisWeek = null, fuelLowPct = null), en = true))
        assertEquals("You usually leave for work around 8:30.",
            GoodStart.fact(all.copy(dueThisWeek = null, fuelLowPct = null, rainOnRoute = false), en = true))
        assertNull(GoodStart.fact(GoodStart.Facts(), en = true))
        // one fact: the greeting and one sentence after it
        val s = GoodStart.line(at(4, 8), Lang.En, all, emptySet()).text
        assertFalse(s, "percent" in s || "Rain" in s)
    }

    @Test fun justTheGreetingWhenNothingApplies() {
        val s = GoodStart.line(at(5, 15), Lang.En, GoodStart.Facts(), emptySet()).text
        assertTrue(s, GoodStart.lines(en = true).contains(s))
    }

    @Test fun onlyHomeOrWorkIsNamed() {
        assertEquals(GoodStart.Trip(SavedKind.Home, 1110), StartFacts.trip("ghar", 1110))
        assertEquals(GoodStart.Trip(SavedKind.Work, 510), StartFacts.trip("the office", 510))
        assertNull(StartFacts.trip("Priya's place", 600))
        assertNull(StartFacts.trip("Phoenix Mall", 600))
        assertEquals("Aap aksar 18:30 baje ghar nikalte hain.", GoodStart.fact(GoodStart.Facts(usualTrip = GoodStart.Trip(SavedKind.Home, 1110)), en = false))
    }

    @Test fun dueThisWeekIsByDateOnly() {
        val lines = listOf(
            ServiceLine(ServiceItems.OIL, DueState.Soon, kmLeft = 200),                     // by distance: not "this week"
            ServiceLine(ServiceItems.PUC, DueState.Soon, daysLeft = 5),
            ServiceLine(ServiceItems.INSURANCE, DueState.Soon, daysLeft = 2),
            ServiceLine(ServiceItems.BRAKES, DueState.Due, daysLeft = -3),                  // overdue: the reminder's to say
        )
        assertEquals("Insurance", StartFacts.dueThisWeek(lines))
        assertNull(StartFacts.dueThisWeek(listOf(ServiceLine(ServiceItems.PUC, DueState.Ok, daysLeft = 9))))
        assertNull(StartFacts.dueThisWeek(listOf(ServiceLine(ServiceItems.TIMING_BELT, DueState.Due, daysLeft = 0, byAge = true))))
    }

    @Test fun saidOnAFreeFirstStart() = assertTrue(GoodStart.mayGreet(free))

    @Test fun silentOverMusic() = assertFalse(GoodStart.mayGreet(free.copy(music = true)))
    @Test fun silentInACallOrOverAnAlertOrMeg() = assertFalse(GoodStart.mayGreet(free.copy(megFree = false)))
    @Test fun silentWhileGuiding() = assertFalse(GoodStart.mayGreet(free.copy(guiding = true)))
    @Test fun silentWhileReversing() = assertFalse(GoodStart.mayGreet(free.copy(reversing = true)))
    @Test fun nobodyIsWelcomedBackBeforeTheFirstTrip() {
        for (lang in listOf(Lang.En, Lang.Hinglish)) for (d in 1..28) for (h in listOf(8, 14, 19, 23)) {
            val s = GoodStart.line(at(d, h), lang, GoodStart.Facts(firstEver = true), emptySet()).text
            assertFalse(s, Regex("back|again|phir", RegexOption.IGNORE_CASE).containsMatchIn(s))
        }
    }
    @Test fun silentAtSpeedWhereAWarningMayBeNext() {
        assertFalse(GoodStart.mayGreet(free.copy(kmh = 60.0)))
        assertTrue(GoodStart.mayGreet(free.copy(kmh = 20.0)))
    }
    @Test fun silentWithTheSwitchOff() = assertFalse(GoodStart.mayGreet(free.copy(enabled = false)))
    @Test fun silentOnTheSecondDriveOfTheDay() = assertFalse(GoodStart.mayGreet(free.copy(firstToday = false)))

    @Test fun droppedAfterAMinuteNotQueued() {
        assertTrue(GoodStart.mayGreet(free.copy(msSinceStart = 60_000)))
        assertFalse(GoodStart.mayGreet(free.copy(msSinceStart = 60_001)))
        assertTrue(GoodStart.tooLate(60_001))
        assertFalse(GoodStart.tooLate(59_000))
    }

    @Test fun fuelOnlyWhenReallyLow() {
        assertEquals(9, StartFacts.fuelLow(9.4))
        assertNull(StartFacts.fuelLow(12.0))
        assertNull(StartFacts.fuelLow(null))
        assertNull(StartFacts.fuelLow(Double.NaN))
        assertNull(StartFacts.fuelLow(-1.0))
    }

    @Test fun theDriversLastLanguage() {
        assertEquals(Lang.En, StartFacts.lang(null))
        assertEquals(Lang.En, StartFacts.lang(Lang.En))
        assertEquals(Lang.Hinglish, StartFacts.lang(Lang.Hinglish))
        assertEquals(Lang.Hinglish, StartFacts.lang(Lang.Hi))
        val kept = mutableListOf<Lang>()
        DriverLang.last = null; DriverLang.onHeard = { kept += it }
        DriverLang.heard(Lang.Hinglish); DriverLang.heard(Lang.Hinglish); DriverLang.heard(Lang.En)
        assertEquals(listOf(Lang.Hinglish, Lang.En), kept)
        DriverLang.onHeard = null; DriverLang.last = null
    }
}
