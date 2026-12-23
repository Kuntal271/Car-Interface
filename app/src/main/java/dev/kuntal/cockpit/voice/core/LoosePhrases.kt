package dev.kuntal.cockpit.voice.core

/*
 * Kinds of wording the fixed rules missed (qa-voice's fourth set, 70 to 78): the same commands said the way drivers say them, not
 * the way a manual writes them. Each rule is a kind ("a stop taken out by its name", "a reminder without 'remind me'"), never one
 * sentence; each needs the words that make it clearly that command, and anything less goes to the chat. Pure: every rule is a test.
 *
 * [early] runs before the apps to close and the Home layout ("drop the coffee stop" is no app called "drop coffee"); [late] only
 * when no other rule took the sentence.
 */
object LoosePhrases {
    /**
     * A "don't" that is no refusal, put as the command it is: "don't let me forget the cake at 5:30" is a reminder, "I don't want
     * to go via Silk Board any more, take it out" a stop off the route.
     */
    fun reword(s: String): String = REWORDS.firstNotNullOfOrNull { (rx, to) -> rx.matchEntire(s)?.let { m -> to(m.groupValues[1]) } } ?: s

    private val REWORDS: List<Pair<Regex, (String) -> String?>> = listOf(
        Regex("^(?:don t|dont|do not) let me forget (?:to |about )?(.+)$") to ::timed,
        Regex("^make sure i (?:don t|dont|do not) forget (?:to |about )?(.+)$") to ::timed,
        Regex("^i (?:don t|dont|do not) want to (?:go|drive|stop) (?:via|through|at) (.+?)(?: any ?more)?(?: take it out| remove it| drop it| skip it)?$")
            to { x -> "remove the $x stop" },
    )

    /** "Remind me [x]" when [x] says when; without a time it stays as said (the chat keeps it as a note). */
    private fun timed(x: String): String? = "remind me $x".takeIf { (ReminderPhrases.parse(it) as? MegCommand.SetReminder)?.time != null }

    fun early(s: String): MegCommand? = LooseRoute.early(s)

    fun late(s: String): MegCommand? = reminder(s) ?: LooseRoute.addStop(s) ?: stopNavigation(s) ?: goTo(s) ?: everyday(s)

    /** "Get me to the domestic terminal", "head to Indiranagar", "let's go to the airport". */
    private val GO_TO = Regex("^(?:get me to|get us to|head to|drive me to|drive us to|take us to|let s go to|lets go to|let s head to|" +
        "we re going to|i need to get to|i need to go to) (?:the )?(.+)$")

    private fun goTo(s: String): MegCommand? = GO_TO.matchEntire(s)?.groupValues?.get(1)
        ?.takeIf { it.split(' ').size <= MAX_PLACE_WORDS }?.let { MegCommand.Navigate(it) }

    /** "We are done driving there, stop the directions": the end of a longer sentence; a question about it is not one. */
    private val STOP_NAV = Regex("^(?!how |what |why |when |can |could |should |do |does |is |will )(?:.+ )(?:stop|end|cancel|kill) (?:the )?" +
        "(?:directions|navigation|route)$")

    private fun stopNavigation(s: String): MegCommand? = if (STOP_NAV.matches(s)) MegCommand.StopNavigation else null

    // ---- a reminder without "remind me" ----

    private val REMIND_EN = Regex("^(?:wake me up|ping me|nudge me|alert me|don t let me forget|do not let me forget|make sure i remember|" +
        "give me a shout|tell me) (?:to |about |for )?(.+)$")
    private val REMIND_HI = Regex("^(.+?) (?:bata dena|batana|bolna|bol dena|yaad kara dena|yaad karana|alert karna|alert kar dena) ?(.*)$")

    /** Only with a time said: "tell me the score" is no reminder. */
    private fun reminder(s: String): MegCommand? {
        val asked = REMIND_EN.matchEntire(s)?.let { "remind me " + it.groupValues[1] }
            ?: REMIND_HI.matchEntire(s)?.let { "${it.groupValues[1]} yaad dilana ${it.groupValues[2]}".trim() } ?: return null
        return (ReminderPhrases.parse(asked) as? MegCommand.SetReminder)?.takeIf { it.time != null }
    }

    // ---- calls, messages, music, volume, notes ----

    private val CALL_HI = Regex("^(.+?) ko (?:zara |jara |ek |abhi |jaldi )?(?:phone|call|fone) (?:laga|lagao|laga do|laga de|milao|mila do|mila|" +
        "kar|kar de)(?: na| zara| do)?$")
    private val TELL = Regex("^let ([a-z]+) know (?:that )?(.+)$|^tell ([a-z]+) (?:that )?((?:i|we) .+)$")
    private val PLAY = Regex("^(?:stick on|put on|throw on|chuck on|bang on|play me|get me) (?:some |a few |a bit of )?(.+?(?:songs|song|music|tracks|hits))$")
    private val SOUND = Regex("\\b(?:volume|awaaz|awaz|aawaz|sound)\\b")
    private val UP = Regex("\\b(?:up|raise|increase|badhao|badha do|tez karo|zyada karo|louder)\\b")
    private val DOWN = Regex("\\b(?:down|lower|reduce|decrease|kam karo|kam kar do|ghatao|ghata do|dheere karo|quieter|softer)\\b")
    private val NOTE = Regex("^(.+?) (?:remember it|remember that|remember this|yaad rakhna|yaad rakho|note it|note that)$")

    private fun everyday(s: String): MegCommand? =
        CALL_HI.matchEntire(s)?.let { MegCommand.Call(it.groupValues[1].trim()) } ?: tell(s)
            ?: PLAY.matchEntire(s)?.let { MegCommand.PlayMusic(it.groupValues[1]) }
            ?: NOTE.matchEntire(s)?.let { MegCommand.Remember(it.groupValues[1]) } ?: volume(s)

    private fun tell(s: String): MegCommand? = TELL.matchEntire(s)?.let { m -> m.groupValues.drop(1).filter { it.isNotEmpty() } }
        ?.takeIf { it[0] !in NOT_A_PERSON }?.let { (who, what) -> MegCommand.Message(what, who) }

    /** A volume sentence starts with the volume or a verb for it: "knock the volume down", "awaaz badhao"; not "Handmaid, volume kam karo". */
    private val VOLUME_LEAD = WordRule.words("volume awaaz awaz aawaz sound knock turn bring put take crank pump make the a little bit thoda zara " +
        "please can could")

    private fun volume(s: String): MegCommand? {
        if (!SOUND.containsMatchIn(s) || s.substringBefore(' ') !in VOLUME_LEAD) return null
        val up = UP.containsMatchIn(s)
        val down = DOWN.containsMatchIn(s)
        return if (up == down) null else MegCommand.Volume(step = if (up) STEP else -STEP)
    }

    private val NOT_A_PERSON = setOf("me", "us", "it", "them", "everyone", "the car", "meg")
    private const val MAX_PLACE_WORDS = 5
    /** As "volume up" ([VolumePhrases]). */
    private const val STEP = 2
}

/** Stops by name or all at once, a stop said without "stop at", the map's area, its traffic, and recent places (qa-voice 71 to 76). */
object LooseRoute {
    fun early(s: String): MegCommand? = removeStop(s) ?: mapAct(s) ?: forgetRecents(s)

    // ---- stops ----

    private val STOP_ALL = Regex("^(?:remove|clear|delete|drop|cancel|skip) (?:all|all the|every|all my) stops?(?: from the route)?$|" +
        "^(?:saare|sare|sab|sabhi) stops? (?:hata do|hatao|nikaal do|nikal do|cancel karo|cancel kar do)$")
    private val STOP_NAMED = Regex("^(?:drop|remove|skip|delete|cancel|take off|take out|cut) (?:the |my )?(.+?) stop(?: from the route| please)?$|" +
        "^(.+?) (?:wala|wali|waala|vala) stop (?:hata do|hatao|nikaal do|nikal do|nikalo|cancel karo|cancel kar do|skip karo)$|" +
        "^(?:.* )?(?:go|going|drive|driving) (?:via|through) (.+?)(?: any ?more)? (?:take it out|remove it|drop it|skip it|cancel it)$")
    private val STOP_NEXT = Regex("^(?:.* )?stop (?:nikaal do|nikal do|nikaalo|nikalo|hata do|hatao)$")

    private fun removeStop(s: String): MegCommand? {
        if (STOP_ALL.matches(s)) return MegCommand.RemoveStop(all = true)
        STOP_NAMED.matchEntire(s)?.let { m ->
            val name = m.groupValues.drop(1).first { it.isNotEmpty() }.trim()
            return if (name in NOT_A_NAME) MegCommand.RemoveStop(next = name != "last") else MegCommand.RemoveStop(name = name)
        }
        return if (STOP_NEXT.matches(s)) MegCommand.RemoveStop() else null
    }

    private val NOT_A_NAME = setOf("next", "last", "this", "that", "the", "agla", "pichla", "yeh", "woh")

    private val ROUTE_WORD = Regex("\\b(?:route|way|drive|trip|stop)\\b")
    private val ADD_IN = Regex("^(?:.* )?(?:put|add|throw|pop|stick) (?:a|an|one|ek) (.+?) in(?: too| as well)?$")
    private val ADD_BEFORE = Regex("^(?:add|put in) (?:a |an )?(.+?) (?:before|on the way to|en route to|ahead of) (?:the )?.+$")
    private val ADD_HI = Regex("^(?:beech mein|beech me|bich mein|bich me|beech|raste mein|raaste mein|raste me|pehle) (?:ek |koi )?(.+?)" +
        "(?: bhi)?(?: (?:pe|par) (?:rukna hai|rukenge|ruk jaana|rukna)| (?:daal do|daalo|dalo|add karo|add kar do|jod do|jodo|laga do))$")
    private val ADD_NAMED = Regex("^(?:route|raste|rasta|raaste) (?:mein|me) (?:ek |koi )?stop (?:add karo|add kar do|daalo|daal do|jodo|lagao) (.+)$")

    fun addStop(s: String): MegCommand? {
        val q = ADD_NAMED.matchEntire(s)?.groupValues?.get(1) ?: ADD_HI.matchEntire(s)?.groupValues?.get(1)
            ?: ADD_BEFORE.matchEntire(s)?.groupValues?.get(1)
            ?: ADD_IN.matchEntire(s)?.takeIf { ROUTE_WORD.containsMatchIn(s) }?.groupValues?.get(1)
        return q?.trim()?.takeIf { it.isNotEmpty() && it.split(' ').size <= MAX_PLACE_WORDS }?.let { MegCommand.AddStop(it) }
    }

    // ---- the map: an area kept for no signal, the traffic, recent places ----

    private val MAP_WORD = Regex("\\b(?:map|maps|area|region)\\b")
    private val KEEP = Regex("\\b(?:save|keep|download|store)\\b")
    private val TRAFFIC = Regex("\\b(?:traffic|jam)\\b")
    private val SHOW = Regex("\\b(?:on|show|dikha|dikhao|dikha do|display|turn on|switch on)\\b")
    private val HIDE = Regex("\\b(?:off|hide|hata|hatao|hata do|band|remove|turn off|switch off|chhupao)\\b")

    private fun mapAct(s: String): MegCommand? = when {
        MAP_WORD.containsMatchIn(s) && KEEP.containsMatchIn(s) && OFFLINE.containsMatchIn(s) -> MegCommand.Cockpit(CockpitAct.KeepArea)
        TRAFFIC.containsMatchIn(s) && LAYER.containsMatchIn(s) && HIDE.containsMatchIn(s) -> MegCommand.Cockpit(CockpitAct.Traffic(false))
        TRAFFIC.containsMatchIn(s) && LAYER.containsMatchIn(s) && SHOW.containsMatchIn(s) -> MegCommand.Cockpit(CockpitAct.Traffic(true))
        else -> null
    }

    /** What makes a map kept for later: here, offline, no signal ahead. */
    private val OFFLINE = Regex("\\b(?:offline|signal|network|this|here|yahan|yaha|is|aage)\\b")
    /** What makes "traffic" the map's layer, not a question about the road: the layer, its colours or lines, on the map. */
    private val LAYER = Regex("\\b(?:layer|colours|colors|lines|map|overlay|wali|wala)\\b")

    private val RECENT = Regex("\\b(?:recent places|recents|recent destinations|where i went|where i ve been|places i went|hal ki jagahen|" +
        "haal ki jagahen|hal ki jagah|purani jagahen|recent jagahen)\\b")
    private val WIPE = Regex("\\b(?:clear|delete|forget|erase|wipe|remove|mita do|mitao|hata do|hatao|bhool jao)\\b")

    private fun forgetRecents(s: String): MegCommand? = if (RECENT.containsMatchIn(s) && WIPE.containsMatchIn(s)) MegCommand.ForgetRecents() else null

    private const val MAX_PLACE_WORDS = 5
}
