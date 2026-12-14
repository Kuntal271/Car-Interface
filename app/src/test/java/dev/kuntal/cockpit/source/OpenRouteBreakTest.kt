package dev.kuntal.cockpit.source

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.roundToLong

/** QA breaks for the open router and place search: hostile bodies and routes that come back to where they began. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenRouteBreakTest {
    private val home = Destination("Home", "", LatLon(12.97, 77.60))
    private val from = LatLon(12.97, 77.60)

    /** Google's polyline encoding at precision 6, the inverse of Polyline.decode. */
    private fun encode(pts: List<LatLon>): String {
        val sb = StringBuilder()
        var pLat = 0L
        var pLon = 0L
        fun put(v: Long) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) { sb.append(((0x20 or (x and 0x1f).toInt()) + 63).toChar()); x = x shr 5 }
            sb.append((x + 63).toInt().toChar())
        }
        for (p in pts) {
            val lat = (p.lat * 1e6).roundToLong()
            val lon = (p.lon * 1e6).roundToLong()
            put(lat - pLat); put(lon - pLon)
            pLat = lat; pLon = lon
        }
        return sb.toString()
    }

    private fun step(type: String, at: LatLon, modifier: String? = null, name: String = "") =
        """{"name":"$name","maneuver":{"type":"$type",${modifier?.let { "\"modifier\":\"$it\"," }.orEmpty()}"location":[${at.lon},${at.lat}]}}"""

    @Test fun aDeeplyNestedBodyIsAServerFailureNotACrash() {
        val bomb = "[".repeat(500_000)
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { bomb }.route(from, home))
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { "{\"a\":" .repeat(200_000) }.route(from, home))
        assertEquals(Fetched.Failed(NetFail.Server), OpenRoute { bomb }.search("Indiranagar", from))
    }

    @Test fun aRoundTripArrivesAtTheEndOfTheLineNotTheStart() {
        // Out east 1 km and back on the same road to the start: the departure and the arrival are the same spot.
        val out = (0..10).map { LatLon(12.97, 77.60 + it * 0.001) }
        val pts = out + out.reversed().drop(1)
        val body = """{"code":"Ok","routes":[{"geometry":"${encode(pts)}","distance":2168,"duration":260,"legs":[{"steps":[""" +
            listOf(step("depart", pts.first()), step("continue", pts[10], "uturn"), step("arrive", pts.last())).joinToString(",") +
            "]}]}]}"
        val r = (OpenRoute { body }.route(from, home) as Fetched.Ok).value
        assertEquals(listOf(Turn.Depart, Turn.UTurn, Turn.Arrive), r.steps.map { it.turn })
        assertEquals(listOf(0, 10, pts.size - 1), r.steps.map { it.pointIndex })
        // past the U-turn, the card counts down to the arrival, not "0 m"
        val p = RouteProgress.of(r, LatLon(12.97, 77.605), hint = 15)!!
        assertEquals(Turn.Arrive, p.next!!.turn)
        assertTrue("to next ${p.toNextM}", p.toNextM > 400)
    }

    @Test fun oddBodiesNeverThrow() {
        val bodies = listOf(
            "", "null", "[]", "{}", "{\"code\":\"Ok\"}", "{\"code\":\"Ok\",\"routes\":null}", "{\"code\":\"Ok\",\"routes\":[null]}",
            "{\"code\":\"Ok\",\"routes\":[{\"geometry\":12,\"legs\":\"x\"}]}",
            "{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"${encode(listOf(from, LatLon(12.98, 77.61)))}\",\"distance\":\"far\"," +
                "\"legs\":[{\"steps\":[{\"maneuver\":{\"type\":null,\"location\":[\"a\",null]}},{\"maneuver\":[]},7]}]}]}",
            "﻿{\"code\":\"Ok\"}", "\u0000".repeat(1000), "🚗".repeat(10_000),
        )
        for (b in bodies) OpenRoute { b }.route(from, home)
        val places = listOf("[{\"lat\":\"NaN\",\"lon\":\"1\",\"name\":\"x\"}]", "[{\"lat\":12.9,\"lon\":77.6,\"name\":\"इंदिरानगर 🍺\"}]", "[1,null,\"a\"]")
        for (b in places) OpenRoute { b }.search("x", null)
        val dev = OpenRoute { places[1] }.search("इंदिरानगर", null) as Fetched.Ok
        assertEquals("इंदिरानगर 🍺", dev.value.single().name)
    }
}
