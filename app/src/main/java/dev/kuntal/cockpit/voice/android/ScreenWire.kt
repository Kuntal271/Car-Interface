package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.ScreenPrompt
import dev.kuntal.cockpit.voice.core.StepChoice
import dev.kuntal.cockpit.voice.core.StepNote
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.Locale

/**
 * The screen-control step as OpenRouter takes it: [ScreenPrompt]'s messages, the screen's picture when there is one (an image part,
 * as OpenRouter's chat API takes images: `{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,..."}}`), and one tool per
 * thing she can do; the answer back as a [StepChoice]. Its own object so a benchmark sends exactly what the car sends.
 */
object ScreenWire {
    const val MAX_TOKENS = 200
    const val TEMPERATURE = 0.2

    fun body(goal: String, look: ScreenLook, picture: ByteArray?, notes: List<StepNote>): String {
        val text = ScreenPrompt.user(goal, look, notes, pictured = picture != null)
        val content: Any = if (picture == null) {
            text
        } else {
            JSONArray().put(JSONObject().put("type", "text").put("text", text)).put(
                JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(picture))),
            )
        }
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", ScreenPrompt.SYSTEM))
            .put(JSONObject().put("role", "user").put("content", content))
        return JSONObject()
            .put("model", MegBrain.MODEL)
            .put("max_tokens", MAX_TOKENS)
            .put("temperature", TEMPERATURE)
            .put("reasoning", JSONObject().put("enabled", false))
            .put("messages", messages)
            .put("tools", TOOLS)
            .put("tool_choice", "required")
            .toString()
    }

    /** The choice in an OpenRouter response body; null when it holds no tool call it can use. */
    fun parse(response: String): StepChoice? {
        val m = JSONObject(response).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return null
        val f = m.optJSONArray("tool_calls")?.optJSONObject(0)?.optJSONObject("function") ?: return words(m)
        val args = runCatching { JSONObject(f.optString("arguments").ifBlank { "{}" }) }.getOrNull() ?: return null
        return choice(f.optString("name"), args)
    }

    /** A model that answered in words instead of a tool: taken as giving up with those words, never as done. */
    private fun words(m: JSONObject): StepChoice? =
        m.optString("content").takeUnless { m.isNull("content") || it.isBlank() }?.let { StepChoice.GiveUp(it.take(MAX_REASON)) }

    fun choice(name: String, a: JSONObject): StepChoice? {
        val doing = a.optString("doing")
        return when (name) {
            "tap", "tap_at", "type", "scroll", "launch", "back", "home" -> act(name, a)?.let { StepChoice.Act(it, doing) }
            "picture" -> StepChoice.Picture
            "done" -> StepChoice.Done(a.optString("answer"))
            "ask" -> a.optString("question").takeIf { it.isNotBlank() }?.let { StepChoice.Ask(it) }
            "give_up" -> StepChoice.GiveUp(a.optString("reason").ifBlank { "the app does not offer that" })
            else -> null
        }
    }

    private fun act(name: String, a: JSONObject): ScreenAct? = when (name) {
        "tap" -> id(a)?.let { ScreenAct.Tap(it) }
        "tap_at" -> if (a.has("x") && a.has("y")) ScreenAct.TapAt(a.optInt("x"), a.optInt("y")) else null
        "type" -> id(a)?.let { ScreenAct.Type(it, a.optString("text"), a.optBoolean("submit", false)) }
        "scroll" -> ScreenAct.Scroll(id(a), dir(a.optString("direction")))
        "launch" -> a.optString("app").takeIf { it.isNotBlank() }?.let { ScreenAct.Launch(it) }
        "back" -> ScreenAct.Back
        else -> ScreenAct.Home
    }

    private fun id(a: JSONObject): Int? = if (a.has("id") && !a.isNull("id")) a.optInt("id", -1).takeIf { it >= 0 } else null

    private fun dir(s: String): ScreenAct.Dir = runCatching { ScreenAct.Dir.valueOf(s.uppercase(Locale.US)) }.getOrDefault(ScreenAct.Dir.DOWN)

    private const val MAX_REASON = 200

    private fun tool(name: String, about: String, props: JSONObject = JSONObject(), required: List<String> = emptyList()): JSONObject {
        props.put("doing", JSONObject().put("type", "string").put("description", "What you are doing, in 2-4 words, for the driver's screen."))
        return JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", name).put("description", about).put(
                "parameters",
                JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required)),
            ),
        )
    }

    private fun p(type: String, about: String) = JSONObject().put("type", type).put("description", about)

    private val TOOLS: JSONArray = JSONArray()
        .put(tool("tap", "Tap an item.", JSONObject().put("id", p("integer", "The item's id.")), listOf("id")))
        .put(
            tool(
                "tap_at", "Tap a point with no item (a map, a video).",
                JSONObject().put("x", p("integer", "px")).put("y", p("integer", "px")), listOf("x", "y"),
            ),
        )
        .put(
            tool(
                "type", "Replace a field's text; submit presses the keyboard's search/send/go key.",
                JSONObject().put("id", p("integer", "The field's id.")).put("text", p("string", "The text.")).put("submit", p("boolean", "Press enter after.")),
                listOf("id", "text"),
            ),
        )
        .put(
            tool(
                "scroll", "Scroll a list (or the screen when no id).",
                JSONObject().put("id", p("integer", "The list's id, optional."))
                    .put("direction", JSONObject().put("type", "string").put("enum", JSONArray(listOf("up", "down", "left", "right")))),
                listOf("direction"),
            ),
        )
        .put(tool("back", "Press Back."))
        .put(tool("home", "Go to the home screen."))
        .put(tool("launch", "Open an installed app by its name.", JSONObject().put("app", p("string", "The app's name, e.g. WhatsApp.")), listOf("app")))
        .put(tool("picture", "Ask for a picture of the screen with the next step, when the text is not enough."))
        .put(
            tool(
                "done", "The task is finished as the screen shows, or the question is answered.",
                JSONObject().put("answer", p("string", "The answer, or what was done, in one short sentence.")), listOf("answer"),
            ),
        )
        .put(
            tool(
                "ask", "Ask the driver something only they can decide.",
                JSONObject().put("question", p("string", "A short spoken question.")), listOf("question"),
            ),
        )
        .put(tool("give_up", "It cannot be done here.", JSONObject().put("reason", p("string", "Why, in a few words.")), listOf("reason")))
}
