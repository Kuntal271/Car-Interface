package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenFreeMap's rule for one download (3,000 tiles, 50 MB), counted on the tile pyramid. */
class OfflineAreasTest {
    @Test fun `a point is one tile at each zoom`() {
        val p = AreaBounds(12.970, 77.590, 12.9701, 77.5901)
        assertEquals(OfflineAreas.MAX_ZOOM - OfflineAreas.MIN_ZOOM + 1, OfflineAreas.tiles(p))
    }

    @Test fun `a city view fits and a region does not, with the widest square that fits`() {
        val city = OfflineAreas.check(OfflineAreas.square(12.97, 77.59, 30.0))
        assertTrue("$city", city is AreaCheck.Fits)
        val big = OfflineAreas.check(OfflineAreas.square(12.97, 77.59, 300.0)) as AreaCheck.TooLarge
        val side = big.maxSideKm
        val fits = OfflineAreas.estimate(OfflineAreas.square(12.97, 77.59, side.toDouble()))
        val over = OfflineAreas.estimate(OfflineAreas.square(12.97, 77.59, side + 1.0))
        assertTrue("$side km: $fits", fits.tiles <= OfflineAreas.MAX_TILES && fits.bytes <= OfflineAreas.MAX_BYTES)
        assertTrue("${side + 1} km: $over", over.tiles > OfflineAreas.MAX_TILES || over.bytes > OfflineAreas.MAX_BYTES)
        assertTrue("about the size of a city and its ring road: $side", side in 20..120)
    }

    @Test fun `no area, or a broken one, is not an area`() {
        assertEquals(AreaCheck.NoArea, OfflineAreas.check(AreaBounds(Double.NaN, 0.0, 1.0, 1.0)))
        assertEquals(AreaCheck.NoArea, OfflineAreas.check(AreaBounds(13.0, 77.0, 12.0, 78.0)))
    }

    @Test fun `sizes as the driver hears them`() {
        assertEquals("38 MB", OfflineAreas.size(38L shl 20))
        assertEquals("800 KB", OfflineAreas.size(800L * 1024))
        assertEquals("1 KB", OfflineAreas.size(3))
    }
}
