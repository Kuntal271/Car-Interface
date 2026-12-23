package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript

/**
 * The command words of a sentence as the phrase books of the cockpit's controls spell them. The table is [HinglishScript]'s, the one
 * every recogniser's text goes through; here only words differ that those phrases spell their own way ("naksha" is the map, "ye"
 * is "yeh"). A word not in the table stays as it is (a name, a song).
 */
internal object HindiWords {
    fun latin(s: String): String {
        val hindi = s.any { it in '\u0900'..'\u097F' }
        if (!hindi && OWN.keys.none { it in s }) return s                        // most sentences, and asked several times a turn
        return s.split(' ').joinToString(" ") { w -> OWN[w] ?: OWN[HinglishScript.known(w)] ?: HinglishScript.known(w) ?: w }
    }

    private val OWN = mapOf("naksha" to "map", "नक्शा" to "map", "ye" to "yeh", "setting" to "settings")
}
