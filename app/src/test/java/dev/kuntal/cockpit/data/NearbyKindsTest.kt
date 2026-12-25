package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.source.OpenRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Night review M6: food, chai, a mechanic and plurals are kinds of place, searched near the car closest first, never the world. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class NearbyKindsTest {
    @Test fun everyWordInMegsHintAndThePluralsAreKinds() {
        for (w in listOf("petrol", "ATM", "food", "chai", "coffee", "pharmacy", "parking", "restaurants", "petrol pumps", "atms", "dhaba", "mechanic", "cafes")) {
            val q = PlaceQuery.of("$w nearby")                                      // as Meg passes it, "find" taken off
            assertTrue(w, q.kind && q.nearest)
        }
        assertEquals(setOf("restaurant", "fast_food", "food_court"), PlaceQuery.of("food").osmTypes)
        assertEquals("Restaurant", PlaceQuery.label("fast_food"))
    }

    @Test fun aKindIsAskedInGrowingCirclesClosestFirstAndNeverAcrossTheWorld() {
        val asked = mutableListOf<String>()
        val car = LatLon(12.9716, 77.5946)
        val near = """{"lat":"12.9720","lon":"77.5950","type":"fast_food","name":"Near Dosa"}"""
        val farther = """{"lat":"12.9900","lon":"77.6100","type":"restaurant","name":"Far Thali"}"""
        val shop = """{"lat":"12.9718","lon":"77.5947","type":"bakery","name":"Food World"}"""
        var calls = 0
        val r = OpenRoute(pause = {}) { url -> asked += url; if (calls++ < 2) "[]" else "[$farther,$shop,$near]" }.search("restaurants", car)
        assertEquals(listOf("Near Dosa", "Far Thali"), (r as Fetched.Ok).value.map { it.name })
        assertEquals("three growing circles", 3, asked.size)
        assertTrue(asked.all { it.contains("bounded=1") })
        val none = OpenRoute(pause = {}) { url -> asked += url; "[]" }.search("nearest Toit", car)
        assertTrue((none as Fetched.Ok).value.isEmpty())
        assertTrue("a nearest name is not looked for across the world: $asked", asked.all { it.contains("bounded=1") })
    }
}
