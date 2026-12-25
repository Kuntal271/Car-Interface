package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.SseLines
import dev.kuntal.cockpit.voice.core.StreamHold
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * One streamed chat answer as it is read: each payload's text goes through [StreamHold], which hands on the sentences she may say
 * now ([early]); the act tool's call arrives in pieces (its name, then its arguments a few characters at a time) and is put
 * together here. [answer] is the turn once the stream ended well. Measured on hy4-flash: the words stream first, the act call after
 * them, so a reply that acts says its first words early only when they claim nothing.
 */
class BrainStreamRead(private val early: (BrainReply) -> Unit) {
    val hold = StreamHold()
    private val calls = sortedMapOf<Int, Pair<StringBuilder, StringBuilder>>()     // index -> (name, arguments)
    /** The stream said it was finished ([DONE] or a finish reason): anything short of that was cut off. */
    @Volatile var finished = false
        private set
    /** The service sent an error inside the stream. */
    @Volatile var failed = false
        private set
    /** Some sentence has been handed on to be said. */
    @Volatile var spoke = false
        private set

    fun data(payload: String) {
        if (payload.trim() == SseLines.DONE) { finished = true; return }
        val o = try { JSONObject(payload) } catch (_: JSONException) { return }
        if (o.has("error")) { failed = true; return }
        val choice = o.optJSONArray("choices")?.optJSONObject(0) ?: return
        val delta = choice.optJSONObject("delta")
        delta?.optJSONArray("tool_calls")?.let { tools(it) }
        delta?.takeUnless { it.isNull("content") }?.optString("content")?.takeIf { it.isNotEmpty() }?.let { text ->
            hold.text(text).forEach { spoke = true; early(it) }
        }
        val reason = choice.optString("finish_reason").takeUnless { choice.isNull("finish_reason") || it.isEmpty() }
        if (reason != null) { finished = true; if (reason == "error") failed = true }
    }

    private fun tools(list: JSONArray) {
        if (list.length() > 0) hold.acting()
        for (i in 0 until list.length()) list.optJSONObject(i)?.let { piece(it) }
    }

    /** One piece of a tool call: its name and its arguments arrive a few characters at a time, by index. */
    private fun piece(t: JSONObject) {
        val f = t.optJSONObject("function") ?: return
        val slot = calls.getOrPut(t.optInt("index", 0)) { StringBuilder() to StringBuilder() }
        f.optString("name").takeUnless { f.isNull("name") }?.let { slot.first.append(it) }
        f.optString("arguments").takeUnless { f.isNull("arguments") }?.let { slot.second.append(it) }
    }

    /** [answer] when the stream came to its proper end; else null. */
    fun whole(): BrainTurn? = if (finished && !failed) answer() else null

    /** The answer, put together; null when it holds neither words nor commands. [spoken]: what was said early. */
    fun answer(): BrainTurn? {
        val ended = hold.end()
        val list = JSONArray()
        calls.values.forEach { (name, args) ->
            list.put(JSONObject().put("function", JSONObject().put("name", name.toString()).put("arguments", args.toString())))
        }
        val commands = BrainWire.commands(list)
        val reply = ended.full
        val said = commands.map { it.trim() }.filter { it.isNotEmpty() && it.length <= MAX_COMMAND_CHARS }.take(MegBrain.MAX_COMMANDS)
        return if (reply == null && said.isEmpty()) null else BrainTurn(reply, said)
    }

    private companion object { const val MAX_COMMAND_CHARS = 120 }
}
