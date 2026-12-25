package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "2000 ka petrol": rupees are rupees, litres are litres, and a wish is neither. */
class FuelPaidTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun ctx(price: Double?, demo: Boolean = false) = PlanContext(Lang.En, fuel = { FuelFacts(1, demo = demo, perLitre = price) })

    @Test fun rupeesAlone() {
        mapOf("2000 ka petrol" to 2000, "do hazaar ka petrol dalwaya" to 2000, "dhai hazaar ka petrol bharwaya" to 2500, "paanch sau ka petrol dalwaya" to 500,
            "tank full karwaya, 1800 lage" to 1800, "filled petrol for 2,000" to 2000, "I put 500 rupees of petrol" to 500, "log 2000 rupees of petrol" to 2000,
            "maine 1500 ka diesel dalwaya" to 1500).forEach { (s, r) -> assertEquals(s, FuelPaid(r), cmd(s)) }
        assertEquals(FuelPaid(2000, 48_500), cmd("2000 ka petrol dalwaya at 48500 km"))
    }

    @Test fun withLitresItIsTheOldFill() {
        assertEquals(MegCommand.LogFuel(20.0), cmd("bees litre petrol dalwaya"))
        assertEquals(MegCommand.LogFuel(19.0, 2000), cmd("19 litre petrol dalwaya 2000 ka"))
    }

    @Test fun notAFillUp() {
        listOf("2000 ka petrol daal do", "2000 ka petrol dalwana hai", "petrol 105 rupees a litre", "how much petrol for 2000 rupees", "find petrol",
            "is mahine 6000 ka petrol dalwaya", "Rahul ne 2000 ka petrol dalwaya", "20 ka petrol", "petrol for 200 km", "2000 ka gift liya",
            "navigate to the petrol pump", "petrol kitna hai").forEach { assertFalse("$it -> ${cmd(it)}", cmd(it) is FuelPaid || cmd(it) is MegCommand.LogFuel) }
    }

    @Test fun theLitresComeFromTheDriversOwnLastPrice() {
        val done = Planner.plan(FuelPaid(2000), ctx(105.0)) as Outcome.Done
        assertEquals(listOf(Effect.LogFuel(19.0, 2000, null)), done.effects)
        assertEquals("Logged 2,000 rupees, about 19 litres at 105 a litre. If that's wrong, say undo.", done.says)
        assertTrue("no price yet", Planner.plan(FuelPaid(2000), ctx(null)) is Outcome.Ask)
        assertTrue("the demo's price is invented", Planner.plan(FuelPaid(2000), ctx(105.0, demo = true)) is Outcome.Ask)
        assertTrue("more than a tank", Planner.plan(FuelPaid(20_000), ctx(105.0)) is Outcome.Ask)
    }

    @Test fun aPriceIsNotTakenForLitres() {
        val q = Question.FuelLitres(FuelPaid(2000))
        listOf("19 litres", "19", "unnis litre").forEach { s ->
            assertEquals(s, listOf(Effect.LogFuel(19.0, 2000, null)), (Planner.answer(q, s, ctx(null)) as Outcome.Done).effects)
        }
        listOf("105", "2000", "pata nahi yaar").forEach { assertEquals(it, q, (Planner.answer(q, it, ctx(null)) as Outcome.Ask).question) }
    }

    @Test fun undoIsOnlyTheWholePhrase() {
        listOf("undo that", "nahi, galat", "Undo", "that's wrong").forEach { assertTrue(it, UndoPhrases.said(it)) }
        listOf("nahi", "play galat baat hai", "undo my seatbelt").forEach { assertFalse(it, UndoPhrases.said(it)) }
    }
}
