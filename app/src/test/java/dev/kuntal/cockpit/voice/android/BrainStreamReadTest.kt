package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.SseLines
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** One streamed OpenRouter answer read payload by payload ([BrainStreamRead]): early sentences, the act call, errors, the end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BrainStreamReadTest {
    private fun content(text: String, role: Boolean = false): String {
        val delta = JSONObject().put("content", text)
        if (role) delta.put("role", "assistant")
        val choice = JSONObject().put("index", 0).put("delta", delta).put("finish_reason", JSONObject.NULL)
        return JSONObject().put("id", "gen-1").put("model", MegBrain.MODEL).put("choices", JSONArray().put(choice)).toString()
    }

    private fun finish(reason: String) =
        """{"id":"gen-1","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":"$reason","native_finish_reason":"$reason"}]}"""

    private val callStart =
        """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"act","arguments":""}}]}}]}"""

    private fun callArgs(args: String) =
        JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("tool_calls", JSONArray().put(
            JSONObject().put("index", 0).put("function", JSONObject().put("arguments", args)),
        ))))).toString()

    private class Run {
        val early = ArrayList<BrainReply>()
        val read = BrainStreamRead { early += it }
    }

    /** [text] streamed as content deltas of 1–5 characters. */
    private fun Run.words(text: String, rnd: Random = Random(1)) {
        var i = 0
        var first = true
        while (i < text.length) {
            val n = rnd.nextInt(1, 6).coerceAtMost(text.length - i)
            read.data(content(text.substring(i, i + n), role = first))
            first = false
            i += n
        }
    }

    @Test
    fun `recorded payloads with an act call`() {
        val r = Run()
        r.read.data("""{"id":"x","choices":[{"index":0,"delta":{"role":"assistant","content":"[warmly] Let"},"finish_reason":null}]}""")
        r.read.data("""{"id":"x","choices":[{"index":0,"delta":{"content":"'s make it"},"finish_reason":null}]}""")
        r.read.data("""{"id":"x","choices":[{"index":0,"delta":{"content":" quieter. Better"},"finish_reason":null}]}""")
        assertEquals(listOf("Let's make it quieter."), r.early.map { it.text })
        assertEquals(Mood.Warm, r.early[0].mood)
        assertTrue(r.read.spoke)
        r.read.data("""{"id":"x","choices":[{"index":0,"delta":{"content":" now? Ok"},"finish_reason":null}]}""")
        assertEquals(listOf("Let's make it quieter.", "Better now?"), r.early.map { it.text })
        r.read.data(callStart)
        r.read.data("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"commands\": [\"volume down\"]}"}}]}}]}""")
        assertFalse(r.read.finished)
        r.read.data(finish("tool_calls"))
        assertTrue(r.read.finished)
        r.read.data(SseLines.DONE)
        assertTrue(r.read.finished)
        assertFalse(r.read.failed)
        assertEquals(2, r.early.size)
        val turn = r.read.answer()!!
        assertEquals(listOf("volume down"), turn.commands)
        assertEquals("Let's make it quieter. Better now? Ok", turn.reply?.text)
        assertEquals(Mood.Warm, turn.reply?.mood)
        assertEquals("Let's make it quieter. Better now?", r.read.hold.spoken)
    }

    @Test
    fun `arguments arriving a few characters at a time are put together`() {
        val r = Run()
        r.read.data(callStart)
        for (piece in listOf("{\"comm", "ands\": [\"navigate", " to the airport\", ", "\"play ", "jazz\"]}")) r.read.data(callArgs(piece))
        r.read.data(finish("tool_calls"))
        r.read.data("[DONE]")
        val turn = r.read.answer()!!
        assertEquals(listOf("navigate to the airport", "play jazz"), turn.commands)
        assertNull(turn.reply)
        assertTrue(r.early.isEmpty())
        assertFalse(r.read.spoke)
    }

    @Test
    fun `a name split across deltas still counts as act`() {
        val r = Run()
        r.read.data("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c","type":"function","function":{"name":"a"}}]}}]}""")
        r.read.data("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"ct","arguments":"{\"commands\":[\"mute\"]}"}}]}}]}""")
        assertEquals(listOf("mute"), r.read.answer()!!.commands)
    }

    @Test
    fun `a call to another tool gives no commands`() {
        val r = Run()
        r.read.data("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"search","arguments":"{\"commands\":[\"x\"]}"}}]}}]}""")
        assertNull(r.read.answer())
    }

    @Test
    fun `a non-claim sentence before the tool call is released early`() {
        val r = Run()
        r.words("[cheerfully] Sure thing! Making it a bit quieter for you.")
        assertEquals(listOf("Sure thing!"), r.early.map { it.text })
        r.read.data(callStart)
        r.read.data(callArgs("{\"commands\": [\"volume down\"]}"))
        r.read.data(finish("tool_calls"))
        assertEquals(1, r.early.size)
        val turn = r.read.answer()!!
        assertEquals("Sure thing! Making it a bit quieter for you.", turn.reply?.text)
        assertEquals(listOf("volume down"), turn.commands)
        assertEquals(Mood.Cheerful, turn.reply?.mood)
    }

    @Test
    fun `a claim sentence before the tool call is not released`() {
        val rnd = Random(4)
        repeat(20) {
            val r = Run()
            r.words("I'm lowering the volume a bit. Let me know if that's better.", rnd)
            r.read.data(callStart)
            r.read.data(callArgs("{\"commands\": [\"volume down\"]}"))
            r.read.data(finish("tool_calls"))
            r.read.data(SseLines.DONE)
            assertTrue(r.early.isEmpty())
            assertFalse(r.read.spoke)
            val turn = r.read.answer()!!
            assertEquals("I'm lowering the volume a bit. Let me know if that's better.", turn.reply?.text)
            assertEquals(listOf("volume down"), turn.commands)
        }
    }

    @Test
    fun `text after the tool call starts is held`() {
        val r = Run()
        r.words("Okay! ")
        r.read.data(callStart)
        r.words("Here we go. All good? Fine")
        assertTrue(r.early.isEmpty() || r.early.map { it.text } == listOf("Okay!"))
        assertEquals("Okay! Here we go. All good? Fine", r.read.answer()!!.reply?.text)
    }

    @Test
    fun `early callbacks fire for released sentences only, through the SSE parser in any chunking`() {
        val payloads = listOf(content("[warmly] Why did the traffic light go", true), content(" to therapy? Too many"),
            content(" stop-and-go issues. Want"), content(" another? [asking]"), finish("stop"), SseLines.DONE)
        val sse = payloads.joinToString("") { ": OPENROUTER PROCESSING\r\n\r\ndata: $it\r\n\r\n" }
        val rnd = Random(9)
        repeat(30) {
            val r = Run()
            val lines = SseLines()
            var i = 0
            while (i < sse.length) {
                val n = rnd.nextInt(1, 30).coerceAtMost(sse.length - i)
                lines.feed(sse.substring(i, i + n)).forEach { r.read.data(it) }
                i += n
            }
            lines.end().forEach { r.read.data(it) }
            val want = listOf("Why did the traffic light go to therapy?", "Too many stop-and-go issues.", "Want another?")
            assertEquals(want, r.early.map { it.text })        // "? [asking]": the tag after the question starts a new "sentence"
            assertTrue(r.early.all { it.mood == Mood.Warm })
            assertTrue(r.read.finished)
            val turn = r.read.answer()!!
            assertEquals("Why did the traffic light go to therapy? Too many stop-and-go issues. Want another?", turn.reply?.text)
            assertTrue(turn.reply!!.asks)
            assertTrue(turn.commands.isEmpty())
        }
    }

    @Test
    fun `an error payload sets failed`() {
        val r = Run()
        r.words("Hello")
        r.read.data("""{"error":{"code":502,"message":"Provider returned error","metadata":{"provider_name":"Tencent"}}}""")
        assertTrue(r.read.failed)
        assertFalse(r.read.finished)
    }

    @Test
    fun `finish reason error sets failed and finished`() {
        val r = Run()
        r.read.data(finish("error"))
        assertTrue(r.read.failed)
        assertTrue(r.read.finished)
    }

    @Test
    fun `finished is set by DONE or by a finish reason, not before`() {
        val a = Run()
        a.words("Hi there. How are you")
        assertFalse(a.read.finished)
        a.read.data(" [DONE] ")
        assertTrue(a.read.finished)

        val b = Run()
        b.words("Hi there.")
        b.read.data(finish("stop"))
        assertTrue(b.read.finished)
        assertFalse(b.read.failed)

        val c = Run()
        c.read.data(finish("length"))
        assertTrue(c.read.finished)

        val d = Run()
        d.read.data("""{"choices":[{"index":0,"delta":{"content":"x"},"finish_reason":""}]}""")
        assertFalse(d.read.finished)
    }

    @Test
    fun `junk and empty payloads are ignored`() {
        val r = Run()
        r.read.data("not json")
        r.read.data("{}")
        r.read.data("""{"choices":[]}""")
        r.read.data("""{"choices":[{"index":0,"delta":{"content":null},"finish_reason":null}]}""")
        r.read.data("""{"choices":[{"index":0,"delta":{},"finish_reason":null}]}""")
        assertFalse(r.read.finished)
        assertFalse(r.read.failed)
        assertNull(r.read.answer())
    }

    @Test
    fun `a cut-off stream still gives what came`() {
        val r = Run()
        r.words("Sure! The airport is about 40 minutes away")
        assertFalse(r.read.finished)
        assertEquals(listOf("Sure!"), r.early.map { it.text })
        assertEquals("Sure! The airport is about 40 minutes away", r.read.answer()!!.reply?.text)
    }

    @Test
    fun `too many or too long commands are trimmed`() {
        val r = Run()
        r.read.data(callStart)
        val long = "x".repeat(121)
        r.read.data(callArgs("""{"commands":["a","$long","b","c","d","e"," "]}"""))
        assertEquals(listOf("a", "b", "c", "d"), r.read.answer()!!.commands)
    }

    @Test
    fun `an empty tool_calls list does not stop early speech`() {
        // Some providers send tool_calls: [] with every delta; only a real call counts as acting.
        val r = Run()
        r.read.data("""{"choices":[{"index":0,"delta":{"content":"","tool_calls":[]},"finish_reason":null}]}""")
        r.words("Hello there. How are you?")
        assertEquals(listOf("Hello there."), r.early.map { it.text })
        assertEquals("Hello there. How are you?", r.read.answer()!!.reply?.text)
    }
}
