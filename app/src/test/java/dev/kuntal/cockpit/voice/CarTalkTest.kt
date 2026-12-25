package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.CarReplies
import dev.kuntal.cockpit.voice.core.CarTopic
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Filled 30 litres for 3,200", "what's my mileage", "how's the car". */
class CarTalkTest {
    private fun cmd(text: String) = LocalGrammar.parse(text)?.command

    @Test fun fillUpsAsPeopleSayThem() {
        assertEquals(MegCommand.LogFuel(30.0, 3_200), cmd("Filled 30 litres for ₹3,200"))
        assertEquals(MegCommand.LogFuel(30.0, 3_200), cmd("hey meg filled 30 litres for rs. 3200"))
        assertEquals(MegCommand.LogFuel(32.5, 3_450), cmd("filled 32.5 litres 3450 rupees"))
        assertEquals(MegCommand.LogFuel(30.0, 3_200), cmd("30 litre petrol dalwaya 3200 ka"))
        assertEquals(MegCommand.LogFuel(25.0, 2_650, 45_210), cmd("filled 25 litres for 2,650 at 45,210 km"))
        assertEquals(MegCommand.LogFuel(20.0), cmd("filled twenty litres"))
        assertEquals(MegCommand.LogFuel(30.0, 3_200), cmd("petrol 30l 3200"))
        assertEquals(MegCommand.LogFuel(40.0, 4_100), cmd("I filled 40 liters of petrol and paid 4100"))
    }

    /** The letters "range" are in orange, strange and arrange; and a song, a person or a place may hold any of the words. */
    @Test fun aNameWithTheWordInItIsNoReading() {
        for (s in listOf("play strange fruit", "play channel orange", "orange bajao", "play stranger things on youtube", "call orange",
            "take me to orange county resort", "take me to range hills", "range hills chalo", "range hills", "i have to arrange a meeting tomorrow",
            "i feel strange", "play check engine", "play engine hot")) assertTrue("$s: ${cmd(s)}", cmd(s) !is MegCommand.CarQuery)
        for (s in listOf("range", "what's my range", "how much range is left", "show me the range", "tell me the range", "range check karo",
            "gaadi kitna chalegi", "how many km left")) assertEquals(s, MegCommand.CarQuery(CarTopic.Range), cmd(s))
        assertEquals(MegCommand.CarQuery(CarTopic.Faults), cmd("check engine light"))
        assertEquals(MegCommand.CarQuery(CarTopic.Faults), cmd("any fault codes"))
        assertEquals(MegCommand.CarQuery(CarTopic.Engine), cmd("engine kitna garam hai"))
    }

    @Test fun petrolWithoutLitresIsNotAFillUp() {
        assertTrue(cmd("find a petrol pump") !is MegCommand.LogFuel)
        assertTrue(cmd("navigate to the petrol pump") !is MegCommand.LogFuel)
        assertNull(CarPhrasesProbe.fill("filled up the tank"))
    }

    @Test fun carAndMileageQuestions() {
        assertEquals(MegCommand.CarHealth, cmd("How's the car?"))
        assertEquals(MegCommand.CarHealth, cmd("gaadi kaisi hai"))
        assertEquals(MegCommand.FuelReport, cmd("What's my mileage?"))
        assertEquals(MegCommand.FuelReport, cmd("mileage kitna hai"))
        assertEquals(MegCommand.OpenScreen("car"), cmd("open car status"))             // unchanged: the Car screen
    }

    @Test fun plannerLogsAndAnswers() {
        val done = Planner.plan(MegCommand.LogFuel(30.0, 3_200), PlanContext(Lang.En)) as Outcome.Done
        assertEquals(listOf(Effect.LogFuel(30.0, 3_200, null)), done.effects)
        assertEquals("Logged 30 litres for 3,200 rupees, 106.7 a litre.", done.says)
        val ctx = PlanContext(Lang.En, fuel = { FuelFacts(3, 14.2, 7.4, 4_675, 44.0) })
        assertEquals("You're getting 14.2 km a litre, 7.4 rupees a kilometre. This month: 4,675 rupees for 44 litres.",
            (Planner.plan(MegCommand.FuelReport, ctx) as Outcome.Say).says)
    }

    @Test fun healthPutsProblemsFirst() {
        val r = CarReplies(Lang.En)
        assertEquals("All good. Engine 90 degrees, battery charging at 14.2 volts, fuel 62 percent, about 410 km left, and no fault codes.",
            r.health(CarFacts(90.0, 14.2, running = true, fuelPct = 62.0, rangeKm = 411.0, faults = emptyList())))
        assertEquals("Heads up: the battery isn't charging, 12.1 volts, there's a fault code, P0420, and engine 91 degrees.",
            r.health(CarFacts(91.0, 12.1, running = true, faults = listOf("P0420"))))
        assertTrue(r.health(null).contains("isn't connected"))
    }

    @Test fun faultCodesAreSpelledOnlyForTheVoice() {
        assertEquals("a fault code, P 0 4 2 0, and U 0 1 0 0.", dev.kuntal.cockpit.voice.core.SpokenForm.of("a fault code, P0420, and U0100."))
        assertEquals("Volume 2040.", dev.kuntal.cockpit.voice.core.SpokenForm.of("Volume 2040."))
    }

    @Test fun mileageNeedsTwoFills() {
        val r = CarReplies(Lang.En)
        assertTrue(r.fuelReport(FuelFacts(0)).startsWith("You haven't logged"))
        assertEquals("I need one more fill-up to work out your mileage. This month: 3,200 rupees for 30 litres.",
            r.fuelReport(FuelFacts(1, monthRupees = 3_200, monthLitres = 30.0)))
    }
}

private val CarPhrasesProbe = dev.kuntal.cockpit.voice.core.CarPhrases
