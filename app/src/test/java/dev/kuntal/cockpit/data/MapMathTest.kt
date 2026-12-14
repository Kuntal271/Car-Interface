package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The split screen's map: tile addresses and where they sit around the car. */
class MapMathTest {
    @Test fun knownTileForBengaluru() {
        // The slippy-map formula worked out independently: MG Road, Bengaluru at zoom 16 is tile 46895 / 30385.
        val z = 16
        val f = GeoFix(12.9756, 77.6066)
        assertEquals(46895, (MapMath.worldX(f.lon, z) / MapMath.TILE).toInt())
        assertEquals(30385, (MapMath.worldY(f.lat, z) / MapMath.TILE).toInt())
    }

    @Test fun projectionRoundTrips() {
        val f = GeoFix(28.6139, 77.2090)
        assertEquals(f.lat, MapMath.latAt(MapMath.worldY(f.lat, 15), 15), 1e-9)
        assertEquals(f.lon, MapMath.lonAt(MapMath.worldX(f.lon, 15), 15), 1e-9)
    }

    @Test fun visibleTilesCoverTheView() {
        val tiles = MapMath.visible(MapMath.FALLBACK, 16, 700.0, 600.0)
        assertTrue(tiles.size in 9..16)
        // every pixel of the view lies in some tile
        for (px in listOf(-350.0, 0.0, 349.0)) for (py in listOf(-300.0, 0.0, 299.0)) {
            assertTrue("$px,$py", tiles.any { px >= it.left && px < it.left + 256 && py >= it.top && py < it.top + 256 })
        }
    }

    @Test fun xWrapsAcrossTheDateLine() {
        val tiles = MapMath.visible(GeoFix(0.0, 179.999), 3, 600.0, 256.0)
        assertTrue(tiles.all { it.x in 0..7 })
        assertTrue(tiles.any { it.x == 0 } && tiles.any { it.x == 7 })
    }
}
