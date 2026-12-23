package dev.kuntal.cockpit.voice.core

/**
 * Stops by their place in the row or by name, all at once, or said without "stop at"; the map's area, its traffic, recent places
 * (qa-voice 71 to 76, 79 to 89). A stop by its place or by a whole name is SURE; one caught inside a longer sentence is LOOSE; adding
 * one is always LOOSE (talk of adding is common: "add sugar before the milk"), and so is anything that deletes.
 */
object LooseRoute {
    /**
     * A stop said after "raste mein", "add a ...": a kind of place ("a petrol pump") or "add a stop at X" is sure; anything else a
     * guess. The name is only the place: "put shell petrol pump on the way" is Shell petrol pump, and the verb left in it says the
     * sentence was not one she knows whole, so it is a guess too.
     */
    fun stopAt(raw: String, s: String): MegCommand? {
        val said = Plausible.bare(raw)
        if (STOP_AT.containsMatchIn(s)) return MegCommand.AddStop(said)
        val w = said.split(' ').dropWhile { it in STOP_VERBS || it == "kahin" }.dropLastWhile { it == "do" || it in STOP_VERBS }
        val q = w.joinToString(" ")
        return when {
            w.isEmpty() || w.any { it in STOP_VERBS } -> null
            Plausible.kind(q) && q == said.removePrefix("kahin ") -> MegCommand.AddStop(q)
            Plausible.place(q) -> MegCommand.Loose(MegCommand.AddStop(q))
            else -> null
        }
    }

    private val STOP_VERBS = WordRule.words("put add get grab make include pilwa pila pilao khila khilwa khilao dila dilwa dilao karo kar kara " +
        "karwa dena de lena le lo ruk ruko rok roko")

    /**
     * Where to go, by how it was said. "Let's go to ...", "X jaana hai", "X ki taraf le lo" are said to her or about a plan: a guess
     * at most. "Go to ..." is sure for a place only: "I want to go to sleep", "... to the beach with her" are talk, and a toilet is
     * something to look for nearby.
     */
    fun drive(place: String, s: String): MegCommand? = when {
        NAVIGATE_LOOSE.containsMatchIn(s) ->
            place.takeIf { Plausible.place(it) && !Reported.talk(s) }?.let { MegCommand.Loose(MegCommand.Navigate(it)) }
        !s.startsWith("go to ") -> MegCommand.Navigate(place)
        place.removePrefix("a ") in TOILET -> MegCommand.Loose(MegCommand.FindNearby("toilet"))
        Plausible.named(place) -> MegCommand.Navigate(place)
        else -> null
    }

    private val TOILET = WordRule.words("toilet toilets bathroom washroom restroom loo")

    /** "Add a stop at X", "stop at X": a stop by name, said as one. */
    private val STOP_AT = Regex("^(?:add (?:a )?stop (?:at|for)|stop at) ")
    /** The ways of saying where to go that are as often talk about a plan as a request to her: LOOSE. */
    private val NAVIGATE_LOOSE = Regex("^(?:let s go to|lets go to) | (?:jaana hai|jana hai|jaana he|जाना है|ka rasta|ka raasta|pahunchna hai|" +
        "pahuchna hai|pohochna hai|ki taraf le lo|ki taraf le chalo|ki taraf le jao|ki taraf chalao|tak le lo|tak le jao)$")

    fun early(s: String): MegCommand? = position(s) ?: removeStop(s) ?: mapAct(s)?.takeIf { CockpitPhrases.parse(s) == null } ?: forgetRecents(s)

    // ---- a stop by its place in the row: SURE ----

    private const val WHICH = "(first|second|third|last|next|pehla|pahla|pehli|doosra|dusra|doosri|dusri|teesra|tisra|aakhri|aakhiri|akhri|" +
        "akhiri|aakhree|pichla|agla|final)"
    private const val OFF_HI = "(?:hata do|hatao|hata de|nikaal do|nikal do|nikalo|nikaalo|cancel karo|cancel kar do|skip karo|skip kar do|remove karo)"
    private val POSITION = Regex("^(?:remove|drop|skip|delete|cancel|take off|take out|get rid of) (?:the |my )?$WHICH stop(?: from the route| please)?$|" +
        "^take (?:the |my )?$WHICH stop off(?: the route)?$|" +
        "^(?:the |wo |woh |yeh )?$WHICH (?:wala )?stop $OFF_HI$")
    private val NEXT = setOf("next", "agla", "first", "pehla", "pahla", "pehli")
    private val LAST = setOf("last", "aakhri", "aakhiri", "akhri", "akhiri", "aakhree", "pichla", "final")
    private val SECOND = setOf("second", "doosra", "dusra", "doosri", "dusri")

    private fun position(s: String): MegCommand? {
        val w = POSITION.matchEntire(s)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return null
        return when (w) {
            in NEXT -> MegCommand.RemoveStop(next = true)
            in LAST -> MegCommand.RemoveStop(next = false)
            in SECOND -> MegCommand.RemoveStop(at = 1)
            else -> MegCommand.RemoveStop(at = 2)
        }
    }

    // ---- a stop by name, or all of them ----

    private val STOP_ALL = Regex("^(?:remove|clear|delete|drop|cancel|skip) (?:all|all the|every|all my) stops?(?: from the route)?$|" +
        "^(?:saare|sare|sab|sabhi) stops? $OFF_HI$")
    /** The whole sentence a removal: SURE. */
    private val STOP_NAMED = Regex("^(?:drop|remove|skip|delete|cancel|take off|take out|cut|get rid of) (?:the |my )?(.+?) stop" +
        "(?: from the route| please)?$|^take (?:the |my )?(.+?) stop off(?: the route)?$|" +
        "^(.+?) (?:wala|wali|waala|vala|waali) stop $OFF_HI$")
    /** Inside a longer sentence: LOOSE. */
    private val STOP_SAID = Regex(
        "^(?:.* )?(?:go|going|drive|driving) (?:via|through) (.+?)(?: any ?more)? (?:take it out|remove it|drop it|skip it|cancel it)$|" +
            "^i (?:don t|dont|do not) want to (?:go|drive|stop) (?:via|through|at) (.+?)(?: any ?more)?(?: take it out| remove it| drop it| skip it)?$",
    )
    private val STOP_NEXT = Regex("^(?:.+ )stop (?:nikaal do|nikal do|nikaalo|nikalo|hata do|hatao)$")

    private fun removeStop(s: String): MegCommand? {
        if (STOP_ALL.matches(s)) return MegCommand.RemoveStop(all = true)
        val sure = STOP_NAMED.matchEntire(s)
        val said = sure ?: STOP_SAID.matchEntire(s)
        val name = said?.groupValues?.drop(1)?.first { it.isNotEmpty() }?.trim()
        return when {
            name != null -> named(name, sure != null)
            STOP_NEXT.matches(s) -> MegCommand.Loose(MegCommand.RemoveStop())
            else -> null
        }
    }

    /** "Drop me at the coffee stop" wants to go there: no removal at all. */
    private fun named(name: String, sure: Boolean): MegCommand? {
        if (name.split(' ').any { it in NOT_A_NAME }) return null
        val c = MegCommand.RemoveStop(name = name)
        return if (sure) c else MegCommand.Loose(c)
    }

    private val NOT_A_NAME = WordRule.words("me us at to off by near this that")

    // ---- a stop said without "stop at": always LOOSE ----

    private val ROUTE_WORD = Regex("\\b(?:route|way|drive|trip|stop)\\b")
    private val ADD_IN = Regex("^(?:.* )?(?:put|add|throw|pop|stick) (?:a|an|one|ek) (.+?) in(?: too| as well)?$")
    private val ADD_BEFORE = Regex("^(?:add|put in) (?:a |an )?(.+?) (?:before|on the way to|en route to|ahead of) (?:the )?(.+)$")
    private val ADD_HI = Regex("^(?:beech mein|beech me|bich mein|bich me|beech|raste mein|raaste mein|raste me|pehle) (?:ek |koi )?(.+?)" +
        "(?: bhi)?(?: (?:pe|par) (?:rukna hai|rukenge|ruk jaana|rukna)| (?:daal do|daalo|dalo|add karo|add kar do|jod do|jodo|laga do))$")
    private val ADD_NAMED = Regex("^(?:route|raste|rasta|raaste) (?:mein|me) (?:ek |koi )?stop (?:add karo|add kar do|daalo|daal do|jodo|lagao) (.+)$")
    private val MAKE_STOP = Regex("^(?:make|let s make|we ll make) a (?:quick )?stop at (.+?)(?: first| on the way| please)?$")
    private val FIND_HI = Regex("^(?:.* )?koi (.+?) (?:dhoondh|dhundh|dhoondo|dhundo|dhoondho|dhundho|dikhao)(?: na)?$")
    private val AIR = Regex("^hawa (?:kahan|kidhar|kaha) (?:bharwa|bharva|bhar|bharwaa)(?: sakte hain| sakta hoon| sakte| sakti hoon)?$")

    fun addStop(s: String): MegCommand? {
        FIND_HI.matchEntire(s)?.groupValues?.get(1)?.takeIf { SpokenNames.nearby(it) && Plausible.place(it) }
            ?.let { return MegCommand.Loose(MegCommand.FindNearby(it)) }
        if (AIR.matches(s)) return MegCommand.Loose(MegCommand.FindNearby("tyre air"))
        // "route mein ek stop add karo, Nandini milk parlour": a stop asked for by that word and named, nothing left over: sure
        ADD_NAMED.matchEntire(s)?.let { m -> return m.groupValues[1].trim().takeIf(Plausible::place)?.let { MegCommand.AddStop(it) } }
        val named = MAKE_STOP.matchEntire(s)?.groupValues?.get(1)
        val kind = ADD_HI.matchEntire(s)?.groupValues?.get(1)
            ?: ADD_BEFORE.matchEntire(s)?.takeIf { Plausible.place(it.groupValues[2]) }?.groupValues?.get(1)
            ?: ADD_IN.matchEntire(s)?.takeIf { ROUTE_WORD.containsMatchIn(s) }?.groupValues?.get(1)
        // "beech mein thoda namak daal do", "add sugar before the milk": no kind of place to stop at
        val q = named ?: kind?.takeIf { Plausible.kind(it.trim()) }
        return q?.trim()?.takeIf { Plausible.place(it) }?.let { MegCommand.Loose(MegCommand.AddStop(it)) }
    }

    // ---- the map: an area kept for no signal, the traffic, recent places: LOOSE ----

    private val MAP_WORD = Regex("\\b(?:map|maps|naksha|nakshe)\\b")
    private val AREA = Regex("\\b(?:area|region|ilaake|ilaka|ilaaka)\\b")
    private val NO_SIGNAL = Regex("\\b(?:offline|signal|network)\\b")
    private val KEEP = Regex("\\b(?:save|keep|download|store)\\b")
    private val TRAFFIC = Regex("\\b(?:traffic|jam)\\b")
    private val SHOW = Regex("\\b(?:on|show|dikha|dikhao|dikha do|display|turn on|switch on)\\b")
    private val HIDE = Regex("\\b(?:off|hide|hata|hatao|hata do|band|remove|turn off|switch off|chhupao)\\b")
    private val JAMMED = Regex("^(?:let me see|show me) (?:where )?(?:it s jammed|the jams are|it is jammed|the traffic is)$")
    /** What makes "traffic" the map's layer, not a question about the road: the layer, its colours or lines, on the map. */
    private val LAYER = Regex("\\b(?:layer|colours|colors|lines|map|overlay|wali|wala)\\b")

    /** The traffic layer said whole: SURE, as the cockpit's own map controls are. */
    private val LAYER_ON = Regex("^(?:turn on|switch on|show)(?: me)? the traffic (?:layer|colours|colors|lines)$|^(?:turn|switch) the traffic layer on$|" +
        "^traffic wali lines (?:dikhao|dikha do)$")
    private val LAYER_OFF = Regex("^(?:turn off|switch off|hide|remove)(?: the)? traffic (?:layer|colours|colors|lines)$|" +
        "^(?:turn|switch) the traffic layer off$|^traffic wali lines (?:hata do|hatao|band karo|chhupao)$")

    private fun mapAct(s: String): MegCommand? {
        if (LAYER_ON.matches(s) || LAYER_OFF.matches(s)) return MegCommand.Cockpit(CockpitAct.Traffic(LAYER_ON.matches(s)))
        val keep = KEEP.containsMatchIn(s) && (MAP_WORD.containsMatchIn(s) || AREA.containsMatchIn(s) && NO_SIGNAL.containsMatchIn(s))
        val traffic = TRAFFIC.containsMatchIn(s) && LAYER.containsMatchIn(s)
        val act = when {
            keep -> CockpitAct.KeepArea
            JAMMED.matches(s) -> CockpitAct.Traffic(true)
            traffic && HIDE.containsMatchIn(s) -> CockpitAct.Traffic(false)
            traffic && SHOW.containsMatchIn(s) -> CockpitAct.Traffic(true)
            else -> return null
        }
        return MegCommand.Loose(MegCommand.Cockpit(act))
    }

    private val RECENT = Regex("\\b(?:recent places|recents|recent destinations|recent list|recent wali list|where i went|where i ve been|" +
        "places i went|places i ve searched|places i searched|searched places|search history|hal ki jagahen|haal ki jagahen|hal ki jagah|" +
        "purani jagahen|purani jagah|recent jagahen)\\b")
    private val WIPE = Regex("\\b(?:clear|delete|forget|erase|wipe|remove|mita do|mitao|hata do|hatao|bhool jao|saaf kar do|saaf karo)\\b")

    /** It deletes, so it is LOOSE whatever the wording; she asks first either way ([StopPick]). */
    private fun forgetRecents(s: String): MegCommand? = when {
        s in FORGET_RECENTS -> MegCommand.ForgetRecents()
        RECENT.containsMatchIn(s) && WIPE.containsMatchIn(s) -> MegCommand.Loose(MegCommand.ForgetRecents())
        else -> null
    }

    /** Said whole, as the chat's form says it: SURE (she asks first all the same). */
    private val FORGET_RECENTS = setOf("forget my recent places", "forget recent places", "clear my recent places", "clear recent places",
        "delete my recent places", "forget the recent places")
}
