package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Memory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZonedDateTime

/** Meg's notes file and the routines learned from the navigations she started. */
class MegMemoryStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun notesSurviveARestartAndReplaceTheSameSubject() {
        val f = tmp.newFile("notes.tsv")
        val a = FileMemoStore(f)
        a.add("i parked on level 3", 1_000)
        a.add("the locker code is 42", 2_000)
        val replaced = a.add("i parked at b2", 3_000)
        assertEquals(listOf("i parked on level 3"), replaced.map { it.text })
        val b = FileMemoStore(f)
        assertEquals(listOf("i parked at b2", "the locker code is 42"), b.all().map { it.text })
        b.delete(setOf(b.all().first().id))
        assertEquals(listOf("the locker code is 42"), FileMemoStore(f).all().map { it.text })
    }

    @Test fun damagedLinesAndTheCap() {
        val f = tmp.newFile("notes.tsv")
        f.writeText("x\ty\tz\n5\t5\t\nnot a line\n7\t7\tgood note here\n")
        assertEquals(listOf("good note here"), FileMemoStore(f).all().map { it.text })
        val s = FileMemoStore(tmp.newFile("many.tsv"))
        repeat(Memory.MAX + 10) { s.add("note number $it unique${it}word", it.toLong()) }
        assertEquals(Memory.MAX, s.all().size)
    }

    private fun at(daysAgo: Long, h: Int, m: Int, base: ZonedDateTime) =
        base.minusDays(daysAgo).withHour(h).withMinute(m).toInstant().toEpochMilli()

    /** A night shift: 23:55 is ten minutes before 00:05, not a day after it. */
    @Test fun aRoutineBeforeMidnightIsOfferedJustAfterIt() {
        val wed = ZonedDateTime.of(2026, 12, 16, 0, 5, 0, 0, zone)
        val log = listOf(2L, 5L, 6L).map { NavStart(at(it, 23, 55, wed), "plant", "Plant") }
        assertEquals(23 * 60 + 55, RoutineFinder.suggest(log, wed.toInstant().toEpochMilli(), zone)?.usualMin)
        assertNull(RoutineFinder.suggest(log, wed.withHour(12).toInstant().toEpochMilli(), zone))
        // begun ten minutes ago, on the other side of midnight: she does not ask about the trip being driven
        val driving = log + NavStart(at(1, 23, 55, wed), "plant", "Plant")
        assertNull(RoutineFinder.suggest(driving, wed.toInstant().toEpochMilli(), zone))
    }

    @Test fun aRoutineIsOfferedNearTheUsualTime() {
        val wed = ZonedDateTime.of(2026, 12, 16, 9, 5, 0, 0, zone)          // a Wednesday, 9:05
        val log = listOf(1L, 2L, 5L, 6L).map { NavStart(at(it, 9, 10 + it.toInt(), wed), "the office", "The Office") } +
            NavStart(at(3, 18, 0, wed), "gym", "Gym")
        val r = RoutineFinder.suggest(log, wed.toInstant().toEpochMilli(), zone)
        assertEquals("the office", r?.destination)
        assertEquals(4, r?.days)
        assertTrue(r!!.usualMin in 9 * 60 + 11..9 * 60 + 16)
        // too early, already offered, already driven there today, or on a weekend: nothing
        assertNull(RoutineFinder.suggest(log, wed.withHour(7).toInstant().toEpochMilli(), zone))
        assertNull(RoutineFinder.suggest(log, wed.toInstant().toEpochMilli(), zone, skip = setOf("office")))
        val today = log + NavStart(wed.minusMinutes(30).toInstant().toEpochMilli(), "office", "Office")
        assertNull(RoutineFinder.suggest(today, wed.toInstant().toEpochMilli(), zone))
        assertNull(RoutineFinder.suggest(log, wed.plusDays(3).toInstant().toEpochMilli(), zone))
        // two days is not a routine
        assertNull(RoutineFinder.suggest(log.take(2), wed.toInstant().toEpochMilli(), zone))
    }

    @Test fun theNavigationLogKeepsTheNewest() {
        val f = tmp.newFile("nav.tsv")
        val l = FileNavLog(f)
        repeat(FileNavLog.MAX + 5) { l.add(NavStart(it.toLong(), "place\t$it", "Place $it")) }
        val back = FileNavLog(f).all()
        assertEquals(FileNavLog.MAX, back.size)
        assertEquals("place ${FileNavLog.MAX + 4}", back.last().destination)
    }
}
