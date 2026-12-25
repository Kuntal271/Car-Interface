package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript

/** One number of the phone book as Cockpit's Phone screen lists it. */
data class PhoneRow(val name: String, val number: String, val type: NumberType, val starred: Boolean = false)

/**
 * The phone book for the Phone screen: one row per number, favourites first, and found with the number keys alone, so nobody types on
 * a keyboard while driving. "72" finds Rahul, Sachin's "722" too, and "98" any number with those digits. Pure; built off the main
 * thread, since a phone book can hold thousands.
 */
class PhoneIndex(contacts: List<Contact>) {
    private class Entry(val row: PhoneRow, val words: List<String>, val digits: String)

    private val entries = contacts
        .flatMap { c -> c.numbers.sortedBy { it.type != NumberType.Mobile }.map { PhoneRow(c.name, it.number, it.type, c.starred) } }
        .sortedBy { !it.starred }                          // stable: the phone book's own order within each
        .map { Entry(it, keyed(it.name), it.number.filter(Char::isDigit)) }

    val rows: List<PhoneRow> = entries.map { it.row }

    /** The rows [keys] (digits as typed) could mean: first names, then other names, then numbers with those digits. All when empty. */
    fun find(keys: String): List<PhoneRow> {
        if (keys.isEmpty()) return rows
        val digits = keys.filter(Char::isDigit)
        val name = digits == keys
        return entries.mapNotNull { e ->
            when {
                name && e.words.firstOrNull()?.startsWith(digits) == true -> 0
                name && e.words.any { it.startsWith(digits) } -> 1
                digits.isNotEmpty() && digits in e.digits -> 2
                else -> null
            }?.let { it to e.row }
        }.sortedBy { it.first }.map { it.second }
    }

    /** Who [number] belongs to, whatever country code either is written with. */
    fun nameOf(number: String): String? {
        val d = number.filter(Char::isDigit)
        if (d.length < SHORTEST) return entries.firstOrNull { it.digits == d }?.row?.name
        return entries.firstOrNull { it.digits.takeLast(LOCAL) == d.takeLast(LOCAL) }?.row?.name
    }

    companion object {
        private const val LOCAL = 10
        private const val SHORTEST = 7
        private val KEYS = listOf("abc" to '2', "def" to '3', "ghi" to '4', "jkl" to '5', "mno" to '6', "pqrs" to '7', "tuv" to '8', "wxyz" to '9')
        private val KEY_OF = KEYS.flatMap { (letters, key) -> letters.map { it to key } }.toMap()
        private val GAPS = Regex("[^a-z0-9]+")

        /** [name]'s words as the keys that spell them; a Hindi name by how it sounds. */
        internal fun keyed(name: String): List<String> =
            HinglishScript.toLatin(name).lowercase().split(GAPS).filter { it.isNotEmpty() }
                .map { w -> w.map { KEY_OF[it] ?: it }.joinToString("") }
    }
}
