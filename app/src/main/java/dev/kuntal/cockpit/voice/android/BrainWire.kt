package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CloudAnswer
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.SseLines
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * The chat request as OpenRouter takes it: [MegBrain]'s messages and the `act` tool as JSON, and the answer back as a [BrainTurn].
 * Its own object so the benchmark (MegBenchTest) sends exactly what the car sends.
 */
object BrainWire {
    const val URL_CHAT = "https://openrouter.ai/api/v1/chat/completions"

    /** [act]: the model may call the tool (the first round); false in the second round, where it only says what happened. */
    fun body(messages: List<BrainMessage>, act: Boolean = true, stream: Boolean = false): String {
        val list = JSONArray()
        messages.forEach { list.put(message(it)) }
        return JSONObject()
            .put("model", MegBrain.MODEL)
            .put("max_tokens", MegBrain.MAX_TOKENS)
            .put("temperature", MegBrain.TEMPERATURE)
            .put("reasoning", JSONObject().put("enabled", false))
            .put("messages", list)
            .put("tools", JSONArray().put(TOOL))
            .put("tool_choice", if (act) "auto" else "none")
            .apply { if (stream) put("stream", true) }
            .toString()
    }

    private fun message(m: BrainMessage): JSONObject {
        // An assistant turn that only acted has no words: null, not "", which some providers turn down next to tool calls.
        val o = JSONObject().put("role", m.role).put("content", if (m.content.isEmpty() && m.act.isNotEmpty()) JSONObject.NULL else m.content)
        if (m.act.isNotEmpty()) {
            val args = JSONObject().put("commands", JSONArray(m.act)).toString()
            val call = JSONObject().put("id", m.callId).put("type", "function")
                .put("function", JSONObject().put("name", MegBrain.TOOL).put("arguments", args))
            o.put("tool_calls", JSONArray().put(call))
        }
        if (m.role == "tool") o.put("tool_call_id", m.callId)
        return o
    }

    /** The answer in an OpenRouter response body; null when it holds neither words nor commands. */
    fun parse(response: String): BrainTurn? {
        val m = JSONObject(response).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return null
        return MegBrain.turn(m.optString("content").takeUnless { m.isNull("content") }, commands(m.optJSONArray("tool_calls")))
    }

    /** The phrases from every call of the act tool; a call whose arguments are not JSON is skipped. */
    fun commands(calls: JSONArray?): List<String> {
        if (calls == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until calls.length()) {
            val f = calls.optJSONObject(i)?.optJSONObject("function")?.takeIf { it.optString("name") == MegBrain.TOOL }
            val list = f?.let { runCatching { JSONObject(it.optString("arguments")).optJSONArray("commands") }.getOrNull() } ?: continue
            for (j in 0 until list.length()) list.optString(j).takeIf { it.isNotBlank() }?.let(out::add)
        }
        return out
    }

    /** What came back from one POST: the body on HTTP 200, else the status and the start of what the service says went wrong. */
    data class Reply(val status: Int, val body: String?, val error: String = "")

    /** The start of [c]'s error body: an empty account and a key at its limit can share a status with a refused key. */
    private fun error(c: HttpURLConnection): String = runCatching {
        c.errorStream?.reader()?.use { r -> CharArray(CloudAnswer.BODY_CHARS).let { String(it, 0, maxOf(r.read(it), 0)) } }
    }.getOrNull().orEmpty()

    /**
     * POSTs [body] with [key]. Blocking. [opened] gets the connection before it is used, so a newer turn can cut it off
     * ([HttpURLConnection.disconnect] from another thread makes the read fail at once).
     */
    @Throws(IOException::class)
    fun post(key: String, body: String, connectMs: Int, readMs: Int, url: URL = URL(URL_CHAT), opened: (HttpURLConnection?) -> Unit = {}): Reply {
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectMs; readTimeout = readMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Title", "Cockpit")
        }
        opened(c)
        return try {
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code != HttpURLConnection.HTTP_OK) Reply(code, null, error(c))
            else Reply(code, c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally {
            opened(null)
            c.disconnect()
        }
    }

    /**
     * [post] for a streamed answer (`"stream": true`): the response's server-sent events go to [onData] one payload at a time as
     * they arrive ([SseLines]). Returns the HTTP status (and no body); on 200 the stream has been read to its end, or to where it broke off. Throws when
     * nothing came back, or the answer began and then went silent for [readMs]. Blocking; [opened] as for [post].
     */
    @Throws(IOException::class)
    fun postStream(
        key: String, body: String, connectMs: Int, readMs: Int, opened: (HttpURLConnection?) -> Unit, url: URL = URL(URL_CHAT),
        onData: (String) -> Unit,
    ): Reply {
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectMs; readTimeout = readMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("X-Title", "Cockpit")
        }
        opened(c)
        return try {
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code != HttpURLConnection.HTTP_OK) Reply(code, null, error(c)) else { events(c, onData); Reply(code, null) }
        } finally {
            opened(null)
            c.disconnect()
        }
    }

    /** [stream], where a line that breaks off is only an answer that ends early; one gone silent is still thrown. */
    private fun events(c: HttpURLConnection, onData: (String) -> Unit) = try {
        stream(c, onData)
    } catch (e: SocketTimeoutException) {
        throw e
    } catch (_: IOException) {
        Unit
    }

    /** Reads [c]'s event stream to its end, each payload to [onData] as soon as it is complete. */
    private fun stream(c: HttpURLConnection, onData: (String) -> Unit) {
        val sse = SseLines()
        c.inputStream.reader(Charsets.UTF_8).use { r ->
            val buf = CharArray(SSE_CHUNK)
            var n = r.read(buf)
            while (n >= 0) { sse.feed(String(buf, 0, n)).forEach(onData); n = r.read(buf) }
        }
        sse.end().forEach(onData)
    }

    private const val SSE_CHUNK = 512

    private val TOOL: JSONObject = JSONObject().put("type", "function").put(
        "function",
        JSONObject().put("name", MegBrain.TOOL).put("description", MegHarness.toolAbout).put(
            "parameters",
            JSONObject().put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
                        "commands",
                        JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                            .put("description", "One or more commands, in the order to carry them out."),
                    ),
                )
                .put("required", JSONArray().put("commands")),
        ),
    )
}
