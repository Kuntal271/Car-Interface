package dev.kuntal.cockpit.voice.core

/**
 * The words for [PrefTable]'s settings: "switch to miles", "24 hour clock kar do", "turn off spoken alerts", "chat band karo",
 * "standby 10 minutes", "use the phone voice", and questions ("what is the clock set to", "is chat on"). Verbs, articles and Hindi
 * tails are dropped; a setting's name must start or end what is left, and the rest must be exactly one of its choices. Anything
 * else is not hers to guess: it goes on to the rest of the grammar or the chat.
 */
object PrefPhrases {
    private val LEAD = setOf(
        "turn", "switch", "set", "put", "change", "make", "use", "the", "my", "your", "please", "can", "you", "could", "would",
        "i", "want", "to", "keep", "select", "pick", "choose", "with",
    )
    private val TAIL = listOf("kar dijiye", "kar dena", "kar do", "kardo", "karo", "rakho", "rakh do", "laga do", "lagao", "kijiye", "please", "do", "na")
    private val JOIN = setOf("to", "in", "as", "at", "ko", "pe", "par", "mein", "me", "se", "for", "is", "be", "on to", "into")
    private val ASK = Regex(
        "^(?:what s|whats|what is|what are|which|is|are|kya|batao)(?: the| my| your)? (.+?)" +
            "( set to| set| on| off| right now| now| currently| kya hai| hai| hain| kitna hai)?$",
    )
    /** Choices that are ordinary words too ("go to the bar", "a mile away"): only with their setting's name. */
    private val NOT_ALONE_WORDS = setOf("bar", "km", "mile", "c", "f")
    /** Names that alone ask about something else ("what's the temperature" is the engine or the weather, "what's the clock" the time). */
    private val NOT_ALONE = setOf("temperature", "pressure", "clock", "units", "unit", "source", "voice", "alerts", "tach", "tachometer", "redline")
    /** "Open wake phrases" is Meg's page of Settings (SettingsTalk.kt), not the switch turned on. */
    internal val WAKE_PAGE = Regex("^(?:open|show|show me|go to|change)(?: the| my| your)? wake (?:up )?(?:word|phrase)s?(?: settings)?$")
    private val ASK_HI = Regex("^(.+?) (?:kya hai|kitna hai|on hai kya|chalu hai kya|band hai kya|kaisa hai)$")

    /**
     * "Hey girl wake word off": a wake phrase named first is cut by LocalGrammar.normalize as the wake word itself, so the sentence is
     * read here first, whole, when it names a wake word or phrase (qa-monkey 21).
     */
    fun wakeFirst(text: String): MegCommand? {
        val s = PrefWords.norm(text)
        // "don't wake up when I just say Meg": the wake phrase said last, which normalize cuts as a filler (qa-voice v45)
        if (s.startsWith("wake ") || " wake " in s) {
            val last = WakePhrase.ALL.firstOrNull { s.endsWith(" " + PrefWords.norm(it.label)) }
            if (last != null) return (PrefRules.parse(s) as? MegCommand.SetPref)?.takeIf { it.key == "wake" }
        }
        if (" wake word" !in s && " wake phrase" !in s) return null
        return WakePhrase.ALL.firstOrNull { s.startsWith(PrefWords.norm(it.label) + " ") }?.let { parse(s) as? MegCommand.SetPref }
    }

    fun parse(text: String): MegCommand? {
        val s = PrefWords.norm(text)
        if (s.isEmpty() || WAKE_PAGE.matches(s)) return null
        return ask(s) ?: set(s)
    }

    /** "What is the clock set to", "is chat on", "standby kitna hai": the value now, from the same table. */
    private fun ask(s: String): MegCommand? {
        val m = ASK.matchEntire(s) ?: ASK_HI.matchEntire(s) ?: return null
        val name = strip(m.groupValues[1])
        val pinned = m.groupValues.getOrNull(2).orEmpty().isNotBlank() || name.endsWith(" format") || name.endsWith(" unit")
        if (name in NOT_ALONE && !pinned) return null
        return PrefTable.ALL.firstOrNull { spec -> spec.shown() && name in spec.names }?.let { MegCommand.AskPref(it.key) }
    }

    private fun set(said: String): MegCommand? {
        var s = said
        var implied: String? = null
        // "enable chat", "disable spoken alerts": the verb is the choice
        when (s.substringBefore(' ')) { "enable" -> implied = "on"; "disable" -> implied = "off" }
        if (implied != null) s = s.substringAfter(' ', "")
        s = strip(s)
        // "turn on chat", "switch off alerts": on or off right after the verb
        // "never use night colours": never is the choice
        if (implied == null && s.startsWith("never ")) { implied = "never"; s = strip(s.removePrefix("never ")) }
        if (implied == null) for (w in listOf("on", "off")) if (s.startsWith("$w ")) { implied = w; s = strip(s.removePrefix("$w ")) }
        return named(s, implied) ?: alone(s)
    }

    /** A setting named at the start or end, and exactly one of its choices for the rest. */
    private fun named(s: String, implied: String?): MegCommand? = PrefTable.ALL.filter { it.shown() }.firstNotNullOfOrNull { spec ->
        NAMES.getValue(spec.key).firstNotNullOfOrNull { name ->
            restOf(s, name)?.let { rest -> joins(rest).ifEmpty { implied } }
                ?.let { want -> spec.options.firstOrNull { want in it.words } }?.let { MegCommand.SetPref(spec.key, it.id) }
        }
    }

    /** Every setting's names, the longest first. */
    private val NAMES by lazy { PrefTable.ALL.associate { it.key to it.names.sortedByDescending(String::length) } }

    /** What is left of [s] when [name] starts or ends it; null when it does neither. */
    private fun restOf(s: String, name: String): String? = when {
        s == name -> ""
        s.startsWith("$name ") -> s.removePrefix("$name ")
        s.endsWith(" $name") -> s.removeSuffix(" $name")
        else -> null
    }

    /** "Switch to miles", "fahrenheit please": a choice only one setting has, said without the setting. */
    private fun alone(s: String): MegCommand? {
        val want = joins(s).takeUnless { it in NOT_ALONE_WORDS } ?: return null
        val hits = PrefTable.ALL.filter { it.alone && it.shown() }.flatMap { spec -> spec.options.filter { want in it.words }.map { spec to it } }
        return hits.singleOrNull()?.let { (spec, o) -> MegCommand.SetPref(spec.key, o.id) }
    }

    /** Without leading verbs and articles and trailing Hindi tails. */
    private fun strip(said: String): String {
        var words = said.split(' ').filter { it.isNotEmpty() }
        while (words.isNotEmpty() && words.first() in LEAD) words = words.drop(1)
        var s = words.joinToString(" ")
        var cut = true
        while (cut) {
            cut = false
            for (t in TAIL) if (s.endsWith(" $t")) { s = s.removeSuffix(" $t"); cut = true }
        }
        return s
    }

    /** Without the small words that join a name and its choice ("to", "in", "ko", "pe"). */
    private fun joins(rest: String): String {
        var words = rest.split(' ').filter { it.isNotEmpty() }
        while (words.isNotEmpty() && words.first() in JOIN) words = words.drop(1)
        while (words.isNotEmpty() && words.last() in JOIN) words = words.dropLast(1)
        return words.joinToString(" ")
    }
}
