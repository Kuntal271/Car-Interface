package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** OpenRouter's server-sent events cut into data payloads ([SseLines]), whatever way the bytes arrive. */
class SseLinesTest {
    private val stream = ": OPENROUTER PROCESSING\n\n" +
        "data: {\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"[warmly] Let\"},\"finish_reason\":null}]}\n\n" +
        ": OPENROUTER PROCESSING\n\n" +
        "data: {\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"'s go.\"},\"finish_reason\":null}]}\n\n" +
        "data: {\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
        "data: [DONE]\n\n"

    private val payloads = listOf(
        "{\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"[warmly] Let\"},\"finish_reason\":null}]}",
        "{\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"'s go.\"},\"finish_reason\":null}]}",
        "{\"id\":\"x\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}",
        SseLines.DONE,
    )

    private fun all(chunks: List<String>): List<String> {
        val s = SseLines()
        return chunks.flatMap { s.feed(it) } + s.end()
    }

    private fun randomChunks(text: String, rnd: Random, max: Int): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val n = rnd.nextInt(1, max + 1).coerceAtMost(text.length - i)
            out += text.substring(i, i + n)
            i += n
        }
        return out
    }

    @Test
    fun `a whole stream at once gives each payload, comments skipped`() {
        assertEquals(payloads, all(listOf(stream)))
    }

    @Test
    fun `byte by byte gives the same payloads`() {
        assertEquals(payloads, all(stream.map { it.toString() }))
    }

    @Test
    fun `arbitrary chunk splits give the same payloads`() {
        val rnd = Random(7)
        repeat(200) { assertEquals(payloads, all(randomChunks(stream, rnd, 1 + it % 40))) }
    }

    @Test
    fun `payloads come out as soon as their blank line arrives`() {
        val s = SseLines()
        assertEquals(emptyList<String>(), s.feed("data: one"))
        assertEquals(emptyList<String>(), s.feed("\n"))
        assertEquals(listOf("one"), s.feed("\n"))
        assertEquals(emptyList<String>(), s.end())
    }

    @Test
    fun `CRLF line ends`() {
        val crlf = stream.replace("\n", "\r\n")
        assertEquals(payloads, all(listOf(crlf)))
        assertEquals(payloads, all(crlf.map { it.toString() }))
        // The \r and the \n of one line end in different chunks.
        assertEquals(listOf("a", "b"), all(listOf("data: a\r", "\n\r", "\ndata: b\r", "\n", "\r\n")))
    }

    @Test
    fun `comment lines and other fields are skipped`() {
        val text = ": OPENROUTER PROCESSING\n\nevent: message\nid: 42\nretry: 1000\ndata: hi\n: mid comment\n\n:\n\n"
        assertEquals(listOf("hi"), all(listOf(text)))
    }

    @Test
    fun `a comment alone makes no payload`() {
        assertEquals(emptyList<String>(), all(listOf(": OPENROUTER PROCESSING\n\n: OPENROUTER PROCESSING\n\n")))
    }

    @Test
    fun `several data lines are joined with newlines`() {
        assertEquals(listOf("first\nsecond\nthird"), all(listOf("data: first\ndata: second\ndata:third\n\n")))
        assertEquals(listOf("{\n\"a\": 1\n}"), all(listOf("data: {\r\ndata: \"a\": 1\r\ndata: }\r\n\r\n")))
    }

    @Test
    fun `DONE comes out like any payload`() {
        assertEquals(listOf("[DONE]"), all(listOf("data: [DONE]\n\n")))
        assertEquals("[DONE]", SseLines.DONE)
    }

    @Test
    fun `end flushes an event with no trailing blank line`() {
        val s = SseLines()
        assertEquals(emptyList<String>(), s.feed("data: last"))
        assertEquals(listOf("last"), s.end())
        // with its line ended but no blank line
        val t = SseLines()
        assertEquals(emptyList<String>(), t.feed("data: [DONE]\n"))
        assertEquals(listOf("[DONE]"), t.end())
        // nothing pending: nothing, and a second end is harmless
        assertEquals(emptyList<String>(), t.end())
    }

    @Test
    fun `data with and without a space after the colon`() {
        assertEquals(listOf("x", "y"), all(listOf("data: x\n\ndata:y\n\n")))
        // only one space is taken off: the rest belongs to the payload
        assertEquals(listOf(" z"), all(listOf("data:  z\n\n")))
    }

    @Test
    fun `an empty data line makes an empty payload`() {
        assertEquals(listOf(""), all(listOf("data:\n\n")))
        assertEquals(listOf("a\n"), all(listOf("data: a\ndata:\n\n")))
    }

    @Test
    fun `blank lines with no data make nothing`() {
        assertTrue(all(listOf("\n\n\n\r\n\r\n")).isEmpty())
    }

    @Test
    fun `unicode payloads survive any split`() {
        val text = "data: {\"content\":\"Arre yaar! 😄 ठीक है। “quoted”\"}\n\n"
        val want = listOf("{\"content\":\"Arre yaar! 😄 ठीक है। “quoted”\"}")
        assertEquals(want, all(text.map { it.toString() }))      // even a surrogate pair cut in two
        assertEquals(want, all(listOf(text)))
    }
}
