package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript

/**
 * Whether the driver's own words asked for what the chat model sent (night M48, M49). A plain yes counts: it answers her own question
 * ("Should I call Mom?" "haan").
 */
internal object HeardFor {
    private val CALLING = Regex(
        "\\b(call|phone|fone|ring|dial|talk to|speak (to|with)|baat|lagao|laga (do|de|dena)|milao|mila (do|de|dena))\\b|" +
            "कॉल|फ़ोन|फोन|बात|लगा|मिला",
    )
    private val NOTING = Regex("\\b(remember|notes?|keep in mind|don'?t (let me )?forget|yaad|bhool\\w*|save (this|that|it))\\b|याद|नोट|भूल")
    /** Words that say nothing of what a task is about. */
    private val SMALL = setOf("the", "and", "for", "you", "can", "this", "that", "what", "with", "app", "please", "saying", "from", "its", "hai", "karo", "kar")

    fun call(name: String, heard: String): Boolean = asked(CALLING, heard) || ScreenYes.split(latin(name)).any { it in ScreenYes.split(latin(heard)) }

    fun note(heard: String): Boolean = asked(NOTING, heard)

    fun task(c: MegCommand.ScreenTask, heard: String): Boolean {
        val said = ScreenYes.split(latin(heard)).toSet()
        return agreed(heard) || ScreenYes.split(latin(c.task + " " + c.app.orEmpty())).any { it.length >= WORD && it !in SMALL && it in said }
    }

    private fun asked(words: Regex, heard: String) = agreed(heard) || words.containsMatchIn(latin(heard)) || words.containsMatchIn(heard)
    private fun agreed(heard: String) = LocalGrammar.parseAnswer(heard) == MegCommand.Yes
    private fun latin(s: String) = HinglishScript.toLatin(s).lowercase()
    private const val WORD = 3
}

/** Her question before a call, a note or a screen task that her chat came up with, and the command a yes carries out. */
internal class MadeUpReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun question(c: MegCommand): Pair<String, MegCommand>? = when {
        c is MegCommand.Call && c.fromChat -> call(c.name) to c.copy(fromChat = false)
        c is MegCommand.Remember && c.fromChat ->
            t("Keep a note: ${c.text}? You didn't ask for that.", "Note rakhun: ${c.text}? Aapne yeh nahi kaha tha.") to c.copy(fromChat = false)
        c is MegCommand.ScreenTask && c.fromChat -> task(c.task, c.app) to c.copy(fromChat = false)
        else -> null
    }

    private fun call(name: String): String {
        val number = SpokenDigits.of(name)?.let { PhoneFormat.pretty(it) }
        if (number != null) return t("Call $number? You didn't say that number.", "$number pe call karun? Yeh number aapne nahi bola.")
        return Planner.titleCase(name).let { t("Call $it? You didn't ask for that.", "$it ko call karun? Aapne yeh nahi kaha tha.") }
    }

    private fun task(task: String, app: String?) =
        if (app == null) t("On screen: $task? You didn't ask for that.", "Screen pe: $task? Aapne yeh nahi kaha tha.")
        else t("In $app: $task? You didn't ask for that.", "$app mein: $task? Aapne yeh nahi kaha tha.")
}
