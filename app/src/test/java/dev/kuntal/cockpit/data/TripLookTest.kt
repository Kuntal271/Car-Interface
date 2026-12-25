package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night C48, the data half: each drive keeps the look it was driven in, and older files read as before. */
class TripLookTest {
    private fun trip(look: String? = null, ends: TripEnds? = null) =
        TripRecord(1, 1_766_000_000_000L, 1_766_000_600_000L, 5.0, 30.0, 45.0, null, null, List(120) { TripPoint(30.0, null) }, emptyList(),
            ends = ends, look = look)

    @Test fun `the look is kept at the end of the line, with or without places`() {
        assertEquals("Konkan", FileTripStore.decode(FileTripStore.encode(trip("Konkan")))!!.look)
        val both = FileTripStore.decode(FileTripStore.encode(trip("Natsu", TripEnds(SavedKind.Home, SavedKind.Work))))!!
        assertEquals("Natsu", both.look)
        assertEquals("Home to Work", both.ends?.label())
        assertNull("no places stays no places", FileTripStore.decode(FileTripStore.encode(trip("Natsu")))!!.ends)
    }

    @Test fun `older lines and a trip with no look read and write as before`() {
        val plain = FileTripStore.encode(trip())
        assertEquals(11, plain.split('\t').size)
        assertNull(FileTripStore.decode(plain)!!.look)
        assertNull(FileTripStore.decode(FileTripStore.encode(trip(ends = TripEnds(SavedKind.Home, null))))!!.look)
    }

    @Test fun `a name with the line's separators stays one cell`() {
        val back = FileTripStore.decode(FileTripStore.encode(trip("Odd\tlook").copy(ends = TripEnds(null, SavedKind.Work))))!!
        assertEquals("Odd look", back.look)
        assertEquals(SavedKind.Work, back.ends?.to)
    }

    @Test fun `a drive joined over a restart keeps the look it ended in`() {
        val a = trip("Dial"); val b = trip("Konkan").copy(id = 2, startMs = 1_766_000_700_000L, endMs = 1_766_001_300_000L)
        assertEquals("Konkan", TripJoin.join(a, b).look)
        assertEquals("Dial", TripJoin.join(a, b.copy(look = null)).look)
    }
}
