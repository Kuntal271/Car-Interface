package dev.kuntal.cockpit.voice.core

/*
 * Answers said in more words than a yes or a no: "haan chalo", "yes delete it", "nahi abhi nahi", "keep it" (the card's own label),
 * and which of several people was meant. Pure.
 */

/** A refusal with a word or two around it, which names no place and no person: "no not today", "nahi baad mein", "nahi bhai". */
internal object Refusal {
    /** Every word of [s] (normalised) refuses, puts off or is said to somebody, and one of them says no: "holiday" alone is not one. */
    fun whole(s: String): Boolean = s.split(' ').let { w -> w.any { it in SAYS_NO } && w.all { it in SAYS_NO || it in AROUND } }

    /** [s] begins with a no, whatever comes after it. */
    fun leads(s: String): Boolean = s.substringBefore(' ') in NO

    /** [s] says no and names what is not to be done: "nahi jaana hai", "no, don't call him". */
    fun ofThat(s: String): Boolean = leads(s) && Negation.refuses(s) && !command(s)

    /** "Nahi, call Rohit", "nahi, chalo airport": the no answers her, and what follows is a command of its own, not what is refused. */
    fun command(s: String): Boolean {
        val rest = Answers.afterLead(s) ?: return false
        val refused = Negation.refuses(rest) || rest.split(' ').take(2).any { it in NOT_TO_DO } || Agreed.yes("yes $rest")
        return !refused && (LocalGrammar.parse(rest) != null || Instead.chalo(rest) != null)
    }

    /** The words of a refusal that no place's name is given with after a "no" ("no, not going"). */
    fun refuses(word: String): Boolean = word != "no" && word in SAYS_NO

    /** "No leave me alone", "nahi chhodo na": a no first and no yes after it. For when what follows is no name and no command. */
    fun turned(text: String): Boolean =
        LocalGrammar.normalize(text).let { s -> leads(s) && LocalGrammar.parseAnswer(s.substringAfter(' ', "")) != MegCommand.Yes }

    private val NO = WordRule.words("no nope nah nahi nahin नहीं नही")
    /** "Nahi call karna", "nahi jaana": the verb as it is refused; one that is asked for is "karo" or "chalo". */
    private val NOT_TO_DO = WordRule.words("karna karni jaana jana chalna chalana bajana lagana kholna bhejna sunana dena chahiye करना जाना चाहिए")
    private val SAYS_NO = NO + WordRule.words("not never later baad mat मत बाद")
    /** Each of them can stand in a place's name ("the Holiday Inn", "Good Shepherd Hospital"), so only a sentence of nothing else counts. */
    private val AROUND = WordRule.words(
        "abhi ab now today tonight tomorrow aaj kal parso mein me main zaroorat zarurat jarurat need needed necessary good holiday chhutti chutti " +
            "bhai bhaiya yaar ji meg please na thanks thank you please of course absolutely really just it that this is hai do don t dont karo " +
            "karna rehne rahne rehna de leave forget chahiye bas way right time then maybe अभी आज कल",
    )
}

/** A yes with the verb of the question in it ("X chalein?" "haan chalo"). */
internal object Agreed {
    private const val WORD = "(?:yes|yeah|yep|yup|sure|haan|han|haa|haanji|ji|bilkul|absolutely|definitely|certainly|of course|theek hai|thik hai|" +
        "हाँ|हां|जी|ठीक है)"
    /** "Ok" also begins a command ("ok call ... Rahul"), so it agrees only with a verb that nothing can follow. */
    private const val OK = "(?:ok|okay)"
    private const val TO = "(?:bhai|bhaiya|yaar|ji|please|na|ab|then|now)"
    private const val WHAT = "(?:isko|usko|ise|use|unko|unhe|woh|wo|navigation|trip) "
    /** The acts asked about; no verb that stops, waits or changes ("yes stop", "haan ruko", "yes but change it") is one. */
    private const val EN = "(?:do it|do that|go ahead|go for it|let s go|lets go|let s do it|start it|start navigation|start the navigation|" +
        "(?:call|delete|reset|send|save|log|add|remove|find|show|play|forget|end|close|write|replace) (?:it|that|this|him|her|them))"
    /** Whole only after a real yes: on their own they are how a command begins. */
    private const val EN_OPEN = "(?:go|start|navigate|call|delete|reset|send|save|add|remove|forget)"
    private const val HI = "(?:chalo|chalte hain|chalein|chaliye|le chalo|lagao|laga do|uda do|udao|hata do|hatao|mita do|mitao|jod do|jodo|" +
        "dhoondo|dhundo|dhoondho|dhundho|dhoondh do|dhund do|bhejo|bhej do|likho|likh do|milao|mila do|dikhao|dikha do|badlo|badal do|bhula do|" +
        "(?:(?:band|shuru|start|delete|reset|call|phone|save|add|log|remove|send) )?(?:karo|kar do|kar de|kardo|kijiye)|" +
        "(?:call|phone) (?:lagao|laga do)|चलो|लगाओ|लगा दो|करो|कर दो|हटा दो)"

    private val YES = Regex("^(?:$WORD (?:$TO )*)+(?:(?:$WHAT)?(?:$EN|$EN_OPEN|$HI) )?(?:$TO )*$")
    private val OKAY = Regex("^(?:$OK (?:$TO )*)+(?:(?:$WHAT)?(?:$EN|$HI) )(?:$TO )*$")
    private val LEAD = Regex("^(?:(?:$WORD|$OK) (?:$TO )*)+")

    /** Read from what was said, not from the normalised words: those lose the "okay" in front. */
    fun yes(text: String): Boolean = plain(text).let { YES.matches(it) || OKAY.matches(it) }

    /** What follows the yes ("yes call Aarav"); null when no yes leads or nothing follows it. */
    fun rest(text: String): String? = plain(text).let { s -> s.replaceFirst(LEAD, "").trim().takeIf { it.isNotEmpty() && it != s.trim() } }

    /** Each word with a space after it, without her name. */
    private fun plain(text: String): String =
        text.lowercase().split(NOT_A_LETTER).filter { it.isNotEmpty() && it !in HER }.joinToString("") { "$it " }

    private val HER = setOf("hey", "meg", "मेग")
    private val NOT_A_LETTER = Regex("[^\\p{L}\\p{M}\\p{N}]+")
}

/** The answer to a yes-or-no question, read with the question at hand: its cards' own words, and the person it is about. */
internal object ConfirmWords {
    /** Yes or No when [text] says so in this question's words, else [a] as the grammar read it. */
    fun read(c: Question.Confirm, a: MegCommand?, text: String): MegCommand? {
        val s = LocalGrammar.normalize(text)
        val rest = Agreed.rest(text)
        val keep = KEEP.matches(s)
        fun says(label: String) = LocalGrammar.normalize(label).let { l -> l.isNotEmpty() && (s == l || rest == l) }
        return when {
            keep && "keep" in LocalGrammar.normalize(c.yes) -> MegCommand.Yes
            // "yes keep it", "haan rakho" to "delete your last trip for good?" keeps it, whatever the card says ("Rehne do")
            says(c.no) || keep && loses(c.then) -> MegCommand.No
            says(c.yes) || rest != null && calls(c.then, rest) -> MegCommand.Yes
            else -> a
        }
    }

    /** Neither a yes nor a no, but what the driver wants instead: the kind of help offered by its own words, another place or person. */
    fun instead(c: Question.Confirm, text: String, ctx: PlanContext): Outcome? =
        RoadHelpPlan.answer(c.then, text, ctx) ?: Instead.of(c.then, text, ctx)?.let { Planner.plan(it, ctx) }

    /** Neither yes nor no nor a command: a no with talk after it leaves it be, anything else is asked again. */
    fun neither(c: Question.Confirm, text: String, lang: Lang): Outcome {
        val r = Replies(lang)
        return if (Refusal.turned(text)) Outcome.Say(r.okayLeftIt()) else Outcome.Ask(RoutineReplies(lang).yesOrNo(), r.hintYesNo(), c)
    }

    /** "Yes call Aarav" to "Call Aarav Mehta?". */
    private fun calls(then: MegCommand, rest: String): Boolean {
        val said = LocalGrammar.parse(rest)?.command as? MegCommand.Call ?: return false
        return then is MegCommand.Call && ContactMatch.match(said.name, listOf(Contact(then.name, listOf(PhoneNumber("", NumberType.Mobile))))).isNotEmpty()
    }

    /** Whether a yes to [then] takes away something the driver has. */
    private fun loses(then: MegCommand): Boolean = when (then) {
        is MegCommand.ResetTrip, is MegCommand.ForgetRecents, is MegCommand.SaveHere, is MegCommand.Forget, is MegCommand.CancelReminder,
        is MegCommand.RemoveStop -> true
        is MegCommand.EditHome -> then.op == HomeOp.Reset
        is MegCommand.Cockpit -> then.act != CockpitAct.KeepArea
        else -> false
    }

    private val KEEP = Regex("^(?:(?:yes|haan|han|ji) )?(?:keep|keep it|keep that|keep them|rakho|rakh lo|rakh do)$")
}

/** Which of several people "which Rahul?" was answered with. */
internal object ContactPick {
    /**
     * A place ("first", "the last one") is one of the cards on the screen; a name may be anyone's of that name, the fourth's too. Null
     * when it is not clear.
     */
    fun chosen(q: Question.PickContact, a: MegCommand?, text: String): Contact? {
        val all = q.contacts
        val cards = all.size.coerceAtMost(Planner.MAX_CHOICES)
        return (a as? MegCommand.Pick)?.let { p -> all.take(cards).getOrNull(p.index) }
            ?: Answers.choice(cards, text) { s -> ContactMatch.match(s, all).singleOrNull()?.let(all::indexOf) }?.let { all[it] }
            ?: ContactMatch.match(text, all).singleOrNull()
    }
}

/** What an answer means for the rest of the request it was part of ([Compound.then]). */
internal class Answered(private val q: Question, private val text: String) {
    /** "Cancel" and "nahi, rehne do" call all of it off; a no, with a reason or without, only what was asked. */
    val calledOff: Boolean get() = LocalGrammar.normalize(text).let { s ->
        listOf(s, s.replace(NO_FIRST, "")).any { LocalGrammar.parseAnswer(it) == MegCommand.Cancel } || ALL_OF_IT.containsMatchIn(s)
    }

    /**
     * [after] once the question is settled, with [first] what that came to: the message to "Rahul" goes to the Rahul chosen, not to a
     * second question, and with somebody else called ("Ankit Rao?" "no, Rohit") to them.
     */
    fun settled(first: Outcome, after: List<MegCommand>, ctx: PlanContext): List<MegCommand> {
        val c = (q as? Question.PickContact)?.let { ContactPick.chosen(it, LocalGrammar.parseAnswer(text), text) }
            ?: return if (callsAnother(first, ctx)) redirected(after, ctx) else after
        return after.map { cmd ->
            val (found, body) = messageOf(cmd)?.let { MessageText.of(it, ctx.contacts()) } ?: return@map cmd
            if (found.size > 1 && c in found) MessageTo(c, body, whatsApp = cmd is WhatsAppSay) else cmd
        }
    }

    /** [after] when the question was turned down: nothing is written to the person who is not to be called. */
    fun refused(after: List<MegCommand>, ctx: PlanContext): List<MegCommand> {
        val who = asked(q, ctx).ifEmpty { return after }
        return after.filterNot { cmd -> written(cmd, ctx)?.first.orEmpty().any { it in who } }
    }

    /** Whether [first] calls, or asks about calling, somebody the question was not about. */
    private fun callsAnother(first: Outcome, ctx: PlanContext): Boolean {
        val who = asked(q, ctx).ifEmpty { return false }
        return when (first) {
            is Outcome.Done -> first.effects.any { e -> e is Effect.Call && who.none { c -> c.numbers.any { it.number == e.number } } }
            is Outcome.Ask -> asked(first.question, ctx).let { now -> now.isNotEmpty() && now.none { it in who } }
            else -> false
        }
    }

    /** [after] with the messages to the person turned down made out to the one named instead; without them when that is no contact. */
    private fun redirected(after: List<MegCommand>, ctx: PlanContext): List<MegCommand> {
        val who = asked(q, ctx)
        val name = calledInstead(ctx)?.let { saved(it.name, ctx) }
        return after.mapNotNull { cmd ->
            val (to, body) = written(cmd, ctx) ?: return@mapNotNull cmd
            val message = name?.let { MegCommand.Message(body, it) }
            when {
                to.none { it in who } -> cmd
                message != null && (cmd is WhatsAppSay || cmd is MessageTo && cmd.whatsApp) -> WhatsAppSay(message)
                else -> message
            }
        }
    }

    /** The call the answer asked for, read as [Planner.answer] reads it. */
    private fun calledInstead(ctx: PlanContext): MegCommand.Call? =
        ((q as? Question.Confirm)?.let { Instead.of(it.then, text, ctx) } ?: LocalGrammar.parse(text)?.command
            ?: Answers.afterLead(text)?.let { LocalGrammar.parse(it)?.command }) as? MegCommand.Call

    /** Who [question] is about calling. */
    private fun asked(question: Question, ctx: PlanContext): List<Contact> = when {
        question is Question.PickContact -> question.contacts
        question is Question.PickNumber -> listOf(question.contact)
        question is Question.Confirm && question.then is MegCommand.Call -> known(question.then.name, ctx)
        else -> emptyList()
    }

    private fun known(name: String, ctx: PlanContext): List<Contact> = saved(name, ctx)?.let { ContactMatch.match(it, ctx.contacts()) }.orEmpty()

    /** [name] as the phone book has it, without the kind of number after it ("ankit rao mobile"); null when it has none. */
    private fun saved(name: String, ctx: PlanContext): String? =
        listOfNotNull(name, SpokenNumberType.after(name)?.first).firstOrNull { ContactMatch.match(it, ctx.contacts()).isNotEmpty() }

    /** Who [cmd] writes to, and what; null when it is no message. */
    private fun written(cmd: MegCommand, ctx: PlanContext): Pair<List<Contact>, String>? =
        if (cmd is MessageTo) listOf(cmd.contact) to cmd.body else messageOf(cmd)?.let { MessageText.of(it, ctx.contacts()) }

    private fun messageOf(c: MegCommand): MegCommand.Message? = (c as? WhatsAppSay)?.message ?: c as? MegCommand.Message

    private companion object {
        val NO_FIRST = Regex("^(?:(?:no|nope|nah|nahi|nahin|नहीं|नही|bhai|bhaiya|yaar|ji|please) )+")
        /** "Nahi sab cancel karo", "no, don't do anything". */
        val ALL_OF_IT = Regex("(?:^| )(?:(?<!don t |dont |not |mat )cancel(?! mat)|(?:don t|dont|do not) do anything|kuch (?:bhi )?(?:mat|nahi))(?: |$)")
    }
}
