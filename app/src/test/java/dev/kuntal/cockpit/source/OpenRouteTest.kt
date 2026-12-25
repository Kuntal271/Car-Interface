package dev.kuntal.cockpit.source

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException

/** The open router and place search, read from real answers recorded from OSRM and Nominatim (app/src/test/resources/maps). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenRouteTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val from = LatLon(12.9756, 77.6066)

    @Test fun aRealOsrmRouteIsRead() {
        val urls = mutableListOf<String>()
        val r = OpenRoute { url -> urls += url; res("osrm_mg_road_indiranagar.json") }.route(from, to, heading = 92f)
        val route = (r as Fetched.Ok).value
        assertTrue(route.points.size > 20)
        assertEquals(4724.9, route.distanceM, 0.1)
        // "Continue onto Swamy Vivekananda Road" (a name change, straight on) is no turn: dropped since night review M19
        assertEquals(listOf(Turn.Depart, Turn.SlightRight, Turn.Right, Turn.Arrive), route.steps.map { it.turn })
        assertEquals("Turn right onto 100 Feet Road", route.steps[2].instruction)
        // every manoeuvre is pinned to a point of the line, in order, the last at its end
        val idx = route.steps.map { it.pointIndex }
        assertEquals(idx.sorted(), idx)
        assertEquals(route.points.size - 1, idx.last())
        assertEquals(0, idx.first())
        // the line's own length agrees with the router's distance
        assertEquals(route.distanceM, route.lengthM, route.distanceM * 0.02)
        // coordinates go lon,lat with a dot whatever the locale; the heading asks the router to start the way the car points
        assertTrue(urls.single(), urls.single().contains("/driving/77.606600,12.975600;77.641200,12.971900?"))
        assertTrue(urls.single(), urls.single().contains("&bearings=92,60;"))
    }

    @Test fun realNominatimPlacesAreRead() {
        val urls = mutableListOf<String>()
        val r = OpenRoute { url -> urls += url; res("nominatim_indiranagar.json") }.search("  Indiranagar  ", near = from)
        val places = (r as Fetched.Ok).value
        assertEquals(3, places.size)
        assertEquals("Indiranagar", places[0].name)
        assertEquals("Jogpalya, Bengaluru Central City Corporation, Bengaluru", places[0].detail)
        assertEquals(12.9732913, places[0].at.lat, 1e-9)
        assertTrue(urls.single().contains("q=Indiranagar&"))
        assertTrue(urls.single().contains("&viewbox="))
        assertTrue("around the car first", urls.single().endsWith("&bounded=1"))
    }

    /**
     * "airport" from Bengaluru with the box only a bias answered Kerala, Helsinki and Hong Kong (Nominatim, 2026-12). The box alone
     * is asked first; everywhere only when it has nothing; and without a position there is no box at all.
     */
    @Test fun placesAroundTheCarComeFirstAndEverywhereOnlyWhenThereAreNone() {
        val urls = mutableListOf<String>()
        val near = OpenRoute { url -> urls += url; if (url.contains("bounded=1")) "[]" else res("nominatim_indiranagar.json") }
        assertEquals(3, (near.search("Indiranagar", from) as Fetched.Ok).value.size)
        assertEquals(2, urls.size)
        assertTrue(urls[0].contains("&viewbox=") && urls[0].endsWith("&bounded=1"))
        assertTrue(urls[1].contains("&viewbox=") && !urls[1].contains("bounded"))
        urls.clear()
        assertEquals(Fetched.Failed(NetFail.Offline), OpenRoute { url -> urls += url; null }.search("Indiranagar", from))
        assertEquals("a failed local search is not retried everywhere", 1, urls.size)
    }

    @Test fun failuresSayWhy() {
        assertEquals(Fetched.Failed(NetFail.Offline), OpenRoute { null }.route(from, to))
        assertEquals(Fetched.Failed(NetFail.Offline), OpenRoute { throw IOException("reset") }.search("x", null))
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { throw OpenRoute.ServerError(429) }.route(from, to))
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { "<html>busy</html>" }.route(from, to))
        assertEquals(Fetched.Failed(NetFail.NotFound), OpenRoute { """{"code":"NoRoute","routes":[]}""" }.route(from, to))
        assertEquals(Fetched.Failed(NetFail.NotFound), OpenRoute { """{"code":"Ok","routes":[{"geometry":"","legs":[]}]}""" }.route(from, to))
        assertEquals(Fetched.Ok(emptyList<Destination>()), OpenRoute { "[]" }.search("nowhere", null))
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { "{}" }.search("x", null))
    }

    @Test fun nonsenseIsNotSentAnywhere() {
        var asked = 0
        val client = OpenRoute { asked++; "[]" }
        assertEquals(Fetched.Failed(NetFail.NotFound), client.route(LatLon(Double.NaN, 0.0), to))
        assertEquals(Fetched.Failed(NetFail.NotFound), client.route(from, to.copy(at = LatLon(0.0, 400.0))))
        assertEquals(Fetched.Ok(emptyList<Destination>()), client.search("   ", from))
        assertEquals(0, asked)
    }

    @Test fun oddQueriesAreEncodedAndBounded() {
        val urls = mutableListOf<String>()
        val client = OpenRoute { url -> urls += url; "[]" }
        client.search("कोरमंगला & 5th Block #1 🚗", null)
        client.search("x".repeat(5_000), LatLon(Double.NaN, 1.0))
        assertTrue(urls[0], urls[0].contains("q=%E0%A4%95") && urls[0].contains("%26") && !urls[0].contains(" "))
        assertTrue(urls[1].length < 400)
        assertTrue(!urls[1].contains("viewbox"))
    }

    @Test fun placesWithoutCoordinatesOrNamesAreSkipped() {
        val body = """[{"lat":"x","lon":"1"},{"lat":"95","lon":"1","name":"Off the globe"},{"lat":"1","lon":"2","display_name":"Only, An, Address"},
            |{"lat":"1","lon":"2"}, 7, null]""".trimMargin()
        val places = OpenRoute.parsePlaces(body)
        assertEquals(listOf("Only"), places.map { it.name })
        assertEquals("An, Address", places[0].detail)
    }
}
