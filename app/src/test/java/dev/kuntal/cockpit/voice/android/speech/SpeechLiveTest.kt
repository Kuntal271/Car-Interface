package dev.kuntal.cockpit.voice.android.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.core.speech.SpeechHints
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The real ears against the real service, at the pace of speech: recordings of the speech bench played as if they were spoken now.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*SpeechLiveTest*' -PmegBench=<dir> --rerun
 *
 * The directory holds `live.txt`: one 16 kHz PCM file per line, a tab, and where in it the speech ends (ms). Writes `live.tsv`: file,
 * ms from the end of the speech to the final words, how it ended, the partials. Costs money; skipped without -PmegBench. From a
 * container whose proxy injects the keys, the key sent is a placeholder.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class SpeechLiveTest {
    private class PacedMic(file: File) : Mic {
        private val data = file.readBytes()
        private val start = System.nanoTime()
        private var at = 0
        @Volatile private var closed = false
        override fun read(buf: ShortArray): Int {
            val due = start + (at + buf.size) * NANOS / RATE
            while (!closed && System.nanoTime() < due) Thread.sleep(5)
            if (closed || (at + buf.size) * 2 > data.size) return 0
            for (i in buf.indices) buf[i] = ((data[2 * (at + i) + 1].toInt() shl 8) or (data[2 * (at + i)].toInt() and 0xFF)).toShort()
            at += buf.size
            return buf.size
        }
        override fun close() { closed = true }
    }

    @Test fun live() {
        val dir = File(System.getProperty("megBench").orEmpty())
        assumeTrue("needs -PmegBench=<dir> with live.txt", File(dir, "live.txt").exists())
        val pool = Executors.newFixedThreadPool(AT_ONCE)
        val rows = File(dir, "live.txt").readLines().filter { it.isNotBlank() }.map { l -> pool.submit<String> { one(File(l.substringBefore('\t')), l.substringAfter('\t').toLong()) } }
        File(dir, "live.tsv").writeText(rows.joinToString("\n", postfix = "\n") { it.get() })
        pool.shutdown()
    }

    private fun one(file: File, endMs: Long): String {
        val over = CountDownLatch(1)
        val partials = mutableListOf<String>()
        var how = "never ended"
        val calls = EarCalls({ partials += it }, { how = "done\t$it"; over.countDown() }, { how = "nothing\t"; over.countDown() }, { how = "missed\t$it"; over.countDown() })
        val t0 = System.nanoTime()
        CloudEars(ElevenScribe("proxy-injected"), { null }, { OpenMic(PacedMic(file)) }, { it.run() }, { SpeechHints.ALL }).listen(calls)
        over.await(60, TimeUnit.SECONDS)
        val waited = (System.nanoTime() - t0) / 1_000_000 - endMs
        return "${file.path}\t$waited\t$how\t${partials.joinToString(" > ")}"
    }

    private companion object {
        const val NANOS = 1_000_000_000L
        const val RATE = 16_000
        const val AT_ONCE = 4
    }
}
