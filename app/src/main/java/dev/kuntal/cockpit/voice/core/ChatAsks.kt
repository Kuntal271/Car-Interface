package dev.kuntal.cockpit.voice.core

/**
 * What the chat model may not do without the driver's yes (guard G-06, G-07). The model reads other apps' words (a song title, a
 * message on screen), so a command it sends may come from them: a call to a number the driver did not say, letting screen control
 * into a blocked app, switching screen control on or on while moving, erasing notes, and closing every app; and a call to a contact, a
 * note or a screen task that nothing in the driver's words asked for ([HeardFor]). Those are marked when
 * they come from the model ([mark], used by [ActForms.parse]) and asked about before they are planned ([ask], first thing in
 * [Planner.plan]). What the driver says directly never goes through here, and stays as quick as it is.
 */
object ChatAsks {
    /** [c] as the chat model sent it, marked when it needs a yes. [heard]: what the driver said, whose own words need none. */
    fun mark(c: MegCommand, heard: String): MegCommand = when (c) {
        is MegCommand.Call, is MegCommand.Remember, is MegCommand.ScreenTask -> madeUp(c, heard)
        is MegCommand.Forget -> c.copy(fromChat = true)
        is MegCommand.CancelReminder -> if (REMINDER.containsMatchIn(heard)) c else c.copy(fromChat = true)
        // every app closed at once, the route in Maps with them; deleting a trip or a fill-up asks anyone already (CockpitPlan),
        // and saving trips opens Android's own picker, where the driver chooses
        is MegCommand.Close -> if (c.what == CloseWhat.Everything) c.copy(fromChat = true) else c
        // her chat, her ears, her voice and the car's data: never changed on the model's word alone (qa-voice v50, team meg)
        is MegCommand.SetPref -> if (PrefAsks.risky(c.key) && !PrefAsks.said(c, heard)) c.copy(fromChat = true) else c
        else -> screen(c)
    }

    /** A call, a note or a screen task: marked when nothing in the driver's words asked for it. */
    private fun madeUp(c: MegCommand, heard: String): MegCommand = when (c) {
        is MegCommand.Call -> c.copy(fromChat = !(SpokenDigits.of(c.name)?.let { said(it, heard) } ?: HeardFor.call(c.name, heard)))
        is MegCommand.Remember -> c.copy(fromChat = !HeardFor.note(heard))
        is MegCommand.ScreenTask -> c.copy(fromChat = !HeardFor.task(c, heard))
        else -> c
    }

    /** Letting screen control into an app again, or switching it on or on while moving. */
    private fun screen(c: MegCommand): MegCommand = when {
        c is MegCommand.ScreenBlock && !c.block -> c.copy(fromChat = true)
        c is MegCommand.ScreenSwitch && (c.on == true || c.whileMoving == true) -> c.copy(fromChat = true)
        else -> c
    }

    /** The question for a marked command; null when [cmd] needs none. A yes plans it unmarked, as if the driver had said it. */
    fun ask(cmd: MegCommand, ctx: PlanContext): Outcome? {
        val t = ChatAskReplies(ctx.lang)
        val (says, then) = question(cmd, t, ctx.lang) ?: return null
        return Outcome.Ask(says, Replies(ctx.lang).hintYesNo(), Question.Confirm(then, t.yes(), t.no()))
    }

    private fun question(c: MegCommand, t: ChatAskReplies, lang: Lang): Pair<String, MegCommand>? = when {
        c is MegCommand.CancelReminder && c.fromChat -> t.cancelReminder(c.which) to c.copy(fromChat = false)
        c is MegCommand.Forget && c.fromChat -> t.forget(c.query, c.all) to c.copy(fromChat = false)
        c is MegCommand.Close && c.fromChat -> t.closeAll() to c.copy(fromChat = false)
        c is MegCommand.SetPref && c.fromChat -> PrefAsks.ask(c, lang) to c.copy(fromChat = false)
        else -> screenQuestion(c, t) ?: MadeUpReplies(lang).question(c)
    }

    private fun screenQuestion(c: MegCommand, t: ChatAskReplies): Pair<String, MegCommand>? = when {
        c is MegCommand.ScreenBlock && c.fromChat -> t.unblock(Planner.titleCase(c.name)) to c.copy(fromChat = false)
        c is MegCommand.ScreenSwitch && c.fromChat -> t.screen(c.whileMoving == true) to c.copy(fromChat = false)
        else -> null
    }

    /**
     * The driver said this number: its last ten digits are in what was heard, written ("98450 12345") or spoken ("nine eight four
     * five..."), anywhere in the sentence ("mere bhai ko ... pe phone lagao").
     */
    private fun said(number: String, heard: String): Boolean {
        val tail = number.filter(Char::isDigit).takeLast(TAIL)
        if (tail.length < MIN) return false
        if (tail in heard.filter(Char::isDigit)) return true
        val words = heard.lowercase().split(Regex("[^\\p{L}\\p{N}+]+")).filter { it.isNotEmpty() }
        return words.indices.any { i ->
            (i + 1..words.size).any { j -> SpokenDigits.of(words.subList(i, j).joinToString(" "))?.let { tail in it } == true }
        }
    }

    /** The driver spoke of a reminder, in English or Hindi. */
    private val REMINDER = Regex("remind|yaa?d (?:mat )?dila|रिमाइंडर|याद (?:मत )?दिला", RegexOption.IGNORE_CASE)
    private const val TAIL = 10
    private const val MIN = 3
}

/** Her questions for what the chat model may not do alone: short, saying it did not come from the driver. */
class ChatAskReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun unblock(app: String) = t("Let screen control use $app again?", "Screen control ko $app phir se use karne doon?")
    fun screen(whileMoving: Boolean) = if (whileMoving) t("Let me use apps while the car is moving?", "Gaadi chalte hue apps chalaun?")
        else t("Turn screen control on?", "Screen control on karun?")
    fun forget(query: String?, all: Boolean) = when {
        all -> t("Forget everything I remember for you?", "Jo bhi yaad rakha hai, sab bhool jaun?")
        query != null -> t("Forget your note about $query?", "$query wala note bhool jaun?")
        else -> t("Forget your last note?", "Aapka pichhla note bhool jaun?")
    }
    fun cancelReminder(which: String?) = when (which) {
        null -> t("Cancel your reminder?", "Aapka reminder cancel karun?")
        "all" -> t("Cancel all your reminders?", "Saare reminders cancel karun?")
        else -> t("Cancel your reminder about $which?", "$which wala reminder cancel karun?")
    }
    fun closeAll() = t("Close every app, Maps too?", "Saare apps band kar doon, Maps bhi?")
    fun yes() = t("Yes", "Haan")
    fun no() = t("No", "Nahi")
}

/**
 * Settings the chat model may not change alone (team meg): turning off her chat leaves the driver with quick commands only, a wake
 * phrase or her voice changes how she is called and heard, and the data source changes what the car shows. The driver's own words
 * for the same setting need no question.
 */
internal object PrefAsks {
    fun risky(key: String) = key == "chat" || key == "voice" || key == "source" || key == "hearing" || key == "wake"

    fun said(c: MegCommand.SetPref, heard: String): Boolean = (LocalGrammar.parse(heard)?.command as? MegCommand.SetPref)?.key == c.key

    fun ask(c: MegCommand.SetPref, lang: Lang): String {
        val spec = PrefTable.of(c.key)
        val what = spec?.say ?: c.key
        val label = spec?.option(c.option)?.label ?: c.option
        return if (lang == Lang.En) "Set ${what.removePrefix("the ")} to $label? You didn't ask for that." else
            "${what.removePrefix("the ")} ko $label kar doon? Aapne yeh nahi kaha tha."
    }
}
