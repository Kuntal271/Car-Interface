package dev.kuntal.cockpit.voice.core

/**
 * The grammar of screen control (ADR-0016): "read the screen" and its everyday forms, and the chat model's "on screen: <task>" and
 * "in <app>: <task>" ([ActForms]). The colon comes only from the model (speech recognition writes none), so a driver's "in the
 * evening play jazz" is never a screen task.
 */
object ScreenTaskPhrases {
    private val TASK = Regex("""^\s*(?:on (?:the )?screen|in ([\p{L}\p{N} .&'+-]{1,40}?))\s*:\s*(\S.{1,299})$""", RegexOption.IGNORE_CASE)
    private val READ = setOf(
        "read the screen", "read screen", "read the screen to me", "read me the screen", "read out the screen", "read my screen",
        "what s on the screen", "whats on the screen", "what is on the screen", "what s on screen", "what is on screen",
        "what s on my screen", "what is on my screen", "what s on this screen", "what is on this screen", "what does the screen say",
        "screen pe kya hai", "screen par kya hai", "screen mein kya hai", "screen me kya hai", "screen padho", "screen padh do",
        "screen read karo", "screen pe kya likha hai", "screen par kya likha hai",
    )

    fun parse(text: String): MegCommand? {
        TASK.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim().takeIf { it.isNotEmpty() }
            return MegCommand.ScreenTask(m.groupValues[2].trim(), app)
        }
        return if (LocalGrammar.normalize(text) in READ) MegCommand.ReadScreen else null
    }
}
