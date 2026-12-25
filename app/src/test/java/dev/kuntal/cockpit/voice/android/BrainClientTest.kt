package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.CloudCredit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler

/** Her chat's requests on a line that fails, against a stand-in for the server: nothing here reaches the network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BrainClientTest {
    /** One answer of the server: [status] and [text], or [fails] before any status; [breaks] ends the body with that error. */
    private class Answer(val status: Int = 200, val text: String = "", val fails: IOException? = null, val breaks: IOException? = null)

    private class Line(u: URL, val a: Answer) : HttpURLConnection(u) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getOutputStream() = ByteArrayOutputStream()
        override fun getResponseCode(): Int { a.fails?.let { throw it }; return a.status }
        override fun getErrorStream(): InputStream? = if (a.status == HTTP_OK) null else ByteArrayInputStream(a.text.toByteArray())
        override fun getInputStream(): InputStream = object : InputStream() {
            private val body = ByteArrayInputStream(a.text.toByteArray())
            override fun read(): Int = body.read().also { if (it < 0) a.breaks?.let { e -> throw e } }
            override fun read(b: ByteArray, off: Int, len: Int): Int = body.read(b, off, len).also { if (it < 0) a.breaks?.let { e -> throw e } }
        }
    }

    private var tries = 0
    private var clock = 1_000_000L
    private var next: () -> Answer = { Answer() }
    private val url = URL(null, "https://chat.test/", object : URLStreamHandler() {
        override fun openConnection(u: URL): URLConnection { tries++; return Line(u, next()) }
    })
    private val brain = BrainClient(key = { "test" }, url = url, now = { clock })

    private fun ask() = brain.ask(BrainFacts(time = "Monday"), "tell me a story", 0L) {}

    private val whole = """{"choices":[{"message":{"content":"Once upon a time."}}]}"""
    private val streamed = "data: {\"choices\":[{\"delta\":{\"content\":\"Once upon a time.\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"

    @Test fun aDeadLineIsTriedOnceAndThenLeftAloneForAWhile() {
        for (e in listOf(ConnectException("refused"), SocketTimeoutException("silent"))) {
            tries = 0
            next = { Answer(fails = e) }
            assertEquals(BrainAnswer.Unreachable, ask())
            assertEquals("$e: asked once, not twice", 1, tries)
            clock += BrainClient.REST_MS - 1
            assertEquals(BrainAnswer.Unreachable, ask())
            assertEquals("$e: resting, no wait at all", 1, tries)
            clock += 1
            next = { Answer(text = streamed) }
            assertTrue("$e: back by itself", ask() is BrainAnswer.Said)
            assertTrue("and it stays", ask() is BrainAnswer.Said)
        }
    }

    @Test fun anAnswerThatBreaksOffIsAskedForOnceMoreAndNothingRests() {
        next = { if (tries == 1) Answer(breaks = IOException("reset")) else Answer(text = whole) }
        assertTrue(ask() is BrainAnswer.Said)
        assertEquals(2, tries)
        next = { if (tries == 3) Answer(status = 502) else Answer(text = whole) }
        assertTrue("the service stumbled", ask() is BrainAnswer.Said)
        assertEquals(4, tries)
    }

    @Test fun anAnswerThatBeganAndWentSilentIsNotWaitedForTwice() {
        next = { Answer(breaks = SocketTimeoutException("silent")) }
        assertEquals(BrainAnswer.Unreachable, ask())
        assertEquals(1, tries)
    }

    @Test fun anEmptyAccountIsNotABrokenKey() {
        val limit = """{"error":{"message":"Key limit exceeded (total limit)","code":403}}"""
        for ((status, body, said) in listOf(
            Triple(402, "", BrainAnswer.NoCredit), Triple(403, limit, BrainAnswer.NoCredit),
            Triple(403, "forbidden", BrainAnswer.KeyRefused), Triple(401, "no such key", BrainAnswer.KeyRefused),
        )) {
            CloudCredit.back()
            next = { Answer(status = status, text = body) }
            assertEquals("$status $body", said, ask())
            assertEquals("her voice hears of it too", said == BrainAnswer.NoCredit, CloudCredit.resting(clock, CloudCredit.VOICE_REST_MS))
        }
        assertEquals("never asked twice", 4, tries)
        CloudCredit.back()
    }

    /** The turn's 20 s ran out before the request itself failed: as dead a line as one that did fail. */
    @Test fun aTurnOutOfTimeWithNothingHeardLetsTheLineRest() {
        next = { brain.gaveUp(); Answer(fails = IOException("closed")) }
        assertEquals(BrainAnswer.Unreachable, ask())
        next = { Answer(text = streamed) }
        assertEquals("at once, with no request", BrainAnswer.Unreachable, ask())
        assertEquals(1, tries)
        clock += BrainClient.REST_MS
        assertTrue(ask() is BrainAnswer.Said)
    }

    @Test fun aTurnOutOfTimeOnALineThatAnsweredLeavesNoRest() {
        next = { Answer(text = streamed) }
        assertTrue(ask() is BrainAnswer.Said)
        brain.gaveUp()                                             // the second round, or nothing at all, was out
        assertTrue(ask() is BrainAnswer.Said)
        val heard = brain.ask(BrainFacts(time = "Monday"), "tell me a story", 0L) { brain.gaveUp() }
        assertTrue("$heard", heard is BrainAnswer.Said)
        assertTrue("a sentence had come: alive", ask() is BrainAnswer.Said)
        assertEquals(4, tries)
    }

    @Test fun aTurnCutOffByTheDriverLeavesNoRest() {
        next = { brain.cancel(); Answer(fails = IOException("closed")) }
        assertEquals(BrainAnswer.Unreachable, ask())
        next = { Answer(text = streamed) }
        assertTrue(ask() is BrainAnswer.Said)
        assertEquals(2, tries)
    }
}
