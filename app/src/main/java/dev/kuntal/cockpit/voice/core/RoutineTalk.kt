package dev.kuntal.cockpit.voice.core

import java.util.Locale

/**
 * A trip the driver makes regularly: to [destination] (what was said to Meg, [label] as shown), usually starting at [usualMin]
 * minutes after midnight, seen on [days] different days.
 */
data class Routine(val destination: String, val label: String, val usualMin: Int, val days: Int)

/** What Meg says when she offers a routine trip, in the turn's language (Hinglish in Latin script). */
class RoutineReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun offer(r: Routine): String {
        val at = clock(r.usualMin)
        return t("Heading to ${r.label}? You usually leave around $at. Shall I start navigation?",
            "${r.label} ja rahe hain? Aap aksar $at baje nikalte hain. Navigation shuru karun?")
    }

    /** The same offer as a notification, when nobody is there to answer (no screen hosts her): it says how to start it instead. */
    fun note(r: Routine): String {
        val at = clock(r.usualMin)
        return t("Heading to ${r.label}? You usually leave around $at. Open Cockpit to start it.",
            "${r.label} ja rahe hain? Aap aksar $at baje nikalte hain. Shuru karne ke liye Cockpit kholiye.")
    }

    fun title() = t("Your usual trip", "Aapki roz ki trip")
    fun okay() = t("Okay.", "Theek hai.")
    fun yesOrNo() = t("Yes or no?", "Haan ya na?")

    private fun clock(min: Int): String = String.format(Locale.US, "%d:%02d", (min / MIN_PER_HOUR) % HOURS, min % MIN_PER_HOUR)

    private companion object {
        const val MIN_PER_HOUR = 60
        const val HOURS = 24
    }
}
