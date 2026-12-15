package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.ClockReplies
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The owner's bug: "what's the time" and "aaj kya date hai" got "I can only do quick commands". Time and date are answered by the
 * grammar at once; any other "what's the ..." with no note about it goes to the chat (Outcome.Pass), never to a stock line.
 */
class ClockAndPassTest {
    // Monday 14 December 2026, 19:40 in India.
    private val now = 1_797_259_200_000L - 30 * 60 * 1000L
    private fun plan(text: String, memos: List<Memo> = emptyList()): Outcome {
        val p = LocalGrammar.parse(text)!!
        return Planner.plan(p.command, PlanContext(p.lang, memos = { memos }, nowMs = { now }, zone = "Asia/Kolkata"))
    }

    @Test fun timeAndDateAreAnsweredAtOnceAndOffline() {
        listOf("what's the time", "What time is it?", "time kya hua", "kitne baje hain", "कितने बजे हैं").forEach {
            assertEquals(it, MegCommand.Clock(date = false), LocalGrammar.parse(it)?.command)
        }
        listOf("what's the date", "aaj kya date hai", "what day is it today", "aaj kaun sa din hai", "आज क्या तारीख है").forEach {
            assertEquals(it, MegCommand.Clock(date = true), LocalGrammar.parse(it)?.command)
        }
        assertEquals(Outcome.Say("It's 7:40 PM."), plan("what's the time"))
        assertEquals(Outcome.Say("It's Monday, 14 December."), plan("what's the date"))
        assertEquals(Outcome.Say("Aaj Monday, 14 December hai."), plan("aaj kya date hai"))
        assertEquals("It's 2:10 PM.", ClockReplies(Lang.En).say(false, now, "UTC"))
    }

    @Test fun aWhatsTheQuestionWithNoNoteGoesToTheChat() {
        listOf("what's the weather like", "what is the capital of France", "what's the best time to visit Coorg").forEach {
            val o = plan(it)
            assertTrue("$it -> $o", o is Outcome.Pass)
        }
        // With a note about it, it is still her note.
        assertTrue(plan("what's the locker code", listOf(Memo(1, 0, "the locker code is 4417"))) is Outcome.Say)
    }

    @Test fun aBareYesOrHerNameQuestionIsTheChatsToo() {
        assertTrue(plan("what's your name") is Outcome.Pass)
        assertTrue(Planner.plan(MegCommand.Yes, PlanContext(Lang.En)) is Outcome.Pass)
        assertTrue(Planner.plan(MegCommand.Pick(1), PlanContext(Lang.En)) is Outcome.Pass)
    }

    @Test fun sheIsToldTheFullDateAndZone() {
        assertEquals("Monday, 14 December 2026, 7:40 PM (Asia/Kolkata, UTC+05:30)", MegHarness.now(now, "Asia/Kolkata"))
        assertTrue(MegHarness.now(now, "not/a-zone").contains("Asia/Kolkata"))
    }

    @Test fun sheKnowsWhereTheCarIsTheWeatherAndWhatIsPlaying() {
        val w = dev.kuntal.cockpit.voice.core.Weather(61, 24.4, 27.0)
        assertEquals("Light rain, 24°C (feels 27°C)", w.words())
        assertEquals("Clear sky, 30°C", dev.kuntal.cockpit.voice.core.Weather(0, 30.2, 31.0).words())
        assertEquals("Weather code 42, 20°C", dev.kuntal.cockpit.voice.core.Weather(42, 20.0).words())
        val place = dev.kuntal.cockpit.voice.core.WorldFacts.place("Indiranagar", "Bengaluru", "Karnataka")
        assertEquals("Indiranagar, Bengaluru", place)
        assertEquals("Bengaluru", dev.kuntal.cockpit.voice.core.WorldFacts.place(null, "Bengaluru", "Karnataka"))
        assertEquals(null, dev.kuntal.cockpit.voice.core.WorldFacts.place(" ", null, null))
        val world = dev.kuntal.cockpit.voice.core.WorldFacts.sentence(place, w)
        assertEquals("The car is in Indiranagar, Bengaluru. Weather there now: Light rain, 24°C (feels 27°C).", world)
        val f = dev.kuntal.cockpit.voice.core.BrainFacts("Monday", playing = "Tum Hi Ho by Arijit Singh", world = world)
        assertTrue(MegHarness.facts(f).contains("Playing: Tum Hi Ho by Arijit Singh."))
        assertTrue(MegHarness.facts(f).contains("Light rain"))
    }

    @Test fun sheSpeaksTheUnitsTheScreensShow() {
        val c = dev.kuntal.cockpit.voice.core.CarFacts(coolantC = 90.0, running = true, fuelPct = 40.0, rangeKm = 160.0)
        val f = dev.kuntal.cockpit.voice.core.CarReplies(Lang.En, dev.kuntal.cockpit.data.TempUnit.F, dev.kuntal.cockpit.data.SpeedUnit.MPH).health(c)
        assertTrue(f, "194 degrees" in f && "100 miles left" in f)
        val metric = dev.kuntal.cockpit.voice.core.CarReplies(Lang.En).health(c)
        assertTrue(metric, "90 degrees" in metric && "160 km left" in metric)
        val facts = MegHarness.facts(dev.kuntal.cockpit.voice.core.BrainFacts("Monday", car = c,
            temp = dev.kuntal.cockpit.data.TempUnit.F, dist = dev.kuntal.cockpit.data.SpeedUnit.MPH))
        assertTrue(facts, "Coolant 194°F" in facts && "99 miles of range" in facts)
    }

    /** FINDINGS (Platform): a silenced wake mic records exact zeros; two seconds of them is "silenced", any real sound is not. */
    @Test fun aSilencedMicIsNoticed() {
        val m = dev.kuntal.cockpit.voice.core.SilencedMic()
        repeat(19) { assertTrue(!m.silenced(0, 1600)) }
        assertTrue(m.silenced(0, 1600))
        val quiet = dev.kuntal.cockpit.voice.core.SilencedMic()
        repeat(100) { assertTrue(!quiet.silenced(if (it % 10 == 0) 3 else 0, 1600)) }
    }
}
