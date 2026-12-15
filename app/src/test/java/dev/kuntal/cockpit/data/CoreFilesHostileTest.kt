package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.io.Writer

/** TextFiles and SessionRecorder against a hostile disk: directories where files should be, failing writers, absurd names. */
class CoreFilesHostileTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aFailedWriteLeavesNoTemporaryFileBehind() {
        val target = tmp.newFolder("notes.tsv")            // a directory where the file should be
        assertFalse(TextFiles.write(target, "a\n"))
        assertFalse(java.io.File(target.path + ".tmp").exists())
    }

    @Test fun aTemporaryFileLeftByACrashIsReplaced() {
        val f = java.io.File(tmp.root, "x.tsv")
        java.io.File(f.path + ".tmp").writeText("half a record")
        assertTrue(TextFiles.write(f, "whole\n"))
        assertEquals(listOf("whole", ""), TextFiles.lines(f))
        assertFalse(java.io.File(f.path + ".tmp").exists())
    }

    @Test fun bomAndCrlfAreRead() {
        val f = tmp.newFile("x.tsv"); f.writeText("﻿1\t2\r\n3\t4 \r\n")
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4")), TextFiles.lines(f).filter { it.isNotEmpty() }.map(TextFiles::cells))
    }

    @Test fun aWriterThatFailsOnTheHeaderIsClosed() {
        var closed = false
        val bad = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = throw IOException("disk full")
            override fun flush() = Unit
            override fun close() { closed = true }
        }
        val r = SessionRecorder(tmp.root, writerFor = { bad })
        r.accept(VehicleSample(1)) { "session-1.csv" }
        assertFalse(r.recording)
        assertTrue("the half-open file was leaked", closed)
    }

    @Test fun aFileWhereTheFolderShouldBeOrAHugeNameStopsQuietly() {
        val r = SessionRecorder(tmp.newFile("sessions"))
        r.accept(VehicleSample(1)) { "session-1.csv" }
        assertFalse(r.recording); assertEquals(emptyList<java.io.File>(), r.files())
        val r2 = SessionRecorder(tmp.newFolder("s2"))
        r2.accept(VehicleSample(1)) { "x".repeat(1_000) + ".csv" }
        assertFalse(r2.recording)
        r2.stop(); r2.accept(VehicleSample(2)) { "ok.csv" }
        assertTrue(r2.recording)
    }

    @Test fun absurdClocksStillNameAFile() {
        assertEquals("session-noclock.csv", SessionRecorder.nameFor(Long.MIN_VALUE))
        assertEquals("session-noclock.csv", SessionRecorder.nameFor(0))
        assertTrue(SessionRecorder.nameFor(Long.MAX_VALUE).endsWith(".csv"))
    }

    @Test fun filesOfAMissingFolderIsEmpty() {
        assertEquals(emptyList<java.io.File>(), SessionRecorder(java.io.File(tmp.root, "nope")).files())
    }
}
