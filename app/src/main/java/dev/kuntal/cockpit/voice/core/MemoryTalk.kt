package dev.kuntal.cockpit.voice.core

import java.util.Locale

/*
 * Meg's memory: "remember I parked on level 3", "where did I park?", "what's the locker code?", "forget that". Notes stay on the
 * unit, in a file the app owns; nothing is sent anywhere. Pure: the app hands in the notes it has ([Memo]) and the time.
 */

/** One thing the driver asked Meg to remember, as said ("i parked on level 3 pillar b12"), and when. */
data class Memo(val id: Long, val atMs: Long, val text: String)

/** "remember ...", "where did I park", "what did I tell you about ...", "forget ...". Input is already normalised. */
object MemoryPhrases {
    fun parse(s: String): MegCommand? = forget(s) ?: recall(s) ?: remember(s)

    private fun forget(s: String): MegCommand? = when {
        s in FORGET_ALL -> MegCommand.Forget(null, all = true)
        s in FORGET_LAST -> MegCommand.Forget(null)
        else -> RX_FORGET.matchEntire(s)?.let { MegCommand.Forget(it.groupValues[1].removePrefix("about ").trim()) }
    }

    private fun recall(s: String): MegCommand? = when {
        s in LIST -> MegCommand.Recall(null)
        s in WHERE_PARKED -> MegCommand.Recall(PARK)
        else -> RX_RECALL.matchEntire(s)?.let { MegCommand.Recall(it.groupValues[1]) }
    }

    private fun remember(s: String): MegCommand? {
        val note = RX_REMEMBER.matchEntire(s)?.groupValues?.get(1) ?: RX_REMEMBER_HI.matchEntire(s)?.groupValues?.get(1)
        return note?.trim()?.removePrefix("that ")?.removePrefix("ki ")?.trim()?.takeIf { it.split(' ').size >= MIN_WORDS }
            ?.let { MegCommand.Remember(it) }
    }

    /**
     * "What's the locker code", "where are my keys": a note when there is one about it, otherwise not understood ("what's the time"
     * is not hers). Tried last, after every other rule, so "where is the nearest ATM" stays a search.
     */
    fun loose(s: String): MegCommand? = RX_RECALL_LOOSE.matchEntire(s)?.let { MegCommand.Recall(it.groupValues[1], loose = true) }

    const val PARK = "park"
    private const val MIN_WORDS = 2

    private val FORGET_ALL = setOf(
        "forget everything", "forget all", "forget all of it", "clear your memory", "delete your memory", "forget everything i told you",
        "sab bhool jao", "sab kuch bhool jao", "sab bhul jao",
    )
    private val FORGET_LAST = setOf("forget that", "forget it", "forget the last one", "forget the last thing", "bhool jao", "bhul jao", "woh bhool jao")
    private val LIST = setOf(
        "what do you remember", "what have i told you", "what did i ask you to remember", "what are you remembering", "my notes",
        "read my notes", "kya yaad hai", "tumhe kya yaad hai", "aapko kya yaad hai",
    )
    private val WHERE_PARKED = setOf(
        "where did i park", "where did i park the car", "where did i park my car", "where is my car", "where s my car", "where is the car",
        "where s the car", "where is my car parked", "where is the car parked", "where i parked", "gaadi kahan park ki", "gaadi kahan hai",
        "gadi kahan park ki", "gadi kahan hai", "car kahan park ki", "maine gaadi kahan park ki",
    )
    private val RX_FORGET = Regex("^(?:forget|delete the note|delete the note about|bhool jao) (?!it )(.+)$")
    private val RX_RECALL = Regex(
        "^(?:what did i tell you about|what did i say about|do you remember|what do you remember about|remind me about|" +
            "what was the|what was my|what s the note about|tell me about my note on) (.+)$",
    )
    private val RX_RECALL_LOOSE = Regex("^(?:what s|what is|where s|where is|where are|what are) (?:the |my )?(.+)$")
    private val RX_REMEMBER = Regex("^(?:remember|please remember|remember that|note that|make a note|make a note that|note|keep in mind)(?: that)? (.+)$")
    private val RX_REMEMBER_HI = Regex("^(.+?) (?:yaad rakhna|yaad rakho|yaad rakhiye|note karo|note kar lo)$")
}

/** Matching notes to a question, and turning "I parked" into "you parked". */
object Memory {
    /** Notes kept at most: the oldest goes first. */
    const val MAX = 50

    /** The words that carry meaning: no "the", "i", "is"; "parked", "parking" and "park" are one word. */
    fun keywords(text: String): Set<String> =
        text.lowercase(Locale.US).split(' ').filter { it.isNotEmpty() && it !in STOP }.map(::stem).toSet()

    /** The notes about [query], best first (then newest); all of them, newest first, for a null query. */
    fun find(memos: List<Memo>, query: String?): List<Memo> {
        if (query == null) return memos.sortedByDescending { it.atMs }
        val q = keywords(query)
        // "the gym code" is not the locker code: one of the words that say what it is about must be shared. "The code again" says none
        val about = q - ASKED_BY - ASKING
        val telling = (about - ANY_NOTE).ifEmpty { about }.ifEmpty { q }
        return memos.filterNot { own(query) && ofAnother(it.text, q) }.filter { query != MemoryPhrases.PARK || spot(it.text) }
            .map { it to keywords(it.text) }.filter { (_, k) -> telling.any { it in k } }.map { (m, k) -> m to (k intersect q).size }
            .sortedWith(compareByDescending<Pair<Memo, Int>> { it.first.text == query }.thenByDescending { it.second }.thenByDescending { it.first.atMs })
            .map { it.first }
    }

    /** Words of [query] that [note] does not have: it may be about something else, so she asks before it is forgotten. */
    fun unsure(note: Memo, query: String): Boolean = (keywords(query) - keywords(note.text) - ASKED_BY).isNotEmpty()

    /** Where the car stands ("I parked on level 3", "my parking spot is B12"), not a note about the parking ("the parking pass code is 4521"). */
    fun spot(text: String): Boolean {
        val t = text.lowercase(Locale.US)
        val k = keywords(text)
        return PARKED.containsMatchIn(t) || PARK_STEM in k && (NUMBERED.containsMatchIn(t) || k.none { it in OF_THE_PARKING })
    }

    private fun own(query: String) = query.substringBefore(' ') in setOf("my", "mera", "meri", "mere")

    /** "Priya's birthday" for a question about "my birthday". A note with a "my" of its own ("my car's locker code") is the driver's. */
    private fun ofAnother(note: String, asked: Set<String>): Boolean {
        val w = note.lowercase(Locale.US).replace("'s", " s").split(' ').filter { it.isNotEmpty() }
        return "my" !in w && w.indices.any { i -> i > 0 && w[i] == "s" && w[i - 1] !in STOP && w.drop(i + 1).take(2).any { stem(it) in asked } }
    }

    /**
     * The older notes a new one replaces: the same subject said again ("I parked on level 3" after "I parked at B2", "the locker
     * code is 57" after "... is 42"). A parking spot always replaces the last one ([spot]); otherwise most of the shorter note's words must be shared.
     */
    fun replaced(memos: List<Memo>, text: String): List<Memo> {
        val k = keywords(text)
        return memos.filter { m ->
            val o = keywords(m.text)
            (spot(text) && spot(m.text)) || (o.size >= 2 && k.size >= 2 && (o intersect k).size * 2 > minOf(o.size, k.size))
        }
    }

    /** The note as Meg says it back: "you parked on level 3", "your locker code is 42". */
    fun toYou(text: String, lang: Lang): String {
        val map = if (lang == Lang.En) EN_YOU else HI_YOU
        return tidy(text.split(' ').joinToString(" ") { map[it] ?: it }.replace(" you m ", " you're ").replace("you m ", "you're "))
    }

    /** Puts back what normalising took out: "we ll" -> "we'll", "i m" -> "I'm", a capital "I". */
    fun tidy(text: String): String {
        var s = " $text "
        for ((from, to) in CONTRACTIONS) s = s.replace(" $from ", " $to ")
        return s.trim().replace(Regex("(^| )i( |$)"), "$1I$2")
    }

    /** "parking" → "park", "parked" → "park", "keys" → "key": drops an ending when a stem of at least three letters is left. */
    private fun stem(w: String): String {
        val end = ENDINGS.firstOrNull { w.endsWith(it) && w.length - it.length >= MIN_STEM && !(it == "s" && w.endsWith("ss")) }
        return if (end == null) w else w.dropLast(end.length)
    }

    private const val PARK_STEM = "park"
    private val PARKED = Regex("\\b(?:parked|park (?:ki|kiya|kari|hai|hui))\\b")
    private val OF_THE_PARKING = setOf("code", "pass", "card", "ticket", "sticker", "fee", "charge", "rent", "permit", "number", "pin", "key")
    /**
     * The place by its number, said before anything else of the parking's: "my parking spot number is 45", "parking is on level 3 near the
     * ticket counter". Not "parking pass for level 3", "the parking level 3 pass" or a phone number.
     */
    private val NUMBERED = Regex("^(?!.*\\d{5})(?:(?!\\b(?:code|pass|card|ticket|sticker|fee|charge|rent|permit|pin|key)s?\\b).)*?" +
        "\\b(?:park(?:ing)?|spot|slot|bay|level|basement|floor|pillar)(?: number)?(?: is| hai)? [a-z]{0,2} ?\\d{1,4}\\b(?! (?:code|pass|card|fee|rent)\\b)")
    /** What many notes are about: no word to tell one from another. */
    private val ANY_NOTE = setOf("code", "number", "password", "pin", "card", "pass")
    /** Of how she is asked, not of the note: "forget the note I told you about the locker". */
    private val ASKED_BY = setOf("note", "told", "said", "thing", "remember", "again", "gave", "give", "please")
    /** More of the asking. In "forget the old code" they may tell one note from another, so there she asks first ([unsure]). */
    private val ASKING = setOf("old", "yesterday", "can", "could", "tell", "know", "ask", "sav")
    private const val MIN_STEM = 3
    private val ENDINGS = listOf("ing", "ed", "s")
    private val STOP = setOf(
        "i", "me", "my", "the", "a", "an", "is", "are", "was", "were", "on", "at", "in", "of", "to", "it", "that", "this", "and", "for",
        "you", "your", "we", "our", "s", "m", "ll", "d", "be", "have", "has", "did", "do", "what", "where", "when", "maine", "mera", "meri",
        "mere", "hai", "ka", "ki", "ke", "ko", "pe", "par", "mein", "tha", "thi", "about",
    )
    private val EN_YOU = mapOf("i" to "you", "me" to "you", "my" to "your", "mine" to "yours", "myself" to "yourself", "am" to "are", "i m" to "you're")
    private val HI_YOU = mapOf("maine" to "aapne", "mera" to "aapka", "meri" to "aapki", "mere" to "aapke", "mujhe" to "aapko", "main" to "aap")
    private val CONTRACTIONS = listOf(
        "i m" to "I'm", "i ll" to "I'll", "i ve" to "I've", "i d" to "I'd", "we ll" to "we'll", "we re" to "we're", "we ve" to "we've",
        "you re" to "you're", "you ll" to "you'll", "they re" to "they're", "it s" to "it's", "that s" to "that's", "don t" to "don't",
        "can t" to "can't", "won t" to "won't", "didn t" to "didn't", "isn t" to "isn't", "let s" to "let's", "he s" to "he's", "she s" to "she's",
    )
}

/** Meg's memory sentences, in the turn's language (Hinglish in Latin script). */
class MemoryReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun saved(text: String, replacedOld: Boolean): String {
        val n = Memory.toYou(text, lang)
        return if (replacedOld) t("Updated: $n.", "Update kar diya: $n.") else t("Got it: $n.", "Yaad rakh liya: $n.")
    }

    fun recall(m: Memo, nowMs: Long): String = t("You told me ${ago(nowMs - m.atMs)}: ", "Aapne ${ago(nowMs - m.atMs)} bataya tha: ") +
        Memory.toYou(m.text, lang) + "."

    /** The newest few, for "what do you remember". */
    fun list(memos: List<Memo>): String {
        if (memos.isEmpty()) return empty()
        val shown = memos.take(LIST_MAX).map { Memory.toYou(it.text, lang) }
        val more = memos.size - shown.size
        val head = if (memos.size == 1) t("One note: ", "Ek note: ") else t("${memos.size} notes. ", "${memos.size} notes. ")
        return head + shown.joinToString(". ", postfix = ".") { it.replaceFirstChar { c -> c.uppercase(Locale.US) } } +
            if (more > 0) t(" And $more more.", " Aur $more aur.") else ""
    }

    fun nothingAbout(query: String) =
        if (query == MemoryPhrases.PARK) t("You haven't told me where you parked. Next time say: remember I parked on level 3.",
            "Aapne parking nahi batayi. Agli baar boliye: yaad rakhna gaadi level 3 pe hai.")
        else t("I don't have a note about $query.", "$query ke baare mein koi note nahi hai.")

    fun empty() = t("I'm not remembering anything yet. Say: remember the locker code is 42.",
        "Abhi kuch yaad nahi hai. Boliye: yaad rakhna locker code 42 hai.")

    /** [ask]: before it goes, when it may not be the note meant. */
    fun forgot(m: Memo, ask: Boolean = false): String {
        val n = Memory.toYou(m.text, lang)
        return if (ask) t("Forget this one: $n?", "Yeh bhool jaun: $n?") else t("Forgotten: $n.", "Bhool gayi: $n.")
    }
    fun forgotAll(n: Int, parked: Boolean = false) = when {
        n == 0 && parked -> t("Done. I've forgotten where you parked.", "Theek hai, park wali jagah bhool gayi.")
        n == 0 -> empty()
        else -> {
            val notes = if (n == 1) t("your note", "aapka note") else t("all $n notes", "saare $n notes")
            if (parked) t("Done. I've forgotten $notes, and where you parked.", "Theek hai, $notes aur park wali jagah bhool gayi.")
            else t("Done. I've forgotten $notes.", "Theek hai, $notes bhool gayi.")
        }
    }
    fun nothingToForget(query: String?) = if (query == null) empty() else nothingAbout(query)

    /** "just now", "10 minutes ago", "2 hours ago", "yesterday", "3 days ago". */
    fun ago(ms: Long): String {
        val min = (ms / MS_PER_MIN).coerceAtLeast(0)
        return when {
            min < 2 -> t("just now", "abhi")
            min < MIN_PER_HOUR -> t("$min minutes ago", "$min minute pehle")
            min < 2 * MIN_PER_HOUR -> t("an hour ago", "ek ghante pehle")
            min < MIN_PER_DAY -> t("${min / MIN_PER_HOUR} hours ago", "${min / MIN_PER_HOUR} ghante pehle")
            min < 2 * MIN_PER_DAY -> t("yesterday", "kal")
            else -> t("${min / MIN_PER_DAY} days ago", "${min / MIN_PER_DAY} din pehle")
        }
    }

    private companion object {
        const val LIST_MAX = 3
        const val MS_PER_MIN = 60_000L
        const val MIN_PER_HOUR = 60L
        const val MIN_PER_DAY = 1_440L
    }
}
