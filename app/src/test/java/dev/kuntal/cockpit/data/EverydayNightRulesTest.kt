package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The night version driven as one day, the rules (docs/teams/findings/night/everyday.md): a fill-up in Hinglish figures, and the postcard's road. */
class EverydayNightRulesTest {
    private fun fill(s: String): String = (LocalGrammar.parse(s)?.command as? MegCommand.LogFuel)?.let { "${it.litres} ${it.rupees}" } ?: "none"

    @Test fun `figures as they are said at an Indian pump`() {
        val said = mapOf(
            "tees litre teen hazaar do sau ka petrol dalwaya" to "30.0 3200",
            "chalis litre chaar hazaar ka petrol bharwaya" to "40.0 4000",
            "tees litre petrol dalwaya 3200 ka" to "30.0 3200",
            "pachees litre petrol dalwaya pachees sau ka" to "25.0 2500",
            "pandrah litre petrol dalwaya pandrah sau ka" to "15.0 1500",
            "tees litre petrol dalwaya saadhe teen hazaar ka" to "30.0 3500",
            "bees litre petrol dalwaya dhai hazaar ka" to "20.0 2500",
            "paintis litre petrol dalwaya paintis sau ka" to "35.0 3500",
            "das litre petrol dalwaya ek hazaar pachas ka" to "10.0 1050",
        )
        val got = said.keys.associateWith(::fill)
        assertEquals(said.entries.joinToString("\n"), got.entries.joinToString("\n"))
    }

    /** Fifteen minutes at 60 with the only stop at the end: the parked minutes a trip keeps after it are no part of the road. */
    @Test fun `the postcard's road ends where the drive did`() {
        val moving = List(180) { TripPoint(60.0, null) }
        val parked = List(36) { TripPoint(0.0, null) }                  // the three minutes standing that closed it
        val t = TripRecord(1, 0, 180L * TripRecord.STEP_SEC * 1000, 15.0, 60.0, 60.0, null, null, moving + parked, emptyList())
        val road = TripStory.road(t, 40)
        assertTrue("flat for the last ${road.reversed().takeWhile { it < .5f }.size} of 40 before Arrived: $road", road.takeLast(4).all { it > .5f })
    }
}
