package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.MegBrain
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Meg's chat through OpenRouter ([MegBrain] holds the prompt and the model). Keeps the driver's OpenRouter key (encrypted, in
 * [SecretBox]) and the last few exchanges, forgotten after a pause. [ask] blocks: call it off the main thread.
 */
class BrainClient(private val secrets: SecretBox) {
    @Volatile private var key: String? = null
    @Volatile private var keyRead = false
    private val history = ArrayList<ChatTurn>()
    private var lastMs = 0L

    val hasKey: Boolean get() = currentKey() != null

    private fun currentKey(): String? {
        if (!keyRead) { key = secrets.get(SecretBox.OPENROUTER) ?: BuiltInKeys.openRouter; keyRead = true }
        return key
    }

    /** Keeps a pasted key. False when [pasted] is not an OpenRouter key or the unit cannot store it safely. */
    fun saveKey(pasted: String?): Boolean {
        val k = MegBrain.cleanKey(pasted) ?: return false
        if (!secrets.put(SecretBox.OPENROUTER, k)) return false
        key = k; keyRead = true
        return true
    }

    /** Meg's answer to [said] (words, commands or both), or null when there is no key, no network, or nothing came back. Blocking. */
    @Synchronized
    fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainTurn? {
        val k = currentKey() ?: return null
        if (nowMs - lastMs > MegBrain.FORGET_AFTER_MS) history.clear()
        val reply = try {
            post(k, body(facts, said))
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        } ?: return null
        history += ChatTurn(said, MegBrain.remembered(reply))
        while (history.size > MegBrain.MAX_TURNS) history.removeAt(0)
        lastMs = nowMs
        return reply
    }

    private fun body(facts: BrainFacts, said: String): String {
        val messages = JSONArray()
        MegBrain.messages(facts, history, said).forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
        return JSONObject()
            .put("model", MegBrain.MODEL)
            .put("max_tokens", MegBrain.MAX_TOKENS)
            .put("temperature", TEMPERATURE)
            .put("reasoning", JSONObject().put("enabled", false))
            .put("messages", messages)
            .put("tools", JSONArray().put(TOOLS))
            .toString()
    }

    private fun post(key: String, body: String): BrainTurn? {
        val c = (URL(URL_CHAT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_MS; readTimeout = READ_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Title", "Cockpit")
            outputStream.use { it.write(body.toByteArray()) }
        }
        return try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) {
                null
            } else {
                val json = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
                val m = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return null
                MegBrain.turn(m.optString("content").takeUnless { m.isNull("content") }, commands(m.optJSONArray("tool_calls")))
            }
        } finally {
            c.disconnect()
        }
    }

    /** The phrases from every call of the act tool; a call whose arguments are not JSON is skipped. */
    private fun commands(calls: JSONArray?): List<String> {
        if (calls == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until calls.length()) {
            val f = calls.optJSONObject(i)?.optJSONObject("function")?.takeIf { it.optString("name") == MegBrain.TOOL }
            val list = f?.let { runCatching { JSONObject(it.optString("arguments")).optJSONArray("commands") }.getOrNull() } ?: continue
            for (j in 0 until list.length()) list.optString(j).takeIf { it.isNotBlank() }?.let(out::add)
        }
        return out
    }

    private companion object {
        val TOOLS: JSONObject = JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", MegBrain.TOOL).put("description", MegBrain.TOOL_ABOUT).put(
                "parameters",
                JSONObject().put("type", "object")
                    .put("properties", JSONObject().put("commands", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))
                    .put("required", JSONArray().put("commands")),
            ),
        )
        const val URL_CHAT = "https://openrouter.ai/api/v1/chat/completions"
        const val CONNECT_MS = 3_000
        const val READ_MS = 6_000
        const val TEMPERATURE = 0.8
    }
}
