package dev.kuntal.cockpit.voice.core

/*
 * Two levels of sure (the lead's rule after qa-voice's second score, 79 to 95).
 *
 * SURE: the whole sentence is a command she knows, said as one, nothing left over. She acts, as always.
 * LOOSE: a command caught by a word or two inside a longer sentence. It comes back as [MegCommand.Loose] and never acts by itself:
 * with the network the chat reads the whole sentence and acts through its forms; without, she asks one short question ("Navigate
 * to Goa?") and acts only on a yes ([LooseAsk]). Anything that starts, ends or changes a route or its stops, calls, sends or deletes
 * is at least LOOSE unless its wording is SURE, and talk reported from someone else ("he said", "usko") is never even that. A guess
 * that is not a plausible place, person or time ("be late", "bhi goa", "sugar") is not made at all.
 *
 * Which rules are SURE was judged by the traps I could write against them, not by the phrase lists: a rule stays SURE only when no
 * ordinary sentence hits it by accident. [early] runs before the apps to close and Home's layout; [late] only when no other rule took
 * the sentence.
 */
object LoosePhrases {
    /** A "don't" that is no refusal, put as the command it is: "don't let me forget the cake at 5:30" is a reminder. */
    fun reword(s: String): String = REWORDS.firstNotNullOfOrNull { (rx, to) -> rx.matchEntire(s)?.let { m -> to(m.groupValues[1]) } } ?: s

    private val REWORDS: List<Pair<Regex, (String) -> String?>> = listOf(
        Regex("^(?:don t|dont|do not) let me forget (?:to |about )?(.+)$") to ::timed,
        Regex("^make sure i (?:don t|dont|do not) forget (?:to |about )?(.+)$") to ::timed,
        Regex("^((?:in|after|at) .+)$") to ::timeFirst,
        // the same plain command with its words the other way round
        Regex("^(.+ (?:jaana|jana) hai) (?:mujhe|humein|hume)$") to { x -> x },
        Regex("^(?:delete|remove) the (trip) i (?:just|ve just) (?:finished|made|did|took)$") to { x -> "delete the last $x" },
    )

    /** "Remind me [x]" when [x] says when; without a time it stays as said (the chat keeps it as a note). */
    private fun timed(x: String): String? = "remind me $x".takeIf { (ReminderPhrases.parse(it) as? MegCommand.SetReminder)?.time != null }

    /** "In 20 minutes tell me to call the plumber", "at nine tonight remind me to ...": the time first, then who is to be told. */
    private fun timeFirst(x: String): String? = TIME_FIRST.matchEntire(x)?.let { m -> timed("${m.groupValues[1]} to ${m.groupValues[2]}") }

    private val TIME_FIRST = Regex("^(.+?) (?:tell|remind|ping|nudge) me (?:to |about )?(.+)$")

    /** A guess is made from a sentence, never from a paragraph (and a 2,000 letter "word" costs nothing). */
    private const val MAX_CHARS = 200

    fun early(s: String): MegCommand? = if (s.length > MAX_CHARS || Reported.talk(s)) null else LooseRoute.early(s)

    fun late(s: String): MegCommand? =
        if (s.length > MAX_CHARS || Reported.talk(s)) null else reminder(s) ?: LooseRoute.addStop(s) ?: stopNavigation(s) ?: goTo(s) ?: LooseEveryday.parse(s)

    /** "Get me to the domestic terminal", "head to Indiranagar": a place said after a verb of going, in a sentence: LOOSE. */
    private val GO_TO = Regex("^(?:get me to|get us to|head to|drive me to|drive us to|take us to|let s go to|lets go to|let s head to|" +
        "we re going to|i need to get to|i need to go to) (?:the )?(.+)$")

    private fun goTo(s: String): MegCommand? = GO_TO.matchEntire(s)?.groupValues?.get(1)?.let(Plausible::bare)
        ?.takeIf { Plausible.place(it) }?.let { MegCommand.Loose(MegCommand.Navigate(it)) }

    /** "We are done driving there, stop the directions": the end of a longer sentence: LOOSE; a question about it is not one. */
    private val STOP_NAV = Regex("^(?!how |what |why |when |can |could |should |do |does |is |will )(?:.+ )(?:stop|end|cancel|kill) (?:the )?" +
        "(?:directions|navigation|route)$")

    private fun stopNavigation(s: String): MegCommand? = if (STOP_NAV.matches(s)) MegCommand.Loose(MegCommand.StopNavigation) else null

    // ---- a reminder without "remind me": SURE (it changes no route, sends and deletes nothing) and only with a time ----

    private val REMIND_EN = Regex("^(?:wake me up|ping me|nudge me|alert me|give me a nudge|give me a shout|give me a reminder) " +
        "(?:to |about |for )?(.+)$")
    private val REMIND_HI = Regex("^(.+?) (?:bata dena|batana|bolna|bol dena|yaad kara dena|yaad karana|alert karna|alert kar dena) ?(.*)$")

    private fun reminder(s: String): MegCommand? {
        val asked = REMIND_EN.matchEntire(s)?.let { "remind me " + it.groupValues[1] }
            ?: REMIND_HI.matchEntire(s)?.let { "${it.groupValues[1]} yaad dilana ${it.groupValues[2]}".trim() } ?: return null
        return (ReminderPhrases.parse(asked) as? MegCommand.SetReminder)?.takeIf { it.time != null }
    }
}

/** Calls, messages, music, the volume and notes said loosely. A call or a message is LOOSE; music, the volume and a note are SURE. */
object LooseEveryday {
    /** "Papa ko zara phone laga": a call said loosely (the plain "X ko call karo" is SURE in [LocalGrammar]). */
    private val CALL_HI = Regex("^(.+?) ko (?:zara |jara |ek |abhi |jaldi )?(?:phone|call|fone) (?:laga|lagao|laga do|laga de|milao|mila do|mila|" +
        "kar|kar de|karna)(?: na| zara| do)?$")
    private val CALL_EN = Regex("^get (?:my )?(.+?) on the (?:phone|line)$")
    private val TELL = Regex("^let ([a-z]+) know (?:that )?(.+)$|^tell ([a-z]+) (?:that )?((?:i|we) .+)$")
    private val WRITE_HI = Regex("^(.+?) ko (?:likh do|likh de|message kar do|msg kar do) (.+)$")
    private val PLAY = Regex("^(?:stick on|put on|throw on|chuck on|bang on|play me|get me) (?:some |a few |a bit of )?(.+?(?:songs|song|music|tracks|hits))$")
    private val NOTE = Regex("^(.+?) (?:remember it|remember that|remember this|yaad rakhna|yaad rakho|note it|note that)$")
    private val NEXT_ONE = Regex("^(?:ye|yeh|this) (?:wala|one) (?:nahi|not this) (?:agla|next)(?: wala| one)?$")

    fun parse(s: String): MegCommand? =
        call(s) ?: tell(s)
            ?: PLAY.matchEntire(s)?.let { MegCommand.PlayMusic(it.groupValues[1]) }
            ?: NOTE.matchEntire(s)?.let { MegCommand.Remember(it.groupValues[1]) }
            ?: NEXT_ONE.matchEntire(s)?.let { MegCommand.Loose(MegCommand.Media(MediaOp.Next)) }
            ?: LooseSound.volume(s)

    private fun call(s: String): MegCommand? {
        val who = (CALL_HI.matchEntire(s) ?: CALL_EN.matchEntire(s))?.groupValues?.get(1)?.let(::person) ?: return null
        return MegCommand.Loose(MegCommand.Call(who))
    }

    private fun tell(s: String): MegCommand? {
        val parts = TELL.matchEntire(s)?.groupValues?.drop(1)?.filter { it.isNotEmpty() }
            ?: WRITE_HI.matchEntire(s)?.groupValues?.drop(1) ?: return null
        val who = person(parts[0]) ?: return null
        return MegCommand.Loose(MegCommand.Message(parts[1], who))
    }

    /** A name to call or write to, or null: "him", "the kids", "everyone" name nobody in the phone book. */
    private fun person(raw: String): String? = raw.trim().removePrefix("my ").takeIf { it.isNotEmpty() && it.split(' ').none { w -> w in NOBODY } }

    private val NOBODY = WordRule.words("me us it him her them they everyone everybody kids children he she car meg usko unko isko use unhe")
}

/** The volume said in a sentence: SURE only when the sentence starts with the volume or a verb for it, and says which way. */
object LooseSound {
    private val SOUND = Regex("\\b(?:volume|awaaz|awaz|aawaz|sound)\\b")
    private val UP = Regex("\\b(?:up|raise|increase|badhao|badha do|tez karo|zyada karo|louder)\\b")
    private val DOWN = Regex("\\b(?:down|lower|reduce|decrease|kam karo|kam kar do|ghatao|ghata do|dheere karo|quieter|softer)\\b")
    /** "knock the volume down", "awaaz badhao"; not "the sound is up to the mark", "make a sound louder than that". */
    private val LEAD = WordRule.words("volume awaaz awaz aawaz knock turn bring crank pump thoda zara")
    private val ABOUT = Regex("\\b(?:is|was|are|than|like)\\b")

    fun volume(s: String): MegCommand? {
        if (!SOUND.containsMatchIn(s) || s.substringBefore(' ') !in LEAD || ABOUT.containsMatchIn(s)) return null
        val up = UP.containsMatchIn(s)
        return if (up == DOWN.containsMatchIn(s)) null else MegCommand.Volume(step = if (up) STEP else -STEP)
    }

    /** As "volume up" ([VolumePhrases]). */
    private const val STEP = 2
}

/** Talk reported from someone else, or about someone else: never a command of the driver's. */
object Reported {
    private val SAID = Regex(
        "\\b(?!(?:i|you|we|please|meg|what|just) )[a-z]+ (?:said|says|told|asked|wants|wanted)\\b|\\btold (?:him|her|them|me|us)\\b|" +
            "(?:^| )(?:usko|usne|unko|unhone|use|unhe|uski|uska) |\\b(?:bol raha tha|bol rahi thi|bola tha|keh raha tha|keh rahi thi|kaha tha)\\b|" +
            "\\b(?:he|she) (?:needs|has) to\\b|\\bif (?:he|she|they) asks?\\b|\\bhad to\\b|" +
            "\\b(?:aapko|aap ko|tumko|tumhe) (?:[a-z]+ ){0,3}ja+na\\b",
    )

    fun talk(s: String): Boolean = SAID.containsMatchIn(s)

    /**
     * What the chat asked for, when the driver's sentence was talk about someone ("he said cancel the route"): a change of the route is
     * then a guess however sure the chat is, so she asks before doing it. [heard] is the sentence as it was recognised.
     */
    fun careful(c: MegCommand, heard: String): MegCommand = if (route(c) && talk(LocalGrammar.normalize(heard))) MegCommand.Loose(c) else c

    private fun route(c: MegCommand): Boolean = when (c) {
        is MegCommand.Multi -> c.parts.any(::route)
        is MegCommand.Navigate, is MegCommand.AddStop, is MegCommand.RemoveStop, MegCommand.StopNavigation -> true
        else -> false
    }

    /**
     * "Tell her I said hi", said on its own: "her" is nobody in the phone book, and it is as often talk about someone. After a name
     * ("call Mom and tell her ...") the part is planned with that person ([Compound]), so only a whole sentence is left out.
     */
    fun aboutSomeone(c: MegCommand?): Boolean = c is MegCommand.Message && c.name == null && c.text.substringBefore(' ') in PRONOUN_LEAD

    private val PRONOUN_LEAD = setOf("him", "her", "them", "everyone", "everybody", "us")
}

/** Whether a guess is worth even asking about: a place, not a time, a feeling or someone's plan. */
object Plausible {
    private val NOT_A_PLACE = WordRule.words(
        "be bed have baby late rest sleep sone sona head they we he she it him her them us bhi yaar kal aaj parso tomorrow tonight later " +
            "soon movies usko unko use usne my your his our their thoda zara time minute minutes hours list friday meeting word good joke song gaana music",
    )
    private const val MAX_PLACE_WORDS = 5
    private val ADDRESS = WordRule.words("bhai bhaiya yaar zara jara please meg arre seedha seedhe भाई यार ज़रा जरा")

    /** [raw] without the words said to somebody in front of it: "bhai zara hebbal" is Hebbal, on every path that names a place. */
    fun bare(raw: String): String {
        val w = raw.trim().split(' ')
        return w.dropWhile { it in ADDRESS }.ifEmpty { w }.joinToString(" ")
    }

    /** No word of a plan, a feeling or a person in it. Any length and any figure: for a place said after a sure "go to". */
    fun named(q: String): Boolean = q.removePrefix("my ").split(' ').none { it in NOT_A_PLACE }

    /** A kind of place to stop at ("a petrol pump", "the ATM", "mithai ki dukaan", "Indian Oil"), not a thing ("sugar", "a joke"). */
    fun kind(q: String): Boolean =
        dev.kuntal.cockpit.data.PlaceQuery.of(q).kind || q.split(' ').any { it in PLACE_NOUNS } && place(q)

    private val PLACE_NOUNS = WordRule.words(
        "petrol pump oil hp shell bpcl iocl fuel cng cafe coffee atm bank medical pharmacy chemist store shop dukaan dukan dhaba hotel " +
            "restaurant hospital clinic mall parlour parlor station bakery mart bazaar market mandir temple toilet washroom dhaba " +
            "garage puncture showroom sweets mithai chai tea",
    )

    fun place(q: String): Boolean {
        val w = q.trim().split(' ').filter { it.isNotEmpty() }
        return w.isNotEmpty() && w.size <= MAX_PLACE_WORDS && w.none { it in NOT_A_PLACE } && w.none { it.toIntOrNull() != null }
    }
}
