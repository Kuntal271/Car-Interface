package dev.kuntal.cockpit.voice.android.speech

import dev.kuntal.cockpit.voice.core.speech.SentenceEnd
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * One listen of the cloud ears with a scripted service and a microphone that hands out audio at once, so a sentence of seconds runs
 * in milliseconds. The answers are what the real service gave in the bench for the same moments of a sentence.
 */
class CloudEarsTest {
    /** Audio without end (or [limitMs] of it, after which it is lost), until closed. */
    private class FakeMic(private val limitMs: Int = Int.MAX_VALUE, private val frameMs: Long = 1) : Mic {
        @Volatile var closed = false
        private var given = 0
        override fun read(buf: ShortArray): Int {
            if (closed || given / 16 >= limitMs) return 0
            Thread.sleep(frameMs)                        // 80 ms of audio, by default in 1 ms
            given += buf.size
            return if (closed) 0 else buf.size
        }
        override fun close() { closed = true }
    }

    /** Answers one after another; the last one again and again. An IOException among them is thrown. */
    private class FakeScribe(private vararg val answers: Any) : Scribe {
        val sizes = CopyOnWriteArrayList<Int>()
        val firsts = CopyOnWriteArrayList<Boolean>()
        @Volatile var cancelled = false
        override fun write(wav: ByteArray, hints: List<String>, first: Boolean): Transcript {
            val a = answers[minOf(sizes.size, answers.lastIndex)]
            sizes += (wav.size - 58) / 16
            firsts += first
            return when (a) {
                is Exception -> throw a
                is CountDownLatch -> { a.await(5, TimeUnit.SECONDS); throw IOException("cancelled") }
                else -> a as Transcript
            }
        }
        override fun cancel() { cancelled = true }
    }

    private val main = LinkedBlockingQueue<Runnable>()
    private val partials = mutableListOf<String>()
    private val ends = mutableListOf<String>()
    private val calls = EarCalls({ partials += it }, { ends += "done: $it" }, { ends += "nothing" }, { ends += "missed: $it" })
    private var ears: CloudEars? = null

    private fun listen(scribe: Scribe, mic: Mic? = FakeMic(), before: Int = 0): CloudEars {
        val handed = if (before > 0) OpenMic(mic!!, ShortArray(before * 16)) else null
        return CloudEars(scribe, { handed }, { mic?.let { OpenMic(it) } }, { main.put(it) }).also { ears = it; it.listen(calls) }
    }

    /** Runs what was posted to the main thread, until the listen ended. */
    private fun untilOver() { while (ends.isEmpty()) main.poll(5, TimeUnit.SECONDS)?.run() ?: throw AssertionError("nothing came: $partials") }
    /** Whatever else is posted within a moment. */
    private fun settle() { while (true) main.poll(150, TimeUnit.MILLISECONDS)?.run() ?: return }

    @After fun tearDown() { ears?.stop() }

    @Test fun wordsShowAsTheyComeAndTheSentenceEndsByItself() {
        val mic = FakeMic()
        listen(FakeScribe(Transcript("Volume", 700), Transcript("Volume थोड़ा", 1_300), Transcript("Volume थोड़ा कम करो।", 1_900)), mic)
        untilOver()
        assertEquals(listOf("Volume", "Volume thoda", "Volume thoda kam karo."), partials)
        assertEquals(listOf("done: Volume thoda kam karo."), ends)
        assertTrue("the microphone is free for whoever is next", mic.closed)
    }

    /** What the wake word handed over is sent too, and the phrase in it is not shown or counted as words. */
    @Test fun theWordRightAfterTheWakePhraseIsNotLost() {
        val scribe = FakeScribe(Transcript("Hey Mac.", 900), Transcript("Hey Meg, volume 12.", 2_500))
        listen(scribe, before = 1_600)
        untilOver()
        assertTrue("the first request holds the audio from before", scribe.sizes.first() >= 1_600 + SentenceEnd.FIRST_MS)
        assertEquals(listOf("volume 12."), partials)
        assertEquals(listOf("done: volume 12."), ends)
    }

    /** A wake by mistake while people talk: one request, the phrase is not in its answer, and nothing more is sent. */
    @Test fun aFalseWakeSendsOneShortPieceAndNoMore() {
        listOf("so I told him we would come on Sunday", "", "और फिर उसने कहा कि").forEach { talk ->
            ends.clear()
            val mic = FakeMic(frameMs = 80)              // as fast as a real one: how much goes out is what is asked here
            val scribe = FakeScribe(Transcript(talk, 1_500))
            listen(scribe, mic, before = 2_000)
            untilOver()
            settle()
            assertEquals(talk, listOf("nothing"), ends)
            assertTrue("sent ${scribe.sizes}", scribe.sizes.size == 1 && scribe.sizes.single() <= 2_900)
            assertTrue(mic.closed && partials.isEmpty())
        }
    }

    /** A voice, then real quiet: the words the service already gave are the sentence, and it is not asked once more. Not so over noise. */
    @Test fun plainQuietEndsTheSentenceWithoutAskingAgain() {
        fun requests(after: Int): Int {
            ends.clear()
            val mic = object : Mic {
                @Volatile private var closed = false
                private var at = 0
                override fun read(buf: ShortArray): Int {
                    if (closed) return 0
                    Thread.sleep(2)
                    for (i in buf.indices) { buf[i] = (if (at / 16 < 1_000) 6_000 else after).let { if (at / 20 % 2 == 0) it else -it }.toShort(); at++ }
                    return buf.size
                }
                override fun close() { closed = true }
            }
            val scribe = FakeScribe(Transcript("Call Ananya", 760), Transcript("Call Ananya.", 1_000))
            listen(scribe, mic)
            untilOver()
            assertEquals(listOf("done: Call Ananya."), ends)
            return scribe.sizes.size
        }
        assertTrue("quiet needs fewer requests than noise", requests(after = 20) < requests(after = 5_000))
    }

    @Test fun nobodySpeakingEndsWithNothing() {
        listen(FakeScribe(Transcript("", 0)))
        untilOver()
        assertEquals(listOf("nothing"), ends)
        assertTrue(partials.isEmpty())
    }

    @Test fun oneLostAnswerCostsNothing() {
        listen(FakeScribe(Transcript("Navigate to", 760), IOException("reset"), Transcript("Navigate to Whitefield.", 1_900)))
        untilOver()
        assertEquals(listOf("done: Navigate to Whitefield."), ends)
    }

    @Test fun aDeadConnectionInMidSentenceGoesToThePhone() {
        val mic = FakeMic()
        listen(FakeScribe(Transcript("Navigate to", 760), SocketTimeoutException()), mic)
        untilOver()
        assertEquals(listOf("missed: Network"), ends)
        assertTrue(mic.closed)
    }

    /** The sentence had been said and followed by silence: it is not asked for again because the last answer was lost. */
    @Test fun aSentenceAlreadyFinishedIsUsedWhenTheConnectionDies() {
        listen(FakeScribe(Transcript("Call Ananya.", 300), SocketTimeoutException()))
        untilOver()
        assertEquals(listOf("done: Call Ananya."), ends)
    }

    @Test fun noFirstAnswerGoesToThePhoneAtOnce() {
        val scribe = FakeScribe(SocketTimeoutException())
        listen(scribe)
        untilOver()
        assertEquals(listOf("missed: Network"), ends)
        assertEquals("not tried twice while the driver waits", listOf(true), scribe.firsts.toList())
    }

    /** Not only network errors come out of a connection; on a bare thread any of them would take the launcher down. */
    @Test fun anUnexpectedFailureGoesToThePhoneToo() {
        listen(FakeScribe(SecurityException("no internet permission")))
        untilOver()
        assertEquals(listOf("missed: Network"), ends)
    }

    /** No way to the service: the phone listens at once, and not one request was made. */
    @Test fun anUnreachableServiceIsNotWaitedFor() {
        val asked = CopyOnWriteArrayList<Int>()
        listen(object : Scribe {
            override fun write(wav: ByteArray, hints: List<String>, first: Boolean) = Transcript("x", 1).also { asked += wav.size }
            override fun cancel() = Unit
            override fun reachable() = false
        })
        untilOver()
        assertEquals(listOf("missed: Network"), ends)
        assertTrue(asked.isEmpty())
    }

    @Test fun aRefusedKeyIsSaidSo() {
        listen(FakeScribe(KeyRefused("http 401")))
        untilOver()
        assertEquals(listOf("missed: KeyRefused"), ends)
    }

    @Test fun noMicrophoneIsSaidSo() {
        listen(FakeScribe(Transcript("", 0)), mic = null)
        untilOver()
        assertEquals(listOf("missed: NoMic"), ends)
    }

    @Test fun aMicrophoneLostInMidSentenceEndsTheListen() {
        listen(FakeScribe(Transcript("Navigate to", 760)), FakeMic(limitMs = 1_000))
        untilOver()
        assertEquals(listOf("missed: NoMic"), ends)
    }

    /** Cancel, a barge-in, a phone call: nothing is heard or sent after it, and nothing more is said to the caller. */
    @Test fun nothingComesAfterAStop() {
        val mic = FakeMic()
        val held = CountDownLatch(1)
        val scribe = FakeScribe(Transcript("Navigate", 760), held)
        val ears = listen(scribe, mic)
        while (scribe.sizes.size < 2) Thread.sleep(2)
        ears.stop()
        held.countDown()
        settle()
        assertTrue("$ends", ends.isEmpty())
        assertTrue(mic.closed && scribe.cancelled)
        val sent = scribe.sizes.size
        Thread.sleep(50)
        assertEquals(sent, scribe.sizes.size)
    }

    @Test fun aNewListenEndsTheOldOne() {
        val mics = CopyOnWriteArrayList<FakeMic>()
        val scribe = FakeScribe(Transcript("Navigate", 760), Transcript("next song", 1_300))
        val ears = CloudEars(scribe, { null }, { OpenMic(FakeMic().also { mics += it }) }, { main.put(it) }).also { ears = it }
        ears.listen(calls)
        while (scribe.sizes.isEmpty()) Thread.sleep(2)              // the first one is under way, its microphone open
        ears.listen(calls)
        assertTrue(mics.first().closed)
        untilOver()
        settle()
        assertEquals("one ending, the new listen's", listOf("done: next song"), ends)
    }

    @Test fun talkWithoutEndStopsAtTheLimit() {
        var n = 0
        val scribe = object : Scribe {
            override fun write(wav: ByteArray, hints: List<String>, first: Boolean) = Transcript("word ${n++} and", (wav.size - 58) / 16)
            override fun cancel() = Unit
        }
        listen(scribe)
        untilOver()
        assertTrue(ends.single().startsWith("done: word"))
        assertTrue("$n requests", n <= SentenceEnd.LONGEST_MS / SentenceEnd.STEP_MS + 1)
    }
}
