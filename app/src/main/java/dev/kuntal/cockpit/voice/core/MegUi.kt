package dev.kuntal.cockpit.voice.core

/** What Meg's layer shows (docs/VOICE.md 3.7a). The layer draws this and nothing else. */
sealed interface MegUi {
    data object Idle : MegUi
    /** The mic is open; [heard] fills in as the recogniser streams. [answering] marks a reply to a question (the ring counts down). */
    data class Listening(val heard: String = "", val answering: Boolean = false) : MegUi
    data class Working(val heard: String) : MegUi
    data class Speaking(val heard: String, val says: String, val alert: String? = null) : MegUi
    data class Asking(val heard: String, val says: String, val hint: String, val options: List<Option>) : MegUi

    val visible: Boolean get() = this != Idle
}
