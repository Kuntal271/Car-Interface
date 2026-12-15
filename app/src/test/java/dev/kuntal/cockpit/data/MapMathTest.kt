package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The split screen's map: Web Mercator, and the distances and bearings route following is built on. */
class MapMathTest {
    @Test fun knownTileForBengaluru() {
        // The slippy-map formula worked out independently: MG Road, Bengaluru at zoom 16 is tile 46895 / 30385.
        val f = GeoFix(12.9756, 77.6066)
        assertEquals(46895, (MapMath.worldX(f.lon, 16.0) / MapMath.TILE).toInt())
        assertEquals(30385, (MapMath.worldY(f.lat, 16.0) / MapMath.TILE).toInt())
    }

    @Test fun projectionRoundTrips() {
        val f = GeoFix(28.6139, 77.2090)
        assertEquals(f.lat, MapMath.latAt(MapMath.worldY(f.lat, 15.5), 15.5), 1e-9)
        assertEquals(f.lon, MapMath.lonAt(MapMath.worldX(f.lon, 15.5), 15.5), 1e-9)
    }

    @Test fun distanceAndBearingMatchKnownValues() {
        // Bengaluru MG Road to Indiranagar 100 Feet Road: about 4.0 km, roughly east.
        val a = LatLon(12.9756, 77.6066)
        val b = LatLon(12.9719, 77.6412)
        assertEquals(3770.0, MapMath.distanceM(a, b), 60.0)
        assertEquals(96.0, MapMath.bearingDeg(a, b), 2.0)
        assertEquals(0.0, MapMath.distanceM(a, a), 1e-9)
        // one degree of latitude is ~111 km everywhere
        assertEquals(111_195.0, MapMath.distanceM(LatLon(0.0, 0.0), LatLon(1.0, 0.0)), 50.0)
    }

    @Test fun pointsAreProjectedOntoSegments() {
        val a = LatLon(12.97, 77.60)
        val b = LatLon(12.97, 77.61)                              // ~1.08 km east
        val (t, off) = MapMath.onSegment(LatLon(12.9709, 77.605), a, b)
        assertEquals(0.5, t, 0.01)
        assertEquals(100.0, off, 2.0)
        assertEquals(0.0, MapMath.onSegment(LatLon(12.97, 77.59), a, b).first, 1e-9)     // before the start: clamped
        assertEquals(0.0, MapMath.onSegment(a, a, a).first, 1e-9)                         // a zero-length segment does not divide by zero
    }

    @Test fun nonsensePointsAreNotValid() {
        assertFalse(LatLon(Double.NaN, 0.0).valid)
        assertFalse(LatLon(0.0, Double.POSITIVE_INFINITY).valid)
        assertFalse(LatLon(91.0, 0.0).valid)
        assertFalse(LatLon(0.0, -181.0).valid)
        assertTrue(LatLon(-90.0, 180.0).valid)
    }

    @Test fun headingCountsOnlyWhenMoving() {
        assertFalse(GeoFix(0.0, 0.0, bearing = 90f, speedMps = 1f).moving)
        assertFalse(GeoFix(0.0, 0.0, bearing = null, speedMps = 20f).moving)
        assertFalse(GeoFix(0.0, 0.0, bearing = Float.NaN, speedMps = 20f).moving)
        assertTrue(GeoFix(0.0, 0.0, bearing = 90f, speedMps = 20f).moving)
    }
}
