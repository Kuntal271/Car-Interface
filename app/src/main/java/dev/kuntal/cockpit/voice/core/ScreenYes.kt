package dev.kuntal.cockpit.voice.core

/**
 * An answer that starts like a yes and puts it off (guard G-04): "okay wait", "send it later", "haan ruko", "haan baad mein",
 * "ok leave it", "yes stop", "sure but change it", "go back". Any of these words anywhere in the answer, and it is not a yes: she
 * does nothing, and the driver can ask again when ready.
 */
object ScreenYes {
    private val PUT_OFF = setOf(
        "wait", "later", "hold", "hang", "moment", "minute", "min", "second", "sec", "seconds", "think", "leave", "forget", "back",
        "stop", "change", "but", "instead", "skip", "never", "tomorrow",
        "ruko", "ruk", "ruka", "rukiye", "baad", "rehne", "chhodo", "chodo", "chhod", "jaane", "pehle", "thoda",
        "kal", "badlo", "रुको", "बाद", "रहने", "छोड़ो", "पहले",
    )

    /** [words]: the answer's words, lowercased. Nothing said, any no word, or any word that puts it off. */
    fun notYes(words: List<String>, no: Set<String>): Boolean = words.isEmpty() || words.any { it in no || it in PUT_OFF }
}
