package dev.kuntal.cockpit.voice.core

/**
 * What the "Hey Meg" listener is doing, for Settings > Meg: its [status] (as the wake word reports it: "listening", "downloading",
 * "mic busy: ..."), the mic [level] (0..[LEVELS], so a mic that hears nothing shows it), the words it last made out ([heard]) and
 * whether those woke her ([woke]: null until a "hey meg" candidate was checked). With it the driver can tell a missing model, a mic
 * another app holds, and a phrase the check turned down apart. [phrases] are the labels of the wake phrases turned on, and [by] the
 * one that woke her, so with several on the driver sees which one did it.
 */
data class WakeCheck(
    val status: String = "off",
    val level: Int = 0,
    val heard: String = "",
    val woke: Boolean? = null,
    val by: String? = null,
    val phrases: List<String> = listOf("Hey Meg"),
) {
    val listening: Boolean get() = status == "listening"

    /** The status in a few words. */
    fun state(): String = when {
        status == "listening" -> "Listening for " + listeningFor()
        status == "no-phrases" -> "Switched off: the steering key and the mic button still call her"
        status == "paused" -> "Paused while Meg listens or talks"
        status == "loading" -> "Loading the voice model"
        status == "downloading" -> "Downloading the voice model (37 MB, once)"
        status == NO_MIC -> "Microphone not allowed"
        status.startsWith("mic busy") -> "Another app is using the microphone: trying again"
        status.startsWith("mic silenced") -> "Microphone silenced by an app or the privacy switch: trying again"
        status.endsWith("waiting") -> "The voice model did not download: trying again later"
        status.startsWith("unavailable") -> "Voice model failed (" + status.substringAfter(": ").take(MAX_REASON) + "): trying again"
        status.startsWith("error") -> "Microphone error: trying again"
        status == "off" -> "Not started yet"
        else -> status
    }

    /** "“Hey Meg”", "“Hey Meg” or “Meg”", "“Hey Meg” and 2 more": the Settings row has room for one line. */
    private fun listeningFor(): String = when (phrases.size) {
        0, 1 -> "“${phrases.firstOrNull() ?: "Hey Meg"}”"
        2 -> "“${phrases[0]}” or “${phrases[1]}”"
        else -> "“${phrases[0]}” and ${phrases.size - 1} more"
    }

    /**
     * The last words heard, and what came of them: "“hey mag”: woke Meg", "other words". Empty before anything was heard. With one
     * phrase on it reads as it always did; with several it names the phrase that woke her.
     */
    fun heardLine(): String = when {
        heard.isEmpty() -> ""
        woke == true && by != null && phrases.size > 1 -> "Last heard “$heard”: “$by” woke Meg"
        woke == true -> "Last heard “$heard”: woke Meg"
        woke == false && phrases.size > 1 -> "Last heard “$heard”: not a wake phrase"
        woke == false -> "Last heard “$heard”: not taken as “${phrases.firstOrNull() ?: "Hey Meg"}”"
        heard == UNK -> "Last heard: other words"
        else -> "Last heard “$heard”"
    }

    /** The microphone is not allowed: Settings > Meg offers "Allow" in place of a "Try again" that would only repeat it (S47). */
    val noMic: Boolean get() = status == NO_MIC

    companion object {
        const val NO_MIC = "no-mic-permission"
        const val LEVELS = 10
        private const val UNK = "[unk]"
        private const val MAX_REASON = 40
        private val RX_TEXT = Regex("\"(?:text|partial)\"\\s*:\\s*\"([^\"]*)\"")

        /** The words in a Vosk result or partial result: `{"text" : "hey meg"}` -> "hey meg"; "" when there are none. */
        fun textOf(json: String): String = RX_TEXT.find(json)?.groupValues?.get(1)?.trim().orEmpty()
    }
}
