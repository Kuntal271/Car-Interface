package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A place a friend sent: geo: links, Google Maps links with coordinates, plain coordinates in a message; short links and junk are not followed. */
class SharedPinTest {
    private fun pin(s: String) = SharedPin.parse(s) as SharedPin.Read.Pin

    @Test fun geoLinksWithAndWithoutAName() {
        assertEquals(LatLon(12.9716, 77.5946), pin("geo:12.9716,77.5946").at)
        val p = pin("geo:0,0?q=12.9719,77.6412(Toit%20Brewpub)")
        assertEquals(LatLon(12.9719, 77.6412), p.at)
        assertEquals("Toit Brewpub", p.name)
        assertEquals(LatLon(12.97, 77.64), pin("geo:12.97,77.64;u=35").at)
    }

    @Test fun googleMapsLinksAndPlainCoordinatesInAMessage() {
        assertEquals(LatLon(12.9352, 77.6245), pin("https://maps.google.com/?q=12.9352,77.6245").at)
        val p = pin("https://www.google.com/maps/place/Koramangala+5th+Block/@12.9352,77.6245,15z")
        assertEquals("Koramangala 5th Block", p.name)
        assertEquals(LatLon(12.9352, 77.6245), p.at)
        assertEquals(LatLon(12.9716, 77.5946), pin("Meet here: 12.9716, 77.5946 at 7").at)
        assertEquals(null, pin("Location: https://maps.google.com/maps?ll=12.97,77.59&z=16").name)
    }

    @Test fun aShortLinkNeedsTheNetworkAndIsNotFollowed() {
        assertEquals(SharedPin.Read.Short, SharedPin.parse("https://maps.app.goo.gl/AbCdEf123"))
        assertEquals(SharedPin.Read.Short, SharedPin.parse("Here: https://goo.gl/maps/xyz"))
    }

    @Test fun badHugeOrHostileInputIsNoPin() {
        for (bad in listOf(null, "", "hello", "geo:0,0", "geo:0,0?q=MG Road Bengaluru", "geo:95,77", "geo:12,190", "12, 77",
            "x".repeat(5_000) + " 12.97,77.59", "geo:NaN,NaN", "geo:1e309,1")) {
            assertTrue("$bad", SharedPin.parse(bad) is SharedPin.Read.None)
        }
        val evil = pin("geo:0,0?q=12.97,77.59(" + "\u0007\u202Eevil\n".repeat(30) + ")")
        assertTrue("no control or direction characters, short: ${evil.name}", evil.name!!.length <= 60 && evil.name!!.none { it.isISOControl() || it == '\u202E' })
    }

    /** The "@" in a link is the middle of the sender's map, not the place. */
    @Test fun aLinkCopiedFromABrowserIsThePlaceNotTheMapsMiddle() {
        val p = pin("https://www.google.com/maps/place/Toit/@12.9790,77.6380,17z/data=!3m1!4b1!4m6!3m5!1s0x3bae:0x1!8m2!3d12.9792!4d77.6407!16s")
        assertEquals(LatLon(12.9792, 77.6407), p.at)
        assertEquals("Toit", p.name)
        val way = "https://www.google.com/maps/dir/12.9000,77.5000/12.9700,77.5900/@12.9300,77.5500,13z"
        assertEquals("neither the middle nor the start of the route", SharedPin.Read.None, SharedPin.parse(way))
        assertEquals(LatLon(12.97, 77.59), pin("https://www.google.com/maps/dir/?api=1&destination=12.97,77.59").at)
    }
}
