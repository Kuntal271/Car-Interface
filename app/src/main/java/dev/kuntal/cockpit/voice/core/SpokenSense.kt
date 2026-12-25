package dev.kuntal.cockpit.voice.core

/*
 * What the driver means around a command: that they do NOT want it ([Negation]), that they changed their mind half way
 * ([Correction]), and a yes or a no said with a word more ([Answers]). Pure, and asked in one place each, so a phrase rule never has to
 * think of them.
 */

/**
 * "Gaana mat bajao", "don't call Rahul", "phone mat karo mom ko": a command turned down does nothing. [LocalGrammar] asks here once, for
 * the whole sentence and for each part of a several-part one, so no rule can carry out what was refused (or search for "gaana mat").
 */
internal object Negation {
    /** Whether [s] (normalised) says not to. */
    fun refuses(s: String): Boolean = when {
        // "Play Dil Nahi Lagta", "play Mat Jao": after "play" it is a song's name, unless it goes "play mat karo".
        s.startsWith("play ") -> s.startsWith("play mat ")
        else -> EN.containsMatchIn(s) || HI.containsMatchIn(s)
    }

    /**
     * Commands that are said with a "no" in them and mean something all the same: "don't play this again" (a dislike), "don't use apps
     * while driving" (a setting), "never go to
     * standby" (a setting's choice), and the words of a message or a note ("tell Mom don't wait"). A new setting of that kind goes here.
     */
    fun meansIt(c: MegCommand): Boolean = when (c) {
        MegCommand.Cancel, is MegCommand.Message, is WhatsAppSay, is MegCommand.Remember, is MegCommand.Recall, is MegCommand.Forget,
        is MegCommand.ScreenSwitch, is MegCommand.SetPref, is MegCommand.StepPref -> true
        is MegCommand.Control -> c.ctl == MediaCtl.Like(false)
        // "I don't want to go via Silk Board any more, take it out": a stop off, still only a guess
        is MegCommand.Loose -> c.guess is MegCommand.RemoveStop
        else -> false
    }

    private val EN = Regex(
        "^(?:i said |no |please )?(?:don t|dont|do not|never|no need to|you don t need to|there s no need to|i (?:don t|dont|do not) want(?: you)? to) ",
    )
    private const val VERB = "(?:kar|karo|karna|kariye|kijiye|bajao|bajana|chalao|chalana|lagao|lagana|sunao|sunana|chalo|chalna|jao|jaana|jana|kholo|" +
        "kholna|dikhao|bolo|bhejo|bhejna|band|roko|hatao|badhao|badlo|call|phone|do|dena|chahiye|करो|करना|बजाओ|चलाओ|लगाओ|चलो|जाना|खोलो|चाहिए)"
    /** "mat bajao", "band mat karo", "bajao mat", "airport nahi jaana". Not "nahi, airport chalo", where the no is about what came before. */
    private val HI = Regex("(?:^| )(?:mat|nahi|nahin|मत|नहीं) $VERB(?: |$)|(?:^| )$VERB (?:mat|मत)(?: |$)")
}

/**
 * "Navigate to the airport, no wait, the railway station": the last thing said is what is meant. The glued sentence is never carried
 * out: with nothing clear after the correction the whole of it is the chat's.
 */
internal object Correction {
    /** [command]: what is meant now; null when the driver changed their mind but it is not clear to what. */
    class Meant(val command: MegCommand?)

    /** Null when [s] corrects nothing. [parse] is the grammar's, for one command. */
    fun of(s: String, parse: (String) -> MegCommand?): Meant? {
        LEAD.matchEntire(s)?.groupValues?.get(1)?.let { rest -> if (LocalGrammar.commandLike(rest)) return Meant(parse(rest)) }
        return middle(STRONG, s, sure = true, parse) ?: middle(WEAK, s, sure = false, parse)
    }

    private fun middle(rx: Regex, s: String, sure: Boolean, parse: (String) -> MegCommand?): Meant? {
        val m = rx.findAll(s).lastOrNull() ?: return null
        val before = s.substring(0, m.range.first)
        val after = s.substring(m.range.last + 1).trim()
        // "house no 5", "block no c": a number, not a change of mind; "outer ring road no hosur road" and "MG road sorry ..." are one
        if (!sure && m.value.trim() == "no" && numbered(before, after)) return null
        val first = parse(before)?.takeIf { it is MegCommand.Navigate || it is MegCommand.Call || it is MegCommand.PlayMusic } ?: return null
        val name = after.removePrefix("to ").removePrefix("the ").trim()
        return when {
            Negation.refuses(after) -> Meant(null)
            LocalGrammar.commandLike(after) -> Meant(parse(after))
            // "play Sorry Not Sorry", "play Say No More": without a second command a weak "no" is part of a song's name
            first is MegCommand.PlayMusic -> if (sure) Meant(MegCommand.PlayMusic(name)) else null
            first is MegCommand.Navigate -> Meant(parse("navigate to $name"))
            else -> Meant(parse("call $name"))
        }
    }

    private fun numbered(before: String, after: String): Boolean =
        after.first().isDigit() || before.substringAfterLast(' ') in NUMBERED && NUMBER_NEXT.containsMatchIn(after)

    private val NUMBER_NEXT = Regex("^(?:[a-z]|[a-z]?\\d\\w*|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|" +
        "ek|do|teen|char|chaar|paanch)(?: |$)")
    private val LEAD = Regex("^(?:nahi nahi|no no|no wait|wait no|nahi|nahin|no|नहीं) (.+)$")
    private val STRONG = Regex(" (?:oh )?(?:no wait|wait no|no no|nahi nahi|i mean|i meant|actually no)(?= )")
    private val WEAK = Regex(" (?:sorry|no|nahi|nahin|actually)(?= )")
    private val NUMBERED = setOf(
        "house", "flat", "plot", "door", "gate", "sector", "road", "shop", "platform", "street", "room", "building", "phase", "block", "ward", "bus",
    )
}

/** A yes or a no with a word more, and a choice said after a "no": answers to a question she asked. */
internal object Answers {
    /** The driver calls it off: never the answer itself, not even while dictating a message ("cancel that"). */
    fun callsOff(s: String): Boolean = s in OFF

    /**
     * "No thanks", "nahi mat karo", "not now": every word says no. Not asked while a message is dictated: "no thanks" and "sorry" are
     * things people write.
     */
    fun no(s: String): Boolean = s in NO || s.split(' ').let { w -> w.first() in NO_FIRST && w.all { it in NO_REST } }

    /** Whether [text], understood as [a], turns [q] down. */
    fun turnsDown(q: Question, a: MegCommand?, text: String): Boolean =
        a == MegCommand.Cancel || a == MegCommand.No || LocalGrammar.normalize(text).let { s ->
            // a yes or no, or a place: "nahi abhi nahi", "no not today", "nahi jaana hai" answer both the same
            q !is Question.WriteMessage && no(s) ||
                (q is Question.Confirm || q == Question.Destination) && (Refusal.whole(s) || Refusal.ofThat(s))
        }

    /**
     * Which of [n] options was meant, said another way than its place or its name: "no, the second one", "I said Rahul Verma", "the last
     * one"; "the other one" and "not Sharma" when that leaves only one. [find] looks a name up among the options.
     */
    fun choice(n: Int, text: String, find: (String) -> Int?): Int? {
        val s = LocalGrammar.normalize(text)
        val said = insteadOf(s) ?: s
        fun index(of: String) = (LocalGrammar.parseAnswer(of) as? MegCommand.Pick)?.index?.takeIf { it < n } ?: find(of)
        val not = notThis(said)
        return when {
            said in OTHER -> 1.takeIf { n == 2 }
            said in LAST -> n - 1
            said in TWO -> 1.takeIf { n >= 2 }
            not != null -> index(not)?.let { i -> (0 until n).singleOrNull { it != i } }
            said != s -> index(said)
            else -> null
        }
    }

    /** [text] without the "actually", "neither" or "no" in front of a command of its own ("actually call Mom"); null when none is. */
    fun afterLead(text: String): String? = LocalGrammar.normalize(text).let { s -> s.replace(LEAD_IN, "").takeIf { it != s && it.isNotEmpty() } }

    /** "Yes do it", "haan kar do na": a yes, and nothing after it that takes it back ("yes stop", "okay wait"). */
    fun yes(s: String): Boolean = s in YES || s.split(' ').let { w -> w.first() in YES_FIRST && w.all { it in YES_REST } }

    /** "No, the second one", "I said Rahul Verma": the part that answers; null when nothing stands in front of it. */
    fun insteadOf(s: String): String? = INSTEAD.matchEntire(s)?.groupValues?.get(1)

    /** "Not the first one": which one it is not. */
    private fun notThis(s: String): String? = NOT_THIS.matchEntire(s)?.groupValues?.get(1)

    /** Only the name of a screen, no "open": the answer to a question of her chat ("home or the office?"), else that screen. */
    fun bareScreen(text: String, c: MegCommand?): Boolean = c is MegCommand.OpenScreen && Screens.find(LocalGrammar.normalize(text)) != null

    private val OFF = setOf(
        "cancel that", "cancel it", "cancel this", "cancel karo", "leave it", "leave that", "forget that", "stop it", "stop that", "don t send it",
        "dont send it", "do not send it", "don t send that", "don t send", "mat bhejo", "bhejo mat", "mat bhejna", "rehne do", "jaane do", "मत भेजो",
    )
    private val NO = setOf(
        "not", "not now", "not today", "not really", "never", "later", "maybe later", "baad mein", "abhi nahi", "nahi chahiye", "kahin nahi",
        "kisi ko nahi", "bas",
        "sorry", "nothing", "nowhere", "no one", "nobody", "none", "none of them", "neither", "koi nahi", "don t do it", "dont do it", "mat karna",
        "wrong", "that s wrong", "wrong one", "wrong person",
        "galat", "galat hai", "not him", "not her", "not that one", "woh nahi", "wo nahi",
    )
    private val NO_FIRST = setOf("no", "nope", "nah", "nahi", "nahin", "नहीं")
    private val NO_REST = NO_FIRST + setOf(
        "thanks", "thank", "you", "don", "t", "dont", "do", "not", "it", "that", "mat", "karo", "karna", "chahiye", "need", "leave", "now", "bas", "way",
        "please", "ji", "मत", "करो",
    )
    private val YES_FIRST = setOf("yes", "yeah", "yep", "yup", "sure", "haan", "han", "haa", "haanji", "ji", "correct", "right", "exactly",
        "wahi", "yahi", "हाँ", "हां", "जी")
    private val YES_REST = YES_FIRST + setOf(
        "do", "it", "that", "karo", "kar", "please", "go", "ahead", "bilkul", "theek", "thik", "hai", "ok", "okay", "right", "correct",
        "call", "him", "her", "wala", "wali", "करो", "कर", "दो",
    )
    private val YES = setOf("that s right", "that s correct", "that s him", "that s her", "that s the one", "sahi hai", "sahi", "यही", "वही")
    private val OTHER = setOf("the other one", "other one", "the other", "other", "the other guy", "doosra wala", "dusra wala", "doosre wala")
    private val LAST = setOf("the last one", "last one", "the last", "last", "aakhri", "aakhri wala", "aakhri wali", "akhri wala", "last wala")
    /** "दो" as she reads it. Only here: in an answer to a yes or no, "do" is part of a yes. */
    private val TWO = setOf("do", "do wala", "do wali", "number do", "do number")
    private val LEAD_IN = Regex("^(?:(?:no|nope|nah|nahi|nahin|नहीं|नही|neither|actually|arre|instead) )+")
    private val INSTEAD = Regex("^(?:(?:no|nahi|nahin|not that)(?: no| nahi)? )?(?:(?:i said|i meant|i mean|maine kaha|mera matlab) )?(.+)$")
    private val NOT_THIS = Regex("^not (?:the )?(.+?)(?: one)?$")
}

/** The song, the place and the person inside what was said: what the search and the phone book are given, or null when it names none. */
internal object SpokenNames {
    /** "Find a petrol pump" (on the way) is a stop at a petrol pump; "I am", "is there traffic" (on the way) is no stop at all. */
    fun stop(raw: String): String? {
        val q = raw.trim().replaceFirst(FINDING, "").trim()
        return q.takeIf { it.isNotEmpty() && it.split(' ').none { w -> w in NO_STOP } }
    }

    /** What "I need X" and "find X" look for near the car: not something to do ("to call Mom"), nor the driver's own ("my phone"). */
    fun nearby(q: String): Boolean = q.substringBefore(' ') !in NOT_NEAR_FIRST && q !in NOT_NEAR

    /** Who "call X" means: "Mom" in "karo Mom ko", "Mom again", "back Mom", "doctor" in "the doctor"; null for "ring road",
     *  "phone storage", "phone number of Rahul". */
    fun person(raw: String): String? {
        val m = CALL_VERB_FIRST.matchEntire(raw.trim())
        val q = (m?.groupValues?.get(1) ?: raw).trim().replaceFirst(CALL_LEAD, "").replace(CALL_TAIL, "").trim()
        return q.takeIf { it.isNotEmpty() && it.substringBefore(' ') !in NOT_A_PERSON }
    }

    /** How to drive ("jaldi chalo", "seedha chalo"), not where to. */
    fun manner(place: String): Boolean = place.split(' ').all { it in MANNER }

    /** Things people set or drive with a verb that also plays a song: "alarm lagao", "gaadi dheere chalao". She has no alarms: the chat says so. */
    fun notASong(q: String): Boolean = q.split(' ').any { it in NOT_SONGS } || elsewhere(q) || MorePhrases.another(q)

    /** "Play Arijit on Spotify": another music app, which she cannot search. */
    fun elsewhere(s: String): Boolean = ELSEWHERE.containsMatchIn(s)

    private val FINDING = Regex(
        "^(?:(?:find|search for|look for|get|is there|are there|do we have|stop at|stop for) )(?:me )?(?:a |an |any |some |the |koi |ek )?",
    )
    private val NO_STOP = setOf(
        "i", "am", "m", "we", "is", "are", "was", "traffic", "what", "who", "how", "light", "signal", "hoon", "hun", "hain", "hai", "tha", "jam",
        "there", "it", "he", "she", "they",
    )
    private val NOT_NEAR_FIRST = setOf("to", "you", "my", "your", "it", "him", "her", "them", "out", "this", "that")
    private val NOT_NEAR = setOf("help", "break", "a break", "rest", "sleep", "song", "songs", "music", "gaana", "time", "a minute", "minute")
    private val CALL_VERB_FIRST = Regex("^(?:karo|kar do|lagao|laga do|milao|mila do) (.+?)(?: ko| को)?$")
    private val CALL_LEAD = Regex("^(?:back |up )?(?:my |the )?")
    private val CALL_TAIL = Regex(" (?:again|back|once more|one more time|phir se|dobara|on speaker(?: ?phone)?|on the speaker)$")
    private val NOT_A_PERSON = setOf(
        "road", "tone", "kaat", "kat", "kaato", "cut", "storage", "number", "battery", "charger", "settings", "case", "cover", "ka", "ki", "ke", "se",
        "bluetooth", "log", "history", "band", "rakho", "rakh", "uthao", "me", "him", "her", "them", "us",
    )
    private val MANNER = setOf(
        "jaldi", "dheere", "dhire", "tez", "aage", "peeche", "seedha", "seedhe", "wahan", "yahan", "udhar", "idhar", "chalo", "chal", "thoda", "aur", "zara",
        "aaram", "se", "saath", "ab", "abhi", "bas", "left", "right", "next song", "धीरे", "जल्दी", "आगे",
    )
    private val NOT_SONGS = setOf(
        "alarm", "timer", "reminder", "gaadi", "gadi", "gear", "brake", "brakes", "handbrake", "clutch", "seatbelt", "belt", "अलार्म", "टाइमर", "गाड़ी",
        // "speed limit 60 pe laga do", "daftar ka rasta laga do": a limit and a road are set, never played
        "rasta", "raasta", "rastaa", "route", "limit", "रास्ता",
    )
    /** Another music app: playing it on YouTube Music, with the app's name in the search, is not what was asked. */
    private val ELSEWHERE = Regex(
        "(?:^| )on (?:spotify|gaana|jio ?saavn|saavn|wynk|apple music|amazon music|hungama)$|^(?:spotify|jio ?saavn|saavn|wynk) (?:pe|par|mein) ",
    )
}
