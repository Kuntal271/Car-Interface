package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Memory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Hostile text, clocks and threads against Meg's notes and navigation log: what was kept must read back the same after a restart. */
class MegMemoryHostileTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aCarriageReturnInANoteDoesNotSplitIt() {
        val f = tmp.newFile("notes.tsv")
        FileMemoStore(f).add("locker code\r42 and 7", 1_000)
        assertEquals(listOf("locker code 42 and 7"), FileMemoStore(f).all().map { it.text })
    }

    @Test fun controlCharactersInANoteAreSpaces() {
        val f = tmp.newFile("notes.tsv")
        val s = FileMemoStore(f)
        s.add("a\u0000b\u000Bc\u000Cd", 1_000)
        assertEquals(s.all(), FileMemoStore(f).all())
    }

    @Test fun unicodeAndHugeNotesSurviveARestart() {
        val f = tmp.newFile("notes.tsv")
        val s = FileMemoStore(f)
        s.add("गाड़ी बी2 पर खड़ी है 🚗", 1_000)
        s.add("x".repeat(100_000) + " long", 2_000)
        assertEquals(s.all(), FileMemoStore(f).all())
    }

    @Test fun aNoteSaidWithA1970ClockIsNotDroppedAtTheCap() {
        // a unit that boots before its clock is set says the note is from 1970; sorted by that time it was the oldest of a full list
        // and was dropped the moment it was added
        val s = FileMemoStore(tmp.newFile("notes.tsv"))
        repeat(Memory.MAX) { s.add("note number $it unique${it}word", 1_765_000_000_000L + it) }
        s.add("the spare key is in the glovebox", 5_000)
        assertTrue(s.all().any { it.text == "the spare key is in the glovebox" })
        assertEquals(Memory.MAX, s.all().size)
        assertEquals("the spare key is in the glovebox", s.all().first().text)
    }

    @Test fun manyThreadsAddingKeepEveryNoteWithUniqueIds() {
        val f = tmp.newFile("notes.tsv")
        val s = FileMemoStore(f)
        val pool = Executors.newFixedThreadPool(8)
        val go = CountDownLatch(1)
        repeat(40) { i -> pool.execute { go.await(); s.add("thread note $i word$i", 1_000) } }
        go.countDown(); pool.shutdown(); assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        assertEquals(40, s.all().size)
        assertEquals(40, s.all().map { it.id }.toSet().size)
        assertEquals(s.all().toSet(), FileMemoStore(f).all().toSet())
    }

    @Test fun aNewlineInADestinationDoesNotCorruptTheLog() {
        val f = tmp.newFile("nav.tsv")
        val log = FileNavLog(f)
        log.add(NavStart(1_000, "the office\nfloor 3", "Office\r\nHQ"))
        log.add(NavStart(2_000, "gym", "Gym"))
        assertEquals(log.all(), FileNavLog(f).all())
        assertEquals(2, FileNavLog(f).all().size)
    }

    @Test fun whatTheLogHoldsIsWhatItReadsBack() {
        val f = tmp.newFile("nav.tsv")
        val log = FileNavLog(f)
        log.add(NavStart(1_000, "  office  ", " Office "))
        log.add(NavStart(2_000, "मंदिर 🛕", ""))
        assertEquals(log.all(), FileNavLog(f).all())
    }

    @Test fun aSpacedDestinationIsTheSamePlace() {
        assertEquals(RoutineFinder.key("office"), RoutineFinder.key("  The Office "))
    }

    @Test fun anEmptyOrFutureLogSuggestsNothing() {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        val now = 1_765_000_000_000L
        assertEquals(null, RoutineFinder.suggest(emptyList(), now, zone))
        val future = (1..10).map { NavStart(now + it * 86_400_000L, "office", "Office") }
        assertEquals(null, RoutineFinder.suggest(future, now, zone))
    }
}
