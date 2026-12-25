package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript

enum class NumberType { Mobile, Work, Home, Other }
data class PhoneNumber(val number: String, val type: NumberType)
/** [id] is the phone book's contact id: two people both saved as "Rahul" stay two contacts. Null in tests and for unsynced entries. [key]: Android's
 *  lookup key, which mostly lasts when the [id] changes (an account synced again, two entries joined). */
data class Contact(val name: String, val numbers: List<PhoneNumber>, val id: Long? = null, val starred: Boolean = false, val key: String? = null)

/** Finds the contact a spoken name means. Pure, so the matching rules are tested without a phone. */
object ContactMatch {
    /**
     * The best-scoring contacts for [spoken] (all of them when several tie), or an empty list. A full-name match beats a first-name
     * match, which beats a near miss of one letter (speech recognisers drop or swap a letter in Indian names: "Arav" for "Aarav").
     *
     * A name in the other script ("rahul" for a contact saved as "राहुल") is looked for only when none matches as it is written.
     */
    fun match(spoken: String, contacts: List<Contact>): List<Contact> =
        match(spoken, contacts) { it }.ifEmpty { match(spoken, contacts, HinglishScript::toLatin) }

    private fun match(spoken: String, contacts: List<Contact>, written: (String) -> String): List<Contact> {
        val q = words(written(spoken))
        if (q.isEmpty()) return emptyList()
        val scored = contacts.filter { it.numbers.isNotEmpty() }.map { it to rate(q, words(written(it.name))) }.filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        // Only true duplicates collapse (the same entry synced twice: same name, same numbers). Two Rahuls with different numbers were
        // merged into one, so Meg called whichever came first instead of asking which.
        return scored.filter { it.second == best }.map { it.first }.distinctBy { c ->
            c.id ?: (c.name.lowercase() to c.numbers.map { n -> n.number.filter(Char::isDigit) }.toSet())
        }
    }

    /** Whether [spoken] names [c] for sure (the full name, its first name, or its words): a near miss of a letter is not sure. */
    fun sure(spoken: String, c: Contact): Boolean =
        rate(words(spoken), words(c.name)) >= SURE || rate(words(HinglishScript.toLatin(spoken)), words(HinglishScript.toLatin(c.name))) >= SURE

    private const val SURE = 70

    /**
     * Honorifics count for nothing beside a name ("Sharma ji"), but someone saved as just "Bhai" or "Uncle" has no other name: words
     * that are all honorifics are looked for in the names as they are written.
     */
    private fun rate(said: List<String>, saved: List<String>): Int {
        val q = said.filter { it !in FILLER }
        return if (q.isEmpty()) score(said, saved) else score(q, saved.filter { it !in FILLER })
    }

    private fun score(q: List<String>, name: List<String>): Int {
        if (name.isEmpty()) return 0
        if (q == name) return 100
        if (q.size <= name.size && name.take(q.size) == q) return 80          // "aarav" -> "aarav mehta"
        if (q.all { it in name }) return 70                                    // "mehta" or "aarav mehta" in any order
        if (q.size == 1 && close(q[0], name[0])) return 50
        if (q.all { t -> name.any { close(t, it) } }) return 40
        return 0
    }

    // The length check first: edit distance is at least the length difference, so a long token never pays for the full table.
    private fun close(a: String, b: String): Boolean =
        a.length >= MIN_FUZZY && b.length >= MIN_FUZZY && Math.abs(a.length - b.length) <= 1 && distance(a, b) <= 1 ||
            a.length <= 2 * b.length && b.length <= 2 * a.length && vowels(a) == vowels(b)     // the spellings shrink at most by half

    private fun vowels(s: String) = s.replace("aa", "a").replace("ee", "i").replace("oo", "u")

    private fun words(s: String) =
        s.lowercase().replace(EMOJI_JOINTS, "").replace(NOT_WORD, " ").split(' ').filter { it.isNotBlank() }.map { RELATIONS[it] ?: it }
    /** What stays of a heart once its picture is gone: a mark, so it stood in the name as a word ("❤️ Mummy" lost to "Mummy Office"). */
    private val EMOJI_JOINTS = Regex("[\\uFE0E\\uFE0F\\u200D\\u20E3]")
    private const val MIN_FUZZY = 4                                    // shorter names differ by one letter too often (Ravi/Rani)
    private val NOT_WORD = Regex("[^\\p{L}\\p{M}\\p{N} ]")         // p{M}: Devanagari vowel signs stay inside the word
    /** Honorifics, and the "wala" of an answer ("Shah wala" for Aarav Shah). */
    private val FILLER = setOf("ji", "bhai", "sir", "madam", "uncle", "aunty", "wala", "wale", "wali")

    /**
     * Mother and father are saved and said in many ways: "Mom" in the book, "mummy ko call karo" or "call mum" (how the recogniser
     * spells it) in the car. Each word of a group stands for the same person, on both sides; "mum" was a contact nobody had.
     */
    private val RELATIONS = mapOf(
        "mom" to "mom", "mum" to "mom", "mummy" to "mom", "mumma" to "mom", "mommy" to "mom", "momma" to "mom", "mother" to "mom",
        "maa" to "mom", "amma" to "mom", "ammi" to "mom", "मम्मी" to "mom", "माँ" to "mom", "मां" to "mom",
        "dad" to "dad", "daddy" to "dad", "papa" to "dad", "pappa" to "dad", "father" to "dad", "abba" to "dad", "appa" to "dad",
        "पापा" to "dad",
    )

    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return d[a.length][b.length]
    }
}
