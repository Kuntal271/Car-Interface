package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.android.ModelFetch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The wake-word model's download ([ModelFetch], guard G-08): what a failure costs, and how long the next try then waits. */
class ModelFetchTest {
    @get:Rule val tmp = TemporaryFolder()
    private class Notes(override var failures: Int = 0, override var lastMs: Long = 0) : ModelFetch.Notes

    private val notes = Notes()
    private var now = 1_700_000_000_000L
    private var free = Long.MAX_VALUE
    private var bytes = 0L
    private var opened = 0
    private val root by lazy { tmp.newFolder("vosk") }
    private val cache by lazy { tmp.newFolder("cache") }

    /** [size] zeros, then the end, or the line dropping. */
    private fun zeros(size: Long, drops: Boolean = false) = object : InputStream() {
        var left = size
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) { if (drops) throw IOException("connection reset"); return -1 }
            return minOf(len.toLong(), left).toInt().also { left -= it; bytes += it }
        }
    }

    private fun fetch(from: () -> InputStream) = ModelFetch(root, cache, "model", "am/final.mdl", notes, { now }, { free }) { opened++; from() }
    private val big = 37L shl 20

    /** What the wake word does: looks every minute, and downloads when it may. */
    private fun day(f: ModelFetch) = repeat(24 * 60) { if (f.waitMs() == 0L) runCatching { f.fetch() }; now += 60_000 }

    @Test fun `a download that never becomes a model costs four downloads a day, not one a minute`() {
        day(fetch { zeros(big) })
        assertTrue("$opened downloads, ${bytes shr 20} MB", opened in 2..4)
        assertEquals("nothing left behind", 0, cache.list()!!.size)
    }

    @Test fun `a line that drops near the end is as costly`() {
        day(fetch { zeros(big, drops = true) })
        assertTrue("$opened downloads", opened in 2..4)
        assertEquals(0, cache.list()!!.size)
    }

    @Test fun `no network costs nothing and is not waited for`() {
        val f = fetch { throw IOException("no route to host") }
        repeat(5) { runCatching { f.fetch() } }
        assertEquals(0L, f.waitMs())
    }

    @Test fun `a full disk is noticed before anything is downloaded`() {
        free = 100L shl 20
        val f = fetch { zeros(big) }
        assertTrue(runCatching { f.fetch() }.isFailure)
        assertEquals(0, opened)
        assertEquals(0L, f.waitMs())
    }

    @Test fun `the wait survives a restart, and a clock that is not set yet`() {
        runCatching { fetch { zeros(big) }.fetch() }
        val again = fetch { zeros(big) }
        assertTrue(again.waitMs() > 0)
        now = 5_000                                           // 1970, before the unit has the time
        assertEquals(ModelFetch.WAITS_MS[0], again.waitMs())
    }

    @Test fun `asking for it, or a model that loads, starts afresh`() {
        val f = fetch { zeros(big) }
        runCatching { f.fetch() }
        f.forget()
        assertEquals(0L, f.waitMs())
        f.failed()                                            // it was there and did not load: the next try is a whole download
        assertTrue(f.waitMs() > 0)
    }

    @Test fun `a good archive is installed and nothing waits`() {
        val zip = tmp.newFile()
        ZipOutputStream(zip.outputStream()).use { z -> z.putNextEntry(ZipEntry("model/am/final.mdl")); z.write(ByteArray(10)); z.closeEntry() }
        val f = fetch { zip.inputStream() }
        f.fetch()
        assertTrue(File(root, "model/am/final.mdl").exists())
        assertEquals(0L, f.waitMs())
        assertFalse(File(cache, "model.zip").exists())
    }
}
