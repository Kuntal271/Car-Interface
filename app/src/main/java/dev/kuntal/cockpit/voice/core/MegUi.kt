package dev.kuntal.cockpit.voice.core

/** What Meg's layer shows (docs/VOICE.md 3.7a). The layer draws this and nothing else. */
sealed interface MegUi {
    data object Idle : MegUi
    /**
     * The mic is open; [heard] fills in as the recogniser streams. [answering] marks a reply to a question: then [asked] is the
     * question and [options] its cards, which stay on screen while the driver answers (they are what "the second one" refers to).
     * [own]: she raised the question herself (a usual trip), nobody asked for it: the screen around her cards stays the driver's.
     */
    data class Listening(
        val heard: String = "",
        val answering: Boolean = false,
        val asked: String = "",
        val options: List<Option> = emptyList(),
        val own: Boolean = false,
    ) : MegUi
    data class Working(val heard: String) : MegUi
    /** [light]: a hello or a passing word, not an answer: one small line in the status bar that covers nothing and takes no tap. */
    data class Speaking(val heard: String, val says: String, val alert: String? = null, val light: Boolean = false) : MegUi
    data class Asking(val heard: String, val says: String, val hint: String, val options: List<Option>, val own: Boolean = false) : MegUi

    val visible: Boolean get() = this != Idle
    /** Whether the screen on show is a question she raised herself. */
    val hers: Boolean get() = (this as? Asking)?.own ?: (this as? Listening)?.own ?: false
}
