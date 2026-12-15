package dev.kuntal.cockpit.source

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Everyday Bengaluru destinations against REAL answers recorded from Nominatim and OSRM (app/src/test/resources/maps/blr, asked from
 * the city centre 12.9716, 77.5946 with the app's own User-Agent): what the driver gets is what the services really say.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenRouteBengaluruTest {
    private val centre = LatLon(12.9716, 77.5946)
    private fun res(name: String) = javaClass.classLoader!!.getResource("maps/blr/$name")?.readText()
    private val asked = mutableListOf<String>()
    private var pauses = 0

    /** Answers like the real services: each recorded query by its words and box. */
    private val client = OpenRoute(get = { url -> asked += url; answer(url) }, pause = { pauses++ })

    private fun answer(url: String): String? {
        if (url.contains("router.project-osrm.org")) return null
        val q = Regex("[?&]q=([^&]*)").find(url)!!.groupValues[1]
        val small = url.contains("viewbox=77.5646")                                // the 3 km box around the centre
        val key = when (q) {
            "fuel", "hospital", "pharmacy", "atm" -> if (small) "${q}_3km" else return "[]"
            "airport" -> "airport"; "MG+Road" -> "mg_road"; "Indiranagar" -> "indiranagar"; "Koramangala" -> "koramangala"
            "Whitefield" -> "whitefield"; "Phoenix+Marketcity" -> "phoenix"; "Orion+Mall" -> "orion"; "Majestic" -> "majestic"
            else -> return "[]"
        }
        return res(if (key.endsWith("3km")) "nominatim_$key.json" else "nominatim_${key}_bounded.json")
    }

    private fun first(said: String): Destination = (client.search(said, centre) as Fetched.Ok).value.first()

    @Test fun theNamedPlacesDriversAskForComeBackFirst() {
        assertEquals("Kempegowda International Airport", first("airport").name)
        assertEquals("Mahatma Gandhi Road", first("MG Road").name)
        assertEquals("Indiranagar", first("umm Indiranagar please").name)
        assertEquals("Koramangala", first("Koramangala").name)
        assertEquals("Orion Mall", first("Orion Mall").name)
        assertEquals("Kempegowda Bus Station", first("Majestic").name)
        // every one of them near the car, not across the world: the box is asked first
        for (s in listOf("airport", "MG Road", "Indiranagar", "Koramangala", "Whitefield", "Orion Mall", "Majestic")) {
            assertTrue(s, MapMath.distanceM(centre, first(s).at) < 60_000)
        }
        assertTrue(asked.all { it.contains("&bounded=1") })
    }

    @Test fun theMallIsTheMallNotTheCafeInsideIt() {
        val d = first("Phoenix Marketcity")
        assertEquals("Phoenix Marketcity Bangalore", d.name)
        assertTrue(d.detail, d.detail.startsWith("Starbucks"))
    }

    @Test fun theNearestPetrolPumpIsTheNearestAndHasAName() {
        val found = (client.search("Hey Meg nearest petrol pump", centre) as Fetched.Ok).value
        assertTrue(asked.single().contains("q=fuel&") && asked.single().contains("&bounded=1"))
        assertEquals(6, found.size)
        val d = found.map { MapMath.distanceM(centre, it.at) }
        assertEquals(d.sorted(), d)                                                  // closest first
        assertTrue(found.all { it.name.isNotBlank() })
        assertTrue(found.any { it.name == "Petrol pump" })                          // the nameless one is called by its kind
        assertTrue(d.first() < 3_500)
    }

    @Test fun anAtmSearchShowsOnlyAtms() {
        val found = (client.search("ATM near me", centre) as Fetched.Ok).value
        assertTrue(found.map { it.name }.toString(), found.none { it.name == "Sabha" || it.name == "Arts Gallery" })
        assertEquals(4, found.size)
    }

    @Test fun nothingInTheSmallCircleWidensItOneRequestASecond() {
        val found = (client.search("nearest hospital", centre) as Fetched.Ok).value
        assertEquals("St Philomenas Hospital OPD Building", found.first().name)     // the closest of the six, not the first Nominatim listed
        assertEquals(found.minBy { MapMath.distanceM(centre, it.at) }, found.first())
        assertEquals(0, pauses)
        asked.clear()
        client.search("pharmacy", LatLon(13.5, 77.0))                                // nowhere near a recording: all three circles
        assertEquals(3, asked.size)
        assertEquals(2, pauses)
    }

    @Test fun withNoPositionTheWholeWorldIsAskedOnce() {
        client.search("airport", null)
        assertEquals(1, asked.size)
        assertTrue(!asked.single().contains("viewbox"))
    }

    @Test fun everyRecordedRouteIsReadWhole() {
        for (key in listOf("airport", "mg_road", "indiranagar", "koramangala", "whitefield", "phoenix", "orion", "majestic", "hospital", "petrol")) {
            val body = res("osrm_$key.json")!!
            val r = requireNotNull(OpenRoute.parseRoute(body, Destination(key, "", LatLon(13.0, 77.6)))) { key }
            assertTrue(key, r.points.size > 10)
            assertEquals(key, r.distanceM, r.lengthM, r.distanceM * 0.03)
            val idx = r.steps.map { it.pointIndex }
            assertEquals(key, idx.sorted(), idx)
            assertTrue(key, r.steps.all { it.instruction.isNotBlank() })
            assertEquals(key, dev.kuntal.cockpit.data.Turn.Arrive, r.steps.last().turn)
        }
    }
}
