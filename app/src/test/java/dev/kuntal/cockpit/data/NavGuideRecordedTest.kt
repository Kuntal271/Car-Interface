package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Google Maps' navigation notification as it really reads, from captures other open-source projects published
 * (maps/notifications/maps_notifications.tsv, each row with its source). Two layouts are in use: the 2026 one ("260 m · Turn right
 * onto X" in the title, "Arrive 5:41 pm" in the sub text) and the older one (the distance alone in the title, the road in the text,
 * "7 min · 2.6 km · 07:04 ETA" in the sub text). Maps writes a no-break space before every unit and a narrow one before am/pm.
 */
class NavGuideRecordedTest {
    private class Row(val source: String, val title: String?, val text: String?, val sub: String?, val big: String?, val note: String) {
        fun guide() = NavGuide.from(title, text, sub, big)
    }

    private val rows: List<Row> by lazy {
        val tsv = requireNotNull(javaClass.classLoader!!.getResource("maps/notifications/maps_notifications.tsv")).readText()
        tsv.lines().drop(1).filter { it.isNotBlank() }.map { line ->
            val f = line.split('\t').map { it.replace("\\n", "\n").replace("\\t", "\t").ifEmpty { null } }
            Row(f[0].orEmpty(), f[1], f[2], f[3], f[4], f.getOrNull(5).orEmpty())
        }
    }

    private fun row(title: String?, text: String?, sub: String?): NavGuide =
        requireNotNull(rows.first { it.title == title && it.text == text && it.sub == sub }.guide())

    private val unit = Regex("""\d+(?:[.,]\d+)?\s?(?:km|m|mi|ft|yd)\b""")

    @Test fun theFileHoldsRealCapturesOfBothLayouts() {
        assertTrue(rows.size.toString(), rows.size >= 40)
        assertTrue(rows.any { it.sub?.startsWith("Arrive") == true })
        assertTrue(rows.any { it.sub?.endsWith("ETA") == true })
    }

    @Test fun everyTurnReadsWithItsDistanceApartAndNoSeparatorLeft() {
        for (r in rows) {
            val g = r.guide() ?: continue
            val where = "${r.title} | ${r.text} | ${r.sub}"
            assertFalse(where, g.instruction.contains('·'))
            assertFalse("a distance left in the instruction: $where -> ${g.instruction}", unit.containsMatchIn(g.instruction.replace('\u00a0', ' ')))
            assertFalse("a no-break space reached the screen: $where", (g.distance ?: "").contains('\u00a0'))
            val said = (r.title ?: "").replace('\u00a0', ' ')
            if (unit.find(said)?.range?.first == 0) assertEquals(where, unit.find(said)!!.value, g.distance)
        }
    }

    @Test fun maps2026LayoutGivesTheTurnTheDistanceAndTheArrival() {
        val g = row("260\u00a0m · Turn right onto <STREET>", null, "Arrive 5:41\u202fpm")
        assertEquals("Turn right onto <STREET>", g.instruction)
        assertEquals("260 m", g.distance)
        assertEquals("5:41 PM", g.arrival)
        assertNull("this layout gives no minutes left", g.timeLeft)
        assertNull(g.distanceLeft)
        assertEquals("19:59", row("Head north", null, "Arrive 19:59").arrival)
        assertEquals("350 ft", row("350\u00a0ft · Turn left toward Street A", null, "Arrive 7:59\u202fpm").distance)
    }

    @Test fun olderLayoutGivesMinutesDistanceAndArrival() {
        val g = row("1.2\u00a0km", "Kodigehalli Main Rd", "9 min · 3.0\u00a0km · 17:02 ETA")
        assertEquals("Kodigehalli Main Rd", g.instruction)
        assertEquals("1.2 km", g.distance)
        assertEquals("9 min", g.timeLeft)
        assertEquals(9, g.minutesLeft)
        assertEquals("3.0 km", g.distanceLeft)
        assertEquals("17:02", g.arrival)
        val long = row(null, "Silver Canoe Way toward Meditation Lane", "23 hr 33 min · 110 km · 15:07 ETA")
        assertEquals("23 hr 33 min", long.timeLeft)
        assertEquals(23 * 60 + 33, long.minutesLeft)
        assertEquals("110 km", long.distanceLeft)
        assertEquals("4.6 mi", row("100 yd", "High St towards Blah", "13 min · 4.6 mi · 11:55 ETA").distanceLeft)
    }

    @Test fun theLastStepCountsDownToZeroMinutes() {
        val g = row(null, "Holy Trinity Church", "0 min · 10\u00a0m · 07:07 ETA")
        assertEquals("Holy Trinity Church", g.instruction)
        assertEquals("0 min", g.timeLeft)
        assertNull("no minutes left is not a number to add to the clock", g.minutesLeft)
        assertEquals("10 m", g.distanceLeft)
    }

    @Test fun reroutingAndStartingAreNotTurns() {
        assertTrue(row(null, "Rerouting...", null).rerouting)
        assertTrue(row("Rerouting...", null, "Arrive 10:26 AM").rerouting)
        assertTrue(row("Starting navigation…", null, null).starting)
        assertFalse(row("Head north", null, "Arrive 19:59").rerouting)
    }

    @Test fun maps2026AlertsAndEmptyPostsAreNotATurn() {
        // The traffic alert is a separate, not-ongoing notification (NavWatch drops it); its group summary carries no text at all.
        for (r in rows.filter { it.title == null && it.text == null && it.sub == null }) assertNull(r.note, r.guide())
    }

    @Test fun hindiMinutesAndHoursReadToo() {
        // Not a capture (none has been published): Maps' Hindi units as the turn-card tests already use them.
        val g = NavGuide.from("250 मी", "100 फ़ीट रोड पर बाएँ मुड़ें", "1 घंटा 5 मिनट · 4.5 किमी · 9:41 pm")!!
        assertEquals("1 घंटा 5 मिनट", g.timeLeft)
        assertEquals(65, g.minutesLeft)
        assertEquals("4.5 किमी", g.distanceLeft)
        assertEquals("9:41 PM", g.arrival)
    }
}
