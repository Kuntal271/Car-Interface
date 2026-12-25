package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Places as drivers say them, the way speech recognition hands them over. */
class PlaceQueryTest {
    @Test fun aNamedPlaceKeepsTheDriversWordsWithoutTheFillers() {
        assertEquals(PlaceQuery("MG Road", nearest = false), PlaceQuery.of("umm MG Road please"))
        assertEquals("Phoenix Marketcity", PlaceQuery.of("the Phoenix Marketcity").text)
        assertEquals("Indiranagar", PlaceQuery.of("Hey Meg, Indiranagar chalo").text)
        assertEquals("Orion Mall", PlaceQuery.of("Orion Mall.").text)
        assertEquals("Le Meridien", PlaceQuery.of("Le Meridien").text)                // a name's own small words stay
        assertFalse(PlaceQuery.of("airport").nearest)
    }

    @Test fun kindsOfPlaceAreAskedForByTheMapsWordAndTheClosestIsMeant() {
        for (s in listOf("nearest petrol pump", "petrol bunk", "petrol pump near me", "the nearest petrol pump please", "petrol pump ke paas", "CNG")) {
            val q = PlaceQuery.of(s)
            assertEquals(s, "fuel", q.text)
            assertEquals(s, "fuel", q.osmType)
            assertTrue(s, q.nearest)
        }
        assertEquals("hospital", PlaceQuery.of("nearest hospital").text)
        assertEquals("pharmacy", PlaceQuery.of("medical shop").text)
        assertEquals("atm", PlaceQuery.of("ATM near me").text)
        assertEquals("charging_station", PlaceQuery.of("EV charger").osmType)
    }

    @Test fun nearestWithANameIsTheClosestOfThatName() {
        val q = PlaceQuery.of("nearest Starbucks")
        assertEquals("Starbucks", q.text)
        assertTrue(q.nearest)
        assertFalse(q.kind)
    }

    @Test fun nothingButFillersIsNothing() {
        assertEquals("", PlaceQuery.of("umm the please").text)
        assertEquals("", PlaceQuery.of("  ").text)
        assertEquals("", PlaceQuery.of("nearest").text)
    }

    @Test fun namelessPlacesAreCalledByTheirKind() {
        assertEquals("Petrol pump", PlaceQuery.label("fuel"))
        assertEquals("ATM", PlaceQuery.label("atm"))
        assertEquals("Cafe", PlaceQuery.label("cafe"))                       // a kind since night review M6
        assertEquals(null, PlaceQuery.label("bakery"))
    }
}
