package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.speech.BestEars
import dev.kuntal.cockpit.voice.android.speech.CloudEars
import dev.kuntal.cockpit.voice.android.speech.KeyRefused
import dev.kuntal.cockpit.voice.android.speech.Mic
import dev.kuntal.cockpit.voice.android.speech.MicBaton
import dev.kuntal.cockpit.voice.android.speech.OpenMic
import dev.kuntal.cockpit.voice.android.speech.Scribe
import dev.kuntal.cockpit.voice.android.speech.Transcript
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Meg's online ears under a service that answers, refuses the key, drops the line in the middle of a sentence or says nonsense, a
 * microphone that is taken away, and a driver who barges in: many listens per seed, no network, no paid call. Whatever happens, a
 * listen that was not stopped ends exactly once, one that was stopped says nothing more, the phone's recogniser never starts while the
 * cloud still holds the microphone, and nothing is left open or running.
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*EarsStormTest*' -Pmonkey=600 -PmonkeySeed=7      (listens, seed)
 */
class EarsStormTest {
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: LISTENS
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L

    private class StormMic(private val lostAfter: Int) : Mic {
        @Volatile var closed = false
        private var reads = 0
        override fun read(buf: ShortArray): Int {
            if (closed || reads++ >= lostAfter) return 0
            Thread.sleep(1)
            return if (closed) 0 else buf.size
        }
        override fun close() { closed = true }
    }

    private class StormScribe(seed: Long, private val words: List<String>) : Scribe {
        private val rnd = Random(seed)
        private var said = 0
        @Volatile private var cancelled = false
        override fun reachable() = rnd.nextInt(8) != 0
        override fun write(wav: ByteArray, hints: List<String>, first: Boolean): Transcript {
            cancelled = false
            repeat(rnd.nextInt(6)) { if (cancelled) throw IOException("cancelled"); Thread.sleep(1) }
            when (rnd.nextInt(14)) {
                0 -> throw KeyRefused("http 401")
                1, 2 -> throw IOException("reset")
                3 -> throw IllegalStateException("not json")
                4 -> return Transcript("", 0)
            }
            said = minOf(words.size, said + rnd.nextInt(3))
            val ms = (wav.size - WAV_HEAD) / SAMPLES_BYTES_PER_MS
            return Transcript(words.take(said).joinToString(" "), if (said == words.size) minOf(ms, words.size * WORD_MS) else ms)
        }
        override fun cancel() { cancelled = true }
    }

    private class Phone(private val micOpen: () -> Boolean) : Ears {
        val trouble = CopyOnWriteArrayList<String>()
        override val available = true
        override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
            if (micOpen()) trouble += "the phone listens while the cloud's microphone is open"
            onFinal("phone")
        }
        override fun stop() = Unit
    }

    @Test fun everyListenEndsOnceAndNothingIsLeftOpen() {
        val rnd = Random(seed)
        val main = LinkedBlockingQueue<Runnable>()
        val mics = CopyOnWriteArrayList<StormMic>()
        val ends = HashMap<Int, MutableList<String>>()
        val stopped = HashSet<Int>()
        val wrong = mutableListOf<String>()
        val phone = Phone { mics.any { !it.closed } }
        var clock = 0L
        fun newMic() = if (rnd.nextInt(12) == 0) null else StormMic(if (rnd.nextInt(5) == 0) rnd.nextInt(40) else Int.MAX_VALUE).also { mics += it }
        // one pair of ears for the whole storm, as on the unit; the script of the service changes with each listen
        var script: Scribe = StormScribe(seed, listOf("next", "song"))
        val scribe = object : Scribe {
            override fun write(wav: ByteArray, hints: List<String>, first: Boolean) = script.write(wav, hints, first)
            override fun cancel() = script.cancel()
            override fun reachable() = script.reachable()
        }
        val cloud = CloudEars(scribe, MicBaton::take, { newMic()?.let { OpenMic(it) } }, { main.put(it) })
        val ears = BestEars(phone, cloud, { resting ->
            HearingNow.of(chosen = true, key = true, refused = HearingStatus.refused.value, internet = true, left = true, resting = resting)
        }, now = { clock })
        for (i in 0 until n) {
            clock += rnd.nextLong(700_000)
            script = StormScribe(seed * n + i, SENTENCES.random(rnd).split(' '))
            if (rnd.nextInt(3) == 0) newMic()?.let { MicBaton.offer(OpenMic(it, ShortArray(rnd.nextInt(30_000)))) }
            ends[i] = mutableListOf()
            fun end(what: String) { ends.getValue(i) += what; if (i in stopped) wrong += "listen $i said \"$what\" after it was stopped" }
            ears.listen({ if (i in stopped) wrong += "listen $i showed words after it was stopped" }, { end("done $it") }, { end("error $it") })
            val bargeAt = if (rnd.nextInt(4) == 0) rnd.nextInt(30) else Int.MAX_VALUE
            var turns = 0
            while (ends.getValue(i).isEmpty() && turns++ < bargeAt) main.poll(PATIENCE_S, TimeUnit.SECONDS)?.run() ?: break
            if (turns > bargeAt) { stopped += i; if (rnd.nextBoolean()) ears.stop() }          // else the next listen itself barges in
            else if (ends.getValue(i).isEmpty()) wrong += "listen $i never ended"
        }
        stopped += n - 1
        ears.stop(); MicBaton.drop()
        while (true) main.poll(SETTLE_MS, TimeUnit.MILLISECONDS)?.run() ?: break
        ends.forEach { (i, e) -> if (e.size > 1) wrong += "listen $i ended ${e.size} times: $e" }
        assertEquals("seed $seed", emptyList<String>(), (wrong + phone.trouble).distinct().take(SHOWN))
        assertTrue("seed $seed: ${mics.count { !it.closed }} of ${mics.size} microphones left open", mics.all { it.closed })
        val left = Thread.getAllStackTraces().keys.filter { it.name.startsWith("meg-ears") && it.isAlive }
        assertTrue("seed $seed: still running $left", left.isEmpty())
    }

    private companion object {
        const val LISTENS = 60
        const val WAV_HEAD = 58
        const val SAMPLES_BYTES_PER_MS = 32
        const val WORD_MS = 350
        const val PATIENCE_S = 8L
        const val SETTLE_MS = 300L
        const val SHOWN = 6
        val SENTENCES = listOf("next song", "navigate to MG Road metro station", "tell Rahul I am late", "volume twelve", "play", "kya haal hai", "don't delete my last trip")
    }
}
