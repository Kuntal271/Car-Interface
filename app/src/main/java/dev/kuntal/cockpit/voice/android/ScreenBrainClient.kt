package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.StepBrain
import dev.kuntal.cockpit.voice.core.StepChoice
import dev.kuntal.cockpit.voice.core.StepNote
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection

/**
 * The step model of screen control ([StepBrain]) through OpenRouter, with the key from [ApiKeys] and the request from [ScreenWire].
 * Blocking: called on the run's own thread. [cancel] cuts off the request in flight when the run is stopped.
 */
class ScreenBrainClient(private val online: () -> Boolean = { true }) : StepBrain {
    @Volatile private var inFlight: HttpURLConnection? = null

    val hasKey: Boolean get() = ApiKeys.has(ApiKey.OpenRouter)

    override fun next(goal: String, look: ScreenLook, picture: ByteArray?, notes: List<StepNote>): StepChoice? {
        val k = ApiKeys.get(ApiKey.OpenRouter)?.takeIf { online() } ?: return null
        // One retry on a reply with no usable tool call, or without the picture when the provider turned the request down (400:
        // an image it cannot take); none when the network failed or the key was refused.
        var pic = picture
        var tries = 0
        var out: StepChoice? = null
        while (out == null && tries++ < TRIES) {
            val r = post(k, ScreenWire.body(goal, look, pic, notes))?.takeIf { it.status !in REFUSED } ?: break
            if (r.status == BAD_REQUEST) pic = null
            out = r.body?.let { b -> runCatching { ScreenWire.parse(b) }.getOrNull() }
        }
        return out
    }

    fun cancel() {
        val c = inFlight ?: return
        inFlight = null
        Thread({ runCatching { c.disconnect() } }, "meg-screen-cancel").start()
    }

    private fun post(key: String, body: String): BrainWire.Reply? = try {
        BrainWire.post(key, body, BrainClient.CONNECT_MS, READ_MS) { inFlight = it }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    companion object {
        /** A step with a picture takes longer than a chat reply; past this the step counts as not reached. */
        const val READ_MS = 12_000
        private const val TRIES = 2
        private const val BAD_REQUEST = 400
        private val REFUSED = setOf(401, 402, 403)
    }
}
