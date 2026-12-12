package dev.kuntal.cockpit.voice.core

/**
 * Whether Meg answers what she heard. A wake word can still fire on speech that was not for her (talk in the car, the radio), and then
 * whatever comes next was not meant for her either: answering it ("Sorry, I only know quick commands", "I didn't catch that") is the
 * "she talks at random" complaint. So after a wake by voice she answers only what she can act on, and stays quiet otherwise. A tap on
 * the Meg button or the steering-wheel key is always meant for her, as is the answer to a question she asked: those get the full
 * replies, misunderstandings included.
 */
object ReplyGate {
    /** Spoken commands are short; a long stretch of talk that happens to contain "call" or "play" is conversation. */
    const val MAX_COMMAND_WORDS = 16

    /** After a turn that heard [text] and understood it as [parsed] (null: not understood). */
    fun replies(byVoice: Boolean, answering: Boolean, text: String, parsed: MegCommand?): Boolean = when {
        !byVoice || answering -> true
        parsed == null -> false
        else -> words(text) <= MAX_COMMAND_WORDS
    }

    /** After a turn that heard nothing (silence, no match): ask again only when she was asked to listen. */
    fun asksAgain(byVoice: Boolean, answering: Boolean): Boolean = !byVoice || answering

    private fun words(text: String) = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
}
