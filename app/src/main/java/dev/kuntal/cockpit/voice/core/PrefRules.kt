package dev.kuntal.cockpit.voice.core

/**
 * Every setting by what its words mean, built from [PrefTable] (the lead's [WordRule] idea): a setting is named by all the words of
 * one of its names, a choice by all the words of one of its phrases, and every other word of the sentence must be one that may stand
 * beside them (a verb, "the", "ko", "karo", the setting's own [PrefSpec.also]). So "show speed in miles", "redline six thousand karo",
 * "stop telling me car warnings" and "don't open videos in a window" are understood without being written down, and a new setting
 * gets its phrasings from its table entry. "Don't", "never" turn a setting off; "a bit more" / "thoda kam" step it. A question is
 * not a change ([PrefPhrases] answers those); two settings that fit equally well are left to the chat.
 */
internal object PrefRules {
    fun parse(said: String): MegCommand? {
        val heard = heard(said) ?: return null
        val atStart = PrefSaid.latin(said)?.let { AT_START.containsMatchIn(it.joinToString(" ")) } == true
        val hits = TABLE.filter { e -> heard.any { it in e.words } && e.spec.shown() }.mapNotNull { hit(it, heard, atStart) }
        val best = hits.maxByOrNull { it.score } ?: return null
        return best.cmd.takeIf { hits.none { h -> h.score == best.score && h.cmd != best.cmd } && !PrefPhrases.WAKE_PAGE.matches(PrefWords.norm(said)) }
    }

    /** The words of [said] as the rules read them; null when none of them is anything a setting is called, as in most sentences. */
    private fun heard(said: String): Set<String>? = PrefSaid.latin(said)?.takeIf { raw -> raw.any { it in KNOWN || PrefSaid.reads(it) } }
        ?.let { PrefSaid.words(it) }?.toSet()?.takeIf { w -> w.any { it in KNOWN } }

    private class Hit(val cmd: MegCommand, val score: Int)

    /** A table entry's words, worked out once. */
    private class Entry(val spec: PrefSpec) {
        val names: List<Set<String>> = (spec.names + spec.ruleNames).map(::content).filter { it.isNotEmpty() }
        val options: List<Pair<PrefOption, List<Set<String>>>> = spec.options.map { o -> o to o.words.map(::content).filter { it.isNotEmpty() } }
        /** Every word that can name it or one of its choices: a sentence with none of them is not about it. */
        val words: Set<String> = names.flatten().toSet() + options.flatMap { it.second.flatten() }
        val also: Set<String> = WordRule.words(spec.also)
        val loose: Set<String> = spec.loose ?: if (spec.alone) spec.options.flatMap { o -> o.words.filter { ' ' !in it } }.toSet() - NOT_ALONE
            else emptySet()
        val looseOk = spec.alone || spec.loose != null
    }

    private val TABLE: List<Entry> by lazy { PrefTable.ALL.map(::Entry) }
    private val KNOWN: Set<String> by lazy { TABLE.flatMap { e -> e.names.flatten() + e.options.flatMap { it.second.flatten() } }.toSet() - FILLER }

    /** What [said] asks of [e]'s setting, if every word is accounted for; null when it is not this setting, or not clearly. */
    private fun hit(e: Entry, said: Set<String>, atStart: Boolean): Hit? {
        // "start the music" plays; only "music AT the start" is the setting's name, though both hold the same words that say something
        val name = e.names.filter { said.containsAll(it) && (it != MUSIC_START || atStart) }.maxByOrNull { it.size }.orEmpty()
        val rest = said - name
        val picks = e.options.mapNotNull { (o, phrases) -> phrases.filter { rest.containsAll(it) }.maxByOrNull { it.size }?.let { o to it } }
        val top = picks.maxOfOrNull { it.second.size }
        val pick = picks.filter { it.second.size == top }.singleOrNull()
        // "on" and "off" both: no telling which; nothing that names the setting: not this one
        val named = name.isNotEmpty() || pick != null && loose(e, pick.second, said)
        if (picks.isNotEmpty() && pick == null || !named) return null
        val step = if (e.spec.step > 0 && pick == null) direction(rest) else 0            // "louder" in "louder with speed" is its name
        val cmd = command(e.spec, pick, step, said, name.size > 1) ?: return null
        val used = name + pick?.second.orEmpty() + (if (step != 0) STEPS else emptySet())
        return Hit(cmd, used.size).takeIf { (said - used).all { w -> w in e.also || w in BESIDE } }
    }

    /** [whole]: the setting's name was said in full (two words or more). */
    private fun command(spec: PrefSpec, pick: Pair<PrefOption, Set<String>>?, step: Int, said: Set<String>, whole: Boolean): MegCommand? {
        val neg = said.any { it in NEG }
        val id = when {
            step != 0 -> return MegCommand.StepPref(spec.key, step)
            pick != null -> return chosen(spec, pick.first.id, neg, pick.second)
            // "abhi break mat lagao" is "don't brake now": a "mat" or "don't" switches a setting off only by its whole name
            neg -> spec.offId.takeIf { whole }
            // a bare "on" for a setting of several levels: its usual level only when it is off (PrefPlan, ANY_ON)
            said.any { it in TURN_ON } -> spec.onId?.let { if (spec.onId == "on") it else ANY_ON }
            else -> null
        }
        return id?.let { MegCommand.SetPref(spec.key, it) }
    }

    /** A choice said with "don't" or "never": the opposite of "on" is "off"; "don't use miles" is no choice at all. */
    private fun chosen(spec: PrefSpec, id: String, neg: Boolean, phrase: Set<String>): MegCommand? = when {
        !neg || phrase.any { it in NEG } -> MegCommand.SetPref(spec.key, id)
        id == spec.onId -> spec.offId?.let { MegCommand.SetPref(spec.key, it) }
        else -> null
    }

    /**
     * A choice that names its setting alone: two words or more ("24 hour", "am pm"), or a word its table entry allows said with a verb
     * that sets ("use the simulator") or a word of the setting ("show speed in miles"); "show me miles" is no setting.
     */
    private fun loose(e: Entry, phrase: Set<String>, said: Set<String>): Boolean = e.looseOk && when {
        phrase.size > 1 -> phrase.any { it.toIntOrNull() == null }
        phrase.single() !in e.loose -> false
        else -> said.any { it in SETS || it in e.also }
    }

    private fun direction(said: Set<String>): Int = when {
        said.any { it in UP } && said.none { it in DOWN } -> 1
        said.any { it in DOWN } && said.none { it in UP } -> -1
        else -> 0
    }

    /** The words of [phrase] that say something: "in miles" is "miles", "phone s own" is "phone own" as [PrefSaid] hears it. */
    private fun content(phrase: String): Set<String> = phrase.split(' ').filter { it.isNotEmpty() && it != "s" && it !in JOIN }.toSet()

    private val MUSIC_START = setOf("music", "start")
    /** "At the start", "on start", "start pe": when, not the verb. */
    private val AT_START = Regex("\\b(?:at|on) (?:the )?start\\b|\\bstart (?:pe|par|mein|me)\\b")
    private val JOIN = WordRule.words("the a an in to at as of on for with over ko ka ki ke pe par mein me se")
    private val NOT_ALONE = WordRule.words("bar km mile c f sim demo")
    private val NEG = WordRule.words("chup dont don never not mat nahi nahin no")
    private val TURN_ON = WordRule.words(
        "dikhana lagana jala jalao bol batao on chalu chaalu chala chalao start shuru enable show dikhao dikha open kholo use want chahiye " +
            "record wake bring lagao laga daal daalo",
    )
    private val UP = WordRule.words("raise increase up higher badhao badha zyada more upar louder")
    private val DOWN = WordRule.words("lower decrease reduce down kam ghatao ghata less quieter neeche")
    private val STEPS = UP + DOWN
    private val BESIDE: Set<String> by lazy { FILLER + NEG + TURN_ON }
    private val SETS = WordRule.words("chala chalao switch change use set make turn laga lagao karo kar kardo rakho chahiye want")
    private val FILLER = WordRule.words(
        "the a an my our your this that it its please ko ka ki ke se pe par mein me main to of for in at on into as by with over na yaar " +
            "karo kar kardo do de dena dijiye kijiye karna rakho rakh wala wali wale waali i just now abhi bhi wapas back again can you could " +
            "tak dikhana badlo badal lagana kara liye baad kabhi saare sirf hamesha " +
            "would be is it am set put make change switch turn keep get go apni apna mera meri mujhe bit thoda thodi little slightly zara " +
            "nice hai only",
    )
}

/** The sentence as [PrefRules] reads it: Devanagari spelt in Latin letters, glued words, numbers in figures ("five thousand five hundred"). */
internal object PrefSaid {
    /** The sentence's words in Latin letters; null for a whole story. */
    fun latin(said: String): List<String>? = if (said.length > LONGEST) null else PrefWords.norm(HindiWords.latin(said)).split(' ')

    /** Whether [word] is a figure or part of what [words] glues: the words of a setting that only show once it has read the sentence. */
    fun reads(word: String): Boolean = word in GLUED || word in ONES || word in TENS || word in HALF || word in HUNDRED || word in THOUSAND ||
        word.firstOrNull()?.isDigit() == true

    fun words(raw: List<String>): List<String>? {
        val said = raw.joinToString(" ")
        val glued = if (raw.none { it in GLUED }) said else GLUE.fold(said) { t, (rx, to) -> t.replace(rx, to) }
        val w = numbers(glued.split(' ').filter { it.isNotEmpty() && it != "s" && it != "t" })
        return w.takeUnless { it.isEmpty() || it.first() in ASKS || it.last() == "kya" }
    }

    private const val LONGEST = 120
    private val ASKS = WordRule.words("is are was were does did how why what when where which who kya kyun kaise kab")
    private val GLUE = listOf(
        "\\bdon t\\b|\\bdo not\\b" to "dont", "\\bk p a\\b" to "kpa", "\\bp s i\\b" to "psi", "\\bwi fi\\b" to "wifi", "\\bam pm\\b" to "ampm",
        "\\bdash cam\\b" to "dashcam", "\\bstart up\\b" to "startup", "\\bcolors?\\b|\\bcolours?\\b" to "colours", "\\bkilometers?\\b" to "kilometres",
        "\\bkilometre\\b" to "kilometres",
    ).map { (rx, to) -> Regex(rx) to to }
    /** A word of every [GLUE] rule. */
    private val GLUED = WordRule.words("don not k p wi am dash start color colors colour colours kilometer kilometers kilometre")

    private val ONES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen").withIndex().associate { (i, w) -> w to i } +
        mapOf("barah" to 12, "baarah" to 12, "bees" to 20, "tees" to 30, "chalis" to 40, "chaalis" to 40, "pachas" to 50, "pachaas" to 50,
            "saath" to 60, "sattar" to 70, "assi" to 80, "nabbe" to 90, "chaubis" to 24, "chaubees" to 24)
    private val TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety").withIndex()
        .associate { (i, w) -> w to (i + 2) * 10 }
    /** Hindi figures only before a hundred or a thousand: "do" and "ek" are everyday words too. */
    private val HI = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "saat" to 7,
        "aath" to 8, "nau" to 9)
    private val HUNDRED = WordRule.words("hundred sau")
    /** "Sadhe paanch hazaar": five and a half thousand. */
    private val HALF = WordRule.words("sadhe saadhe sade")
    private val THOUSAND = WordRule.words("thousand hazaar hazar")
    /** "Paanch minute", "do ghante": a Hindi figure before what it counts. */
    private val COUNTED = WordRule.words("minute minutes min ghante ghanta hour hours")

    private fun value(w: String, next: String?): Int? =
        w.toIntOrNull() ?: ONES[w] ?: TENS[w] ?: HI[w]?.takeIf { next in HUNDRED || next in THOUSAND || next in COUNTED }

    /** Runs of number words as one figure: "five thousand five hundred" is 5500, "twenty four" is 24. */
    private fun numbers(w: List<String>): List<String> {
        val out = mutableListOf<String>()
        val n = Figure()
        w.forEachIndexed { i, x ->
            val v = value(x, w.getOrNull(i + 1))
            when {
                x in HALF && value(w.getOrNull(i + 1).orEmpty(), w.getOrNull(i + 2)) != null -> { n.end(out); n.half = true }
                v != null && n.takes(v) -> n.add(v)
                v != null -> { n.end(out); n.add(v) }
                n.open && x in HUNDRED -> n.times(HUNDRED_)
                n.open && x in THOUSAND -> n.thousands()
                else -> { n.end(out); out += x }
            }
        }
        n.end(out)
        return out
    }

    /** A figure being read, word by word. */
    private class Figure {
        private var total = 0
        private var part = 0
        var open = false
            private set

        /** "Twenty" then "four"; a figure after a thousand: one figure. "Twelve" then "twenty four": two. */
        fun takes(v: Int) = open && (part == 0 || part >= TWENTY && part % TEN_ == 0 && v in 1 until TEN_)
        fun add(v: Int) { part += v; open = true }
        var half = false
        fun times(by: Int) { part = maxOf(part, 1) * by + (if (half) by / 2 else 0); half = false }
        fun thousands() { total += maxOf(part, 1) * THOUSAND_ + (if (half) THOUSAND_ / 2 else 0); part = 0; half = false }
        fun end(out: MutableList<String>) {
            if (!open) return                                        // "sadhe" waits for its figure
            out += (total + part).toString()
            total = 0; part = 0; open = false; half = false
        }
    }

    private const val TEN_ = 10
    private const val TWENTY = 20
    private const val HUNDRED_ = 100
    private const val THOUSAND_ = 1000
}
