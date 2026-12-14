package dev.kuntal.cockpit.voice.core

/**
 * What the "Hey Meg" listener is doing, for Settings > Meg: its [status] (as the wake word reports it: "listening", "downloading",
 * "mic busy: ..."), the mic [level] (0..[LEVELS], so a mic that hears nothing shows it), the words it last made out ([heard]) and
 * whether those woke her ([woke]: null until a "hey meg" candidate was checked). With it the driver can tell a missing model, a mic
 * another app holds, and a phrase the check turned down apart.
 */
data class WakeCheck(val status: String = "off", val level: Int = 0, val heard: String = "", val woke: Boolean? = null) {
    val listening: Boolean get() = status == "listening"

    /** The status in a few words. */
    fun state(): String = when {
        status == "listening" -> "Listening for “Hey Meg”"
        status == "paused" -> "Paused while Meg listens or talks"
        status == "loading" -> "Loading the voice model"
        status == "downloading" -> "Downloading the voice model (37 MB, once)"
        status == "no-mic-permission" -> "Microphone not allowed: allow it in the phone's app settings"
        status.startsWith("mic busy") -> "Another app is using the microphone: trying again"
        status.startsWith("unavailable") -> "Voice model failed (" + status.substringAfter(": ").take(MAX_REASON) + "): trying again"
        status.startsWith("error") -> "Microphone error: trying again"
        status == "off" -> "Not started yet"
        else -> status
    }

    /** The last words heard, and what came of them: "“hey mag”: woke Meg", "other words". Empty before anything was heard. */
    fun heardLine(): String = when {
        heard.isEmpty() -> ""
        woke == true -> "Last heard “$heard”: woke Meg"
        woke == false -> "Last heard “$heard”: not taken as “Hey Meg”"
        heard == UNK -> "Last heard: other words"
        else -> "Last heard “$heard”"
    }

    companion object {
        const val LEVELS = 10
        private const val UNK = "[unk]"
        private const val MAX_REASON = 40
        private val RX_TEXT = Regex("\"(?:text|partial)\"\\s*:\\s*\"([^\"]*)\"")

        /** The words in a Vosk result or partial result: `{"text" : "hey meg"}` -> "hey meg"; "" when there are none. */
        fun textOf(json: String): String = RX_TEXT.find(json)?.groupValues?.get(1)?.trim().orEmpty()
    }
}
