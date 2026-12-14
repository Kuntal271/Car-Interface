package dev.kuntal.cockpit.voice.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "What's the time", "aaj kya date hai", "what day is it": a fact the unit knows, answered at once and offline. They used to read as
 * a question about a note ("what's the <x>") and, with no note about "the time", got "I can only do quick commands". Input is
 * already normalised (lower case, no punctuation).
 */
object ClockPhrases {
    fun parse(s: String): MegCommand? = when (s) {
        in TIME -> MegCommand.Clock(date = false)
        in DATE -> MegCommand.Clock(date = true)
        else -> null
    }

    private val TIME = setOf(
        "what s the time", "what is the time", "what time is it", "what s the time now", "what is the time now", "time", "time please",
        "tell me the time", "what time is it now", "the time", "current time", "time kya hua", "time kya hai", "kya time hua",
        "kya time hai", "kitne baje hain", "kitna baje hai", "kitne baj gaye", "kitna baj gaya", "abhi kitne baje hain", "samay kya hua",
        "टाइम क्या हुआ", "कितने बजे हैं", "समय क्या हुआ",
    )
    private val DATE = setOf(
        "what s the date", "what is the date", "what s the date today", "what is the date today", "what s today s date",
        "what is today s date", "today s date", "date", "the date", "what day is it", "what day is it today", "what day is today",
        "which day is it", "aaj kya date hai", "aaj ki date kya hai", "aaj kaun sa din hai", "aaj kya din hai", "date kya hai",
        "aaj kitni tareekh hai", "aaj kitni tarikh hai", "tareekh kya hai", "आज क्या तारीख है", "आज कौन सा दिन है",
    )
}

/** What she says about the time or the date, in the turn's language. [zone]: the unit's time zone id ("Asia/Kolkata"). */
class ClockReplies(private val lang: Lang) {
    fun say(date: Boolean, nowMs: Long, zone: String): String {
        val t = Instant.ofEpochMilli(nowMs).atZone(runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.of(DEFAULT_ZONE)))
        return if (date) {
            val d = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH).format(t)
            if (lang == Lang.En) "It's $d." else "Aaj $d hai."
        } else {
            val h = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(t)
            if (lang == Lang.En) "It's $h." else "Abhi $h hue hain."
        }
    }

    companion object {
        const val DEFAULT_ZONE = "Asia/Kolkata"
    }
}
