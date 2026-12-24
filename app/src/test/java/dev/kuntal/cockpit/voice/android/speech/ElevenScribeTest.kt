package dev.kuntal.cockpit.voice.android.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.core.speech.SpeechWav
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** The request as it goes out and the service's answers as they came, recorded, through a real connection to a server in the test. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ElevenScribeTest {
    @Volatile private var handler: (Socket) -> Unit = {}
    @Volatile private var head = ""
    @Volatile private var body = ""
    private val server = ServerSocket(0)
    private val scribe = ElevenScribe("test-key", "http://127.0.0.1:${server.localPort}/v1/speech-to-text")
    private val wav = SpeechWav.of(ShortArray(1_600))

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s -> thread(isDaemon = true) { runCatching { s.use { serve(it) } } } }
        }
    }

    /** One request read whole, then whatever the test answers; the connection closes after it. */
    private fun serve(s: Socket) {
        val input = s.getInputStream()
        head = readHead(input)
        val length = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
        val bytes = ByteArray(length)
        var at = 0
        while (at < length) { val n = input.read(bytes, at, length - at); if (n < 0) return; at += n }
        body = bytes.toString(Charsets.ISO_8859_1)
        handler(s)
    }

    private fun readHead(input: InputStream): String {
        val b = StringBuilder()
        while (!b.endsWith("\r\n\r\n")) { val c = input.read(); if (c < 0) break; b.append(c.toChar()) }
        return b.toString()
    }

    @After fun tearDown() { server.close() }

    private fun send(s: Socket, code: Int, length: Int, bytes: ByteArray) {
        s.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
    }
    private fun answer(code: Int, text: String) { handler = { s -> text.toByteArray().let { send(s, code, it.size, it) } } }
    private fun recorded(name: String) = javaClass.getResource("/voice/speech/$name.json")!!.readText()

    @Test fun readsTheServicesAnswers() {
        answer(200, recorded("two-scripts"))
        val t = scribe.write(wav, emptyList(), first = true)
        assertEquals("Volume थोड़ा कम करो।", t.text)
        assertTrue("the last word ends inside the clip: ${t.lastWordMs}", t.lastWordMs in 500..4_000)
        answer(200, recorded("no-words"))
        assertEquals(Transcript("", 0), scribe.write(wav, emptyList(), first = false))
    }

    @Test fun sendsTheSpeechTheHintsAndTheKeyAsAHeaderOnly() {
        answer(200, recorded("english"))
        scribe.write(wav, listOf("Silk Board", "Kesariya"), first = true)
        assertTrue(head, "xi-api-key: test-key" in head)
        assertTrue("name=\"model_id\"\r\n\r\nscribe_v3\r\n" in body)
        assertEquals(2, Regex("name=\"keyterms\"").findAll(body).count())
        assertTrue("Silk Board" in body && "RIFF" in body && "WAVEfmt" in body)
        assertTrue("test-key" !in body)
    }

    @Test fun aRefusedKeyIsToldFromABadMoment() {
        listOf(401, 403).forEach { answer(it, "{}"); assertThrows("$it", KeyRefused::class.java) { scribe.write(wav, emptyList(), true) } }
        listOf(429, 500, 503).forEach {
            answer(it, "{}")
            val e = assertThrows("$it", IOException::class.java) { scribe.write(wav, emptyList(), true) }
            assertTrue("$it", e !is KeyRefused)
        }
    }

    /** As ElevenLabs answered on 24 December: a 401 like a bad key's, and only the body says that the credits are gone. */
    @Test fun usedUpCreditsAreNoBadKey() {
        listOf(401 to QUOTA, 402 to "").forEach { (code, text) ->
            answer(code, text)
            assertThrows("$code", OutOfCredit::class.java) { scribe.write(wav, emptyList(), true) }
        }
    }

    @Test fun anAnswerThatIsNoTranscriptIsAFailedRequest() {
        listOf("<html>Sign in to this Wi-Fi</html>", "", "[]", "{}", "{\"text\":").forEach {
            answer(200, it)
            assertThrows(it, IOException::class.java) { scribe.write(wav, emptyList(), true) }
        }
    }

    @Test fun aDroppedConnectionIsAFailedRequest() {
        handler = { s -> send(s, 200, 5_000, "{\"text\":\"Navi".toByteArray()) }
        assertThrows(IOException::class.java) { scribe.write(wav, emptyList(), true) }
    }

    @Test fun aServiceTooSlowForTheFirstAnswerIsGivenUp() {
        handler = { Thread.sleep(6_000) }
        val t0 = System.nanoTime()
        assertThrows(IOException::class.java) { scribe.write(wav, emptyList(), first = true) }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 4_500)
    }

    @Test fun saysWithinAMomentWhetherTheServiceIsThere() {
        assertTrue(scribe.reachable())
        val t0 = System.nanoTime()
        assertTrue(!ElevenScribe("k", "http://127.0.0.1:1/").reachable())                // nothing listens there
        assertTrue(!ElevenScribe("k", "http://no-such-host.invalid/").reachable())
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 2 * Scribe.REACH_MS + 400)
    }

    @Test fun cancelEndsARequestInFlight() {
        handler = { Thread.sleep(6_000) }
        Thread { Thread.sleep(300); scribe.cancel() }.start()
        val t0 = System.nanoTime()
        assertThrows(IOException::class.java) { scribe.write(wav, emptyList(), first = false) }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 2_500)
    }

    companion object {
        const val QUOTA = """{"detail":{"type":"invalid_request","code":"quota_exceeded","message":"You have 0 credits remaining","status":"quota_exceeded"}}"""
    }
}
