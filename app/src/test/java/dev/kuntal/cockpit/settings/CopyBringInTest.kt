package dev.kuntal.cockpit.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.FileServiceLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.ServiceRecord
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.FreshMeg
import dev.kuntal.cockpit.ui.screens.CopyState
import dev.kuntal.cockpit.ui.screens.readCopy
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService

/** "Added 400 trips" is what the driver switches the ignition off on: by then it is in the files. And one copy is brought in at a time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CopyBringInTest : DailyBase() {
    @Before fun herOwnFiles() = FreshMeg.reset()             // she keeps the Application, and the files, of the test before

    private fun trip(id: Long) = TripRecord(id, id * HOUR, id * HOUR + 600_000, 12.5, 30.0, 80.0, null, 1.1, emptyList(), emptyList())
    private fun ok(sections: Map<String, List<String>>): CopyFormat.Read.Ok {
        val text = CopyFormat.write("the old phone", sections)
        return CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok
    }

    private fun everything(n: Int, tag: String = "a") = ok(mapOf(
        "trips" to (1L..n).map { FileTripStore.encode(trip(it)) },
        "fuel" to (1L..n).map { FileFuelLog.encode(FuelFill(it, it * HOUR, 20.0)) },
        "service" to listOf(FileServiceLog.encode(ServiceRecord("oil", 1_000))),
        "notes" to (1..20).map { "$it\t${it * HOUR}\tshelf$tag$it holds box$tag$it" },
        "navigations" to (1..20).map { "${it * HOUR}\tplace $tag$it\tPlace $tag$it" },
    ))

    @Test fun whatIsSaidToBeAddedIsInTheFiles() {
        val added = CockpitCopyIo.bringIn(app, everything(400))
        assertTrue(added.onDisk)
        fun file(name: String) = File(app.filesDir, name)
        // as a start right after a power cut would read them
        assertEquals(added.trips to 400, 400 to FileTripStore(file("trips.tsv")).all().size)
        assertEquals(added.fills to 400, 400 to FileFuelLog(file("fuel.tsv")).all().size)
        assertEquals(1, FileServiceLog(file("service.tsv")).all().size)
        assertEquals(added.notes to 20, 20 to FileMemoStore(file("meg-notes.tsv")).all().size)
        assertEquals(added.navs to 20, 20 to FileNavLog(file("meg-navigations.tsv")).all().size)
    }

    @Test fun twoAtOnceLoseNothing() {
        repeat(ROUNDS) { round ->
            Meg.get(app).memos.let { m -> m.delete(m.all().map { it.id }.toSet()) }
            Meg.get(app).navLog.clear()
            val copy = everything(200, tag = "r$round")
            val go = CountDownLatch(1)
            val both = List(2) { Thread { go.await(); CockpitCopyIo.bringIn(app, copy) }.apply { start() } }
            go.countDown(); both.forEach { it.join() }
            assertEquals("round $round: notes", 20, Meg.get(app).memos.all().size)
            assertEquals("round $round: navigations", 20, Meg.get(app).navLog.all().size)
        }
    }

    /** Runs [block] while the trips' writer is stuck, as on a disk that hangs. */
    private fun stuck(block: (free: () -> Unit) -> Unit) {
        val writer = CockpitCore::class.java.getDeclaredField("writer").apply { isAccessible = true }.get(CockpitCore.get(app)) as ExecutorService
        val busy = CountDownLatch(1)
        writer.execute { busy.await() }
        try { block { busy.countDown() } } finally { busy.countDown() }
    }

    @Test fun aDiskThatHangsIsNotWaitedForForever() = stuck {
        val added = CockpitCopyIo.bringIn(app, everything(3), waitMs = 50)
        assertEquals(3, added.trips)
        assertFalse(added.onDisk)
    }

    @Test fun addGoesAwayWithTheFirstTapAndSaysItIsAtWork() {
        val copy = File(app.cacheDir, "cockpit-copy.txt")
        copy.writeText(CopyFormat.write("the old phone", everything(3).sections))
        val d = drive("Settings").also { it.tap("About"); it.settle(500) }
        d.tap("Open")
        val pick = checkNotNull(shadowOf(d.m.activity).nextStartedActivityForResult) { "the file picker" }
        shadowOf(d.m.activity).receiveResult(pick.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(copy)))
        assertTrue("${d.texts()}", d.waitReal(5_000) { d.has("Add") })
        stuck { free ->
            d.tap("Add")
            assertTrue("${d.texts()}", d.waitReal(2_000) { d.has("Bringing it in\u2026") })
            assertFalse("no second tap", d.has("Add"))
            free()
            assertTrue("${d.texts()}", d.waitReal(5_000) { d.texts().any { it.startsWith("Added 3 trips") } })
        }
    }

    @Test fun aFileTooBigForThisUnitsMemoryIsRefusedNotACrash() {
        fun read(name: String, stream: InputStream): String {
            val uri = Uri.parse("content://files/$name")
            shadowOf(app.contentResolver).registerInputStream(uri, stream)
            return (readCopy(app, uri) as CopyState.Said).line
        }
        assertEquals("Not taken: it is not a Cockpit copy", read("film", "ftypisom and so on".byteInputStream()))
        val huge = object : InputStream() {
            private val head = "cockpit-copy ".byteInputStream()
            override fun read(): Int = head.read().takeIf { it >= 0 } ?: throw OutOfMemoryError("no room")
            override fun read(b: ByteArray, off: Int, len: Int): Int = head.read(b, off, len).takeIf { it >= 0 } ?: throw OutOfMemoryError("no room")
        }
        assertEquals("Not taken: it is too big for this unit", read("huge", huge))
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val ROUNDS = 15
    }
}
