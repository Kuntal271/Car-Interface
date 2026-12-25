package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Directions in the driver's language: every manoeuvre in English (unchanged) and in Hinglish, road names never translated, numbers,
 * units and roundabout exits right, and no Hinglish line more than two words longer than its English one.
 */
class NavHinglishTest {
    private val to = Destination("Toit", "Indiranagar", LatLon(0.0, 0.1))

    private fun step(turn: Turn, instruction: String, road: String = "Hosur Road", exit: Int? = null) = Step(50, turn, instruction, exit, road)

    /** Each manoeuvre: its English line as the router words it, and what the Hinglish line must say. */
    private val table = listOf(
        step(Turn.Left, "Turn left onto Hosur Road") to "Left lo, Hosur Road par",
        step(Turn.Right, "Turn right onto Hosur Road") to "Right lo, Hosur Road par",
        step(Turn.SlightLeft, "Turn slightly left onto Hosur Road") to "Thoda left, Hosur Road par",
        step(Turn.SlightRight, "Keep right at the fork onto Hosur Road") to "Thoda right, Hosur Road par",
        step(Turn.SharpLeft, "Turn sharp left onto Hosur Road") to "Tez left, Hosur Road par",
        step(Turn.SharpRight, "Turn sharp right onto Hosur Road") to "Tez right, Hosur Road par",
        step(Turn.UTurn, "Make a U-turn onto Hosur Road") to "U-turn lo, Hosur Road par",
        step(Turn.Straight, "Continue straight onto Hosur Road") to "Seedha chalo, Hosur Road par",
        step(Turn.Roundabout, "At the roundabout, take the 2nd exit onto Hosur Road", exit = 2) to "Gol chakkar se doosra exit, Hosur Road par",
        step(Turn.Roundabout, "Enter the roundabout onto Hosur Road") to "Gol chakkar mein jaao, Hosur Road par",
        step(Turn.Depart, "Head along Hosur Road") to "Hosur Road par chalo",
        step(Turn.Left, "Turn left", road = "") to "Left lo",
        step(Turn.Arrive, "Your destination is ahead", road = "") to "Aapki manzil aage hai",
    )

    @Test fun everyManoeuvreInHinglishNamesTheRoadAsItIs() = table.forEach { (s, hinglish) ->
        assertEquals(hinglish, NavHinglish.say(s, null))
    }

    @Test fun distancesUnitsAndThenInHinglish() {
        assertEquals("300 metre baad left lo, Hosur Road par", NavHinglish.inDistance("300 metre", "Left lo, Hosur Road par"))
        assertEquals("300 metre", NavHinglish.distance(300.0))
        assertEquals("1.2 kilometre", NavHinglish.distance(1_200.0))
        assertEquals("aadha mile", NavHinglish.distance(804.7, miles = true))
        assertEquals("1 ghanta 5 minute", NavHinglish.duration(3_900.0))
        assertEquals("23 minute", NavHinglish.duration(23 * 60.0))
        assertEquals("HP Petrol aage hai", NavHinglish.say(step(Turn.Arrive, "Your destination is ahead", road = ""), "HP Petrol"))
    }

    @Test fun noHinglishLineIsMoreThanTwoWordsLongerThanItsEnglishOne() {
        fun words(s: String) = s.split(' ', ',').count { it.isNotBlank() }
        table.forEach { (s, h) -> assertTrue("$h vs ${s.instruction}", words(h) <= words(s.instruction) + 2) }
        listOf(
            NavPrompts.ARRIVED to NavHinglish.ARRIVED, NavPrompts.NEW_ROUTE to NavHinglish.NEW_ROUTE, NavPrompts.NEEDS_SIGNAL to NavHinglish.NEEDS_SIGNAL,
        ).forEach { (en, hi) -> assertTrue("$hi vs $en", words(hi) <= words(en) + 2) }
    }

    /** A drive, as the voice hears it: the same states, one prompts in English (unchanged), one in Hinglish. */
    @Test fun aPlayedDriveInBothLanguages() {
        val r = Route(
            List(400) { LatLon(0.0, it * 0.00009) },
            listOf(Step(0, Turn.Depart, "Head along MG Road", road = "MG Road"), Step(200, Turn.Left, "Turn left onto Hosur Road", road = "Hosur Road"),
                Step(399, Turn.Arrive, "Your destination is ahead")),
            4_000.0, 23 * 60.0, to,
        )
        fun play(hinglish: Boolean): List<String> {
            val p = NavPrompts().also { it.hinglish = { hinglish } }
            val out = mutableListOf<String?>()
            for (i in listOf(0, 120, 160, 196)) out += p.on(NavState.Guiding(r, RouteProgress.of(r, r.points[i])), 12.0)
            out += p.on(NavState.Arrived(to), null)
            return out.filterNotNull()
        }
        val en = play(false)
        assertEquals("Starting route to Toit, 23 minutes", en.first())
        assertTrue(en.toString(), en.any { it.startsWith("In ") && it.contains("turn left onto Hosur Road") })
        assertEquals("You have arrived", en.last())
        val hi = play(true)
        assertEquals("Toit ka route shuru, 23 minute", hi.first())
        assertTrue(hi.toString(), hi.any { it.contains("baad left lo, Hosur Road par") })
        assertEquals("Aap pahunch gaye", hi.last())
        assertEquals(en.size, hi.size)
    }
}
