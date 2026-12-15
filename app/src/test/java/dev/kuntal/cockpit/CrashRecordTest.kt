package dev.kuntal.cockpit

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A crash is recorded and still reaches the handler before it (the app stops); the next start is told once. */
class CrashRecordTest {
    @get:Rule val tmp = TemporaryFolder()
    private var saved: Thread.UncaughtExceptionHandler? = null

    @Before fun keep() { saved = Thread.getDefaultUncaughtExceptionHandler() }
    @After fun restore() { Thread.setDefaultUncaughtExceptionHandler(saved) }

    @Test fun aCrashIsWrittenAndStillHandedOnSoTheAppStops() {
        val handedOn = mutableListOf<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> handedOn += e }
        val file = File(tmp.root, CrashRecord.FILE)
        CrashRecord.install(file)
        val boom = IllegalStateException("speed was NaN", ArithmeticException("root cause"))
        val t = Thread { throw boom }.apply { name = "trips-io" }
        t.start(); t.join()

        assertEquals("the crash is not swallowed", listOf<Throwable>(boom), handedOn)
        val text = file.readText()
        assertTrue(text, "thread trips-io" in text)
        assertTrue(text, "speed was NaN" in text && "root cause" in text)
    }

    @Test fun installingTwiceDoesNotChainTwoRecorders() {
        var calls = 0
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> calls++ }
        val file = File(tmp.root, CrashRecord.FILE)
        CrashRecord.install(file)
        val first = Thread.getDefaultUncaughtExceptionHandler()
        CrashRecord.install(file)
        assertSame(first, Thread.getDefaultUncaughtExceptionHandler())
        first!!.uncaughtException(Thread.currentThread(), RuntimeException("x"))
        assertEquals("the previous handler ran once", 1, calls)
    }

    @Test fun anUnwritableFolderNeverReplacesTheRealCrash() {
        val handedOn = mutableListOf<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> handedOn += e }
        val dirInsteadOfFile = File(tmp.root, CrashRecord.FILE).apply { mkdirs() }       // writeText fails on a directory
        CrashRecord.install(dirInsteadOfFile)
        val boom = OutOfMemoryError("real")
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), boom)
        assertEquals(listOf<Throwable>(boom), handedOn)
    }

    @Test fun theNextStartIsToldOnceAndTheRecordIsKept() {
        File(tmp.root, CrashRecord.FILE).writeText("time 1\nthread main\nboom")
        assertTrue(CrashRecord.takeEarlier(tmp.root))
        assertFalse("only once", CrashRecord.takeEarlier(tmp.root))
        assertEquals("kept for adb pull", "time 1\nthread main\nboom", File(tmp.root, CrashRecord.SEEN).readText())
        File(tmp.root, CrashRecord.FILE).writeText("second")
        assertTrue("a second crash is told too", CrashRecord.takeEarlier(tmp.root))
        assertEquals("second", File(tmp.root, CrashRecord.SEEN).readText())
    }

    @Test fun aHugeTraceIsBounded() {
        fun deep(n: Int): Throwable = if (n == 0) StackOverflowError("deep") else RuntimeException("level $n", deep(n - 1))
        val text = CrashRecord.text("main", deep(2_000), 0)
        assertTrue("${text.length} chars", text.length <= 32_000)
        assertFalse(CrashRecord.takeEarlier(tmp.root))
    }

    @Test fun aCrashThatCannotEvenBeDescribedIsStillHandedOn() {
        val handedOn = mutableListOf<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> handedOn += e }
        CrashRecord.install(File(tmp.root, CrashRecord.FILE))
        val nasty = object : RuntimeException() { override fun toString(): String = throw IllegalStateException("toString blew up") }
        runCatching { Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), nasty) }
        assertEquals("the app still stops rather than freezes", listOf<Throwable>(nasty), handedOn)
    }
}
