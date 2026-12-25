package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Night review M19: a road that only changes its name is no turn; a flyover, though straight on, is one to take. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class NameChangeTest {
    private fun read(name: String) = OpenRoute.parseRoute(
        requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText(), Destination("To", "", LatLon(13.2, 77.7)),
    )!!

    @Test fun theAirportRouteHasNoContinueOntoAndKeepsItsTurns() {
        val r = read("blr/osrm_airport.json")
        assertTrue(r.steps.map { it.instruction }.toString(), r.steps.none { it.instruction.startsWith("Continue onto") })
        assertTrue(r.steps.size >= 5)
    }

    @Test fun aFlyoverIsKeptAndSaidAsOneToTake() {
        val r = read("blr/osrm_via_indiranagar_to_koramangala.json")
        val all = r.steps.map { it.instruction }
        assertTrue("$all", all.none { it.startsWith("Continue onto") && !it.contains("Flyover", true) })
        val body = requireNotNull(javaClass.classLoader!!.getResource("maps/blr/osrm_via_indiranagar_to_koramangala.json")).readText()
        if (body.contains("Flyover")) assertTrue("$all", all.any { it.startsWith("Take the") && it.contains("Flyover") })
    }
}
