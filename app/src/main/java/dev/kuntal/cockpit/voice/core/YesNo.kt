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

    /** The words of a refusal that no place's name is given with after a "no" ("no, not going"). */
    fun refuses(word: String): Boolean = word != "no" && word in SAYS_NO

    /** "No leave me alone", "nahi chhodo na": a no first and no yes after it. For when what follows is no name and no command. */
    fun turned(text: String): Boolean =
        LocalGrammar.normalize(text).let { s -> leads(s) && LocalGrammar.parseAnswer(s.substringAfter(' ', "")) != MegCommand.Yes }

    private val NO = WordRule.words("no nope nah nahi nahin नहीं नही")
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
        fun says(label: String) = LocalGrammar.normalize(label).let { l -> l.isNotEmpty() && (s == l || rest == l || KEEP.matches(s) && "keep" in l) }
        return when {
            // "yes keep it" to "delete your last trip for good?" keeps it
            says(c.no) -> MegCommand.No
            says(c.yes) || rest != null && calls(c.then, rest) -> MegCommand.Yes
            else -> a
        }
    }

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
    /** "Cancel" calls all of it off; a no only what was asked. */
    val calledOff: Boolean get() = LocalGrammar.parseAnswer(text) == MegCommand.Cancel

    /** [after] once "which Rahul?" is settled: the message to "Rahul" goes to the Rahul chosen, not to a second question. */
    fun settled(after: List<MegCommand>, ctx: PlanContext): List<MegCommand> {
        val c = (q as? Question.PickContact)?.let { ContactPick.chosen(it, LocalGrammar.parseAnswer(text), text) } ?: return after
        return after.map { cmd ->
            val (found, body) = messageOf(cmd)?.let { MessageText.of(it, ctx.contacts()) } ?: return@map cmd
            if (found.size > 1 && c in found) MessageTo(c, body, whatsApp = cmd is WhatsAppSay) else cmd
        }
    }

    /** [after] when the question was turned down: nothing is written to the person who is not to be called. */
    fun refused(after: List<MegCommand>, ctx: PlanContext): List<MegCommand> {
        val who = asked(ctx).ifEmpty { return after }
        return after.filterNot { cmd ->
            val to = if (cmd is MessageTo) listOf(cmd.contact) else messageOf(cmd)?.let { MessageText.of(it, ctx.contacts()).first }.orEmpty()
            to.any { it in who }
        }
    }

    /** Who the question was about. */
    private fun asked(ctx: PlanContext): List<Contact> = when {
        q is Question.PickContact -> q.contacts
        q is Question.PickNumber -> listOf(q.contact)
        q is Question.Confirm && q.then is MegCommand.Call -> ContactMatch.match(SpokenNumberType.after(q.then.name)?.first ?: q.then.name, ctx.contacts())
        else -> emptyList()
    }

    private fun messageOf(c: MegCommand): MegCommand.Message? = (c as? WhatsAppSay)?.message ?: c as? MegCommand.Message
}
