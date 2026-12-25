package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.WallClock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/*
 * Timed reminders by voice (backlog item 9): "remind me in 20 minutes to call Rahul", "remind me at 6 to pick up the cake",
 * "20 minute baad yaad dilana", "kal subah 8 baje yaad dilana", "what are my reminders", "cancel the cake one", "10 minute baad phir".
 * The words become a [ReminderWhen]; the planner turns it into a time from the clock and zone ([ReminderPlan]); the app keeps the
 * reminders and says each when it comes due, through the same path as a car alert (voice/android/MegReminders).
 */

/** One reminder: due at [atMs] (wall clock), with the driver's own words [text] (null: "remind me in 20 minutes"); found missed at [missedMs]. */
data class Reminder(
    val id: Long, val atMs: Long, val text: String?, val setMs: Long, val saidMs: Long? = null, val missed: Boolean = false, val lang: Lang = Lang.En,
    val missedMs: Long? = null,
)

/** When, as said: in so many [minutes], or at a clock time ([hour] 0-23 when [pm] is known, else 1-12), maybe on a [day]. */
sealed interface ReminderWhen {
    data class In(val minutes: Int) : ReminderWhen
    data class At(val hour: Int, val minute: Int = 0, val pm: Boolean? = null, val day: ReminderDay? = null) : ReminderWhen
    /** By a date ("on 5 January") or, [again], over and over ("every day at 9"): she can keep neither and says so ([ReminderBeyond]). */
    data class Beyond(val again: Boolean) : ReminderWhen
}

/** The words of a reminder. */
object ReminderPhrases {
    fun parse(said: String): MegCommand? {
        val s = SpokenClock.words(ReminderWords.figures(said))
        return DriveReminderPhrases.parse(s) ?: list(s) ?: cancel(s) ?: snooze(s) ?: set(s)
    }

    private val LIST = Regex("^(?:what are|what s|whats|show|show me|tell me|read|list)(?: all)? (?:my |the )?reminders(?: please)?$|" +
        "^(?:do i have|have i got|are there) any reminders$|^(?:what|which) reminders (?:do i have|have i got|are (?:set|there|on))$|" +
        "^(?:any|my) reminders$|^(?:mere |meri )?reminders?(?: kya hain| kya hai| batao| dikhao)$")
    private val CANCEL = Regex("^(?:cancel|delete|remove|clear|forget)(?: all)? (?:my |the |that |this )?(.*?) ?reminders?(?: one)?$|" +
        "^(?:cancel|delete|remove|forget) the (.+?) one$|^(.*?) ?(?:wala )?reminders? (?:cancel|hatao|hata do|band|delete) ?(?:karo|kar do)?$")
    private val SNOOZE = Regex("^(?:snooze(?: it| that)?(?: for)?|remind me again(?: in)?|again in|phir se yaad dilana|yaad dilana phir)(?: (.+?))?$|" +
        "^(.+?) (?:baad|mein) (?:phir|phir se|dobara)(?: yaad dilana| batana| bolna)?$")

    private fun list(s: String) = if (LIST.matches(s)) MegCommand.Reminders else null

    /** "Forget the reminder about the gas": the reminder, not a note called that. */
    private val CANCEL_ABOUT = Regex("^(?:cancel|delete|remove|clear|forget) (?:my |the |that )?reminder (?:about|for|to) (?:the |my )?(.+)$")

    /** The newest note ([MemoryPhrases]), not a reminder called "last". */
    private const val LAST_NOTE = "forget the last one"

    private fun cancel(s: String): MegCommand? {
        CANCEL_ABOUT.matchEntire(s)?.let { return MegCommand.CancelReminder(it.groupValues[1]) }
        val m = CANCEL.matchEntire(s)?.takeIf { s != LAST_NOTE } ?: return null
        val which = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.removeSuffix(" wala")
        // "cancel all my reminders", "saare reminder hata do": every one, never a reminder called "saare"
        if (s.split(' ').any { it in ALL } || which in ALL) return MegCommand.CancelReminder("all")
        return MegCommand.CancelReminder(which?.takeUnless { it in ANY })
    }

    private fun snooze(s: String): MegCommand? {
        val m = SNOOZE.matchEntire(s) ?: return null
        val said = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }
        val minutes = said?.let { ReminderWords.duration(it.removePrefix("in ").removePrefix("for ")) } ?: if (said == null) SNOOZE_MIN else return null
        return MegCommand.SnoozeReminder(minutes)
    }

    /** "Remind me in 20 minutes to call Rahul", "remind me to call Rahul at 6", "20 minute baad yaad dilana ki ...". */
    private fun set(s: String): MegCommand? {
        // "reminder mat lagana abhi": no reminder wanted
        val asked = EN.matchEntire(s)?.groupValues?.get(1) ?: HI.matchEntire(s)?.let { it.groupValues[1] + " " + it.groupValues[2] }
        val rest = asked?.takeIf { s.split(' ').none { w -> w in NOT_NOW } } ?: return null
        val heard = ReminderWords.split(rest.trim())
        val said = heard.time
        val text = heard.text
        // "remind me about the locker code" with no time is a note read back (MemoryPhrases), not a reminder
        // and "remind me why we married" is talk: no time in it, and a question in place of a thing to do
        if (said == null && rest.trim().substringBefore(' ') in NO_REMINDER) return null
        // a word of time left over ("saadhe", "quarter", "kal" away from its time) is a time not fully understood: she asks "When?",
        // never sets a guess
        val clear = !SpokenClock.left(text) && !(said is ReminderWhen.At && ReminderDays.left(text))
        if (clear) return MegCommand.SetReminder(said, ReminderWords.text(text), heard.day)
        return MegCommand.SetReminder(null, ReminderWords.text(SpokenClock.without(text)), heard.day)
    }

    private val EN = Regex("^(?:please )?(?:remind me|set a reminder|set reminder|add a reminder|reminder)" +
        "(?: (?:lagao|laga do|lagana|set karo|set kar do))?(?: (.*))?$")
    private val HI = Regex("^(.*?) ?(?:yaad dilana|yaad dila dena|yaad dila do|yaad dilao|yaad dilaana|remind karna|remind kar dena) ?(.*)$")
    private val NO_REMINDER = setOf("about", "why", "how", "who", "what", "where", "which")
    private val ANY = setOf("", "the", "my", "that", "this")
    private val NOT_NOW = setOf("mat", "nahi", "nahin", "don", "dont", "मत", "नहीं")
    private val ALL = setOf("all", "saare", "sare", "saari", "sari", "sab", "sabhi", "sab ke sab", "every", "all my", "all the", "sab reminders")
    const val SNOOZE_MIN = 10
}

/**
 * "Remind me when I go over 80", "80 se upar jaun to batana", "remind me to take a break every 2 hours": Settings > Driving's speed and
 * break reminders (team car), set through the settings' own path, never a timed reminder or a note. A figure that is no choice takes
 * the nearest one, and her answer names it. "Remind me in 2 hours to take a break" stays a timed reminder.
 */
object DriveReminderPhrases {
    private const val UNIT = "(?: km h| kmph| km per hour| kilometres per hour| kilometers per hour| kmh)?"
    private val SPEED = Regex("^(?:please )?(?:remind me|tell me|tell me off|warn me|alert me|let me know|shout|beep|batana)" +
        "(?: when| if| whenever| jab)(?: i| we)?" +
        "(?: go| drive| am going| am driving| cross| exceed| hit| reach| go above| go over| goes over| crosses)" +
        "(?: over| above| past| faster than)? (\\d{2,3})$UNIT$")
    private val SPEED_HI = Regex("^(?:jab )?(\\d{2,3})$UNIT (?:se )?(?:upar|zyada|paar|cross)(?: jaun| jaaun| jau| jaye| jaaye| ho| karun| karoon)?" +
        "(?: to| toh)? (?:batana|bata dena|bolna|bol dena|yaad dilana|warn karna|alert karna)$")
    private val BREAK = Regex("^(?:please )?(?:remind me|tell me)(?: to)? (?:take|have)(?: a)? breaks? every (\\d|an|a) hours?$|" +
        "^har (\\d) ghante(?: mein| me| pe)? break(?: lene)?(?: ke liye)? (?:yaad dilana|batana)$|" +
        "^(\\d) ghante (?:mein|me) ek baar break (?:ka |lene ka |ke liye |lene ko )?(?:bolna|bol dena|batana|bata dena|yaad dilana)$")

    /** "Set my speed alert to 90", "make my speed alert ninety", "speed limit 60 pe laga do", "speed alert 100 pe set karo". */
    private val SPEED_SET = Regex("^(?:please )?(?:(?:set|make|put|change|keep)(?: my| the)? speed (?:alert|limit|warning|reminder)(?: to| at| as| on)? " +
        "(\\d{2,3})$UNIT|speed (?:alert|limit|warning|reminder)(?: ko)? (\\d{2,3})$UNIT(?: pe| par| on| at| to)?" +
        "(?: set karo| set kar do| laga do| lagao| kar do| karo| rakho| rakh do| set)?|" +
        "(?:alert|warn) me (?:above|over|past) (\\d{2,3})$UNIT)$")
    /** "Stop nagging me about breaks", "no more break reminders", "break reminder band karo": the break reminder off. */
    private val BREAK_OFF = Regex("^(?:please )?(?:stop (?:nagging|bugging|reminding|telling) me (?:about|to take) (?:the )?breaks?|" +
        "no more break reminders?|(?:turn off|switch off|disable) (?:the )?break reminders?|break (?:reminders? )?(?:wala )?(?:alert )?" +
        "(?:band karo|band kar do|bandh karo|mat yaad dilana))$")

    /** Hindi figures a speed is said in, and "a hundred and ten" as one figure (the reminder words leave "100 and 10"). */
    private fun speeds(said: String): String {
        var s = " $said "
        SPEED_WORDS.forEach { (w, n) -> s = s.replace(" $w ", " $n ") }
        s = Regex(" (?:a |one )?100 and (\\d{1,2}) ").replace(s) { m -> " ${HUNDRED + m.groupValues[1].toInt()} " }
        return s.replace(" a 100 ", " 100 ").trim()
    }

    private const val HUNDRED = 100
    private val SPEED_WORDS = listOf("ek sau bees" to 120, "ek sau dus" to 110, "saath" to 60, "sattar" to 70, "assi" to 80, "nabbe" to 90,
        "ek sau" to 100, "sau" to 100)

    fun parse(said: String): MegCommand? {
        val s = speeds(said)
        if (BREAK_OFF.matches(s)) return MegCommand.SetPref("breakReminder", "0")
        val speed = SPEED_SET.matchEntire(s) ?: SPEED.matchEntire(s) ?: SPEED_HI.matchEntire(s)
        speed?.let { m -> return nearest("speedReminder", m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()) }
        val h = BREAK.matchEntire(s)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return null
        return nearest("breakReminder", if (h == "an" || h == "a") 1 else h.toInt())
    }

    /** The choice nearest [value] among the setting's own (off left out). */
    private fun nearest(key: String, value: Int): MegCommand? {
        val ids = PrefTable.of(key)?.options?.mapNotNull { it.id.toIntOrNull() }?.filter { it > 0 } ?: return null
        // halfway between two (95): the higher one, as a speed is rounded
        return ids.minWithOrNull(compareBy<Int>({ kotlin.math.abs(it - value) }, { -it }))?.let { MegCommand.SetPref(key, it.toString(), asked = value) }
    }
}

/** Figures, durations and clock times in the words of a reminder, English and Hinglish. */
object ReminderWords {
    private val ONES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen").withIndex().associate { (i, w) -> w to i }
    private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80,
        "ninety" to 90, "hundred" to 100)
    private val HI = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "che" to 6,
        "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "baarah" to 12, "pandrah" to 15, "bees" to 20,
        "pachchis" to 25, "tees" to 30, "chalis" to 40, "pachas" to 50, "terah" to 13, "chaudah" to 14, "solah" to 16, "satrah" to 17, "atharah" to 18,
        "unnis" to 19, "paintis" to 35, "paintees" to 35, "paintalis" to 45, "paintaalis" to 45, "pachpan" to 55)
    /** A Hindi figure only before what it counts or "baje": "do" and "ek" are everyday words too. */
    private val COUNTED = setOf("minute", "minutes", "min", "mins", "minat", "ghante", "ghanta", "baje", "bajke", "hour", "hours")

    /** [said] with every number word as a figure: "twenty five minutes" -> "25 minutes", "paanch baje" -> "5 baje". */
    fun figures(said: String): String {
        val w = said.split(' ').filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        var i = 0
        while (i < w.size) {
            val x = w[i]
            // "the cake one" is no figure: "one" only before what it counts
            val counted = w.getOrNull(i + 1) in COUNTED
            val v = ONES[x]?.takeIf { x != "one" || counted } ?: TENS[x] ?: HI[x]?.takeIf { counted || HI.getValue(x) >= TEN }
            if (v != null && x in TENS && ONES[w.getOrNull(i + 1)]?.let { it in 1 until TEN } == true) {
                out += (v + ONES.getValue(w[i + 1])).toString(); i += 2; continue
            }
            out += v?.toString() ?: x
            i++
        }
        return out.joinToString(" ")
    }

    private const val TEN = 10
    private const val HOUR = 60
    private const val HALF = 30
    private const val QUARTER = 15

    private const val N = "(\\d{1,3})"
    private const val MIN = "(?:minutes?|mins?|minat|mint)"
    private const val HRS = "(?:hours?|hrs?|ghante|ghanta)"
    /** A length of time, as said: "20 minutes", "an hour and a half", "aadhe ghante", "sava ghanta", "1 hour 15 minutes". */
    private val DUR = Regex("(?:$N $HRS(?: and)?(?: $N $MIN)?|$N $MIN|half an hour|an hour and a half|$N and a half $HRS|an hour|a minute|" +
        "a quarter of an hour|quarter of an hour|aadha ghanta|aadhe ghante|sava ghanta|sava ghante|dedh ghanta|dedh ghante|dhai ghante|" +
        "paune $N ghante|ek ghanta|ek ghante)")
    private val IN = listOf(Regex("\\b(?:in|after) ($DUR)\\b"), Regex("(?<!\\bhar )\\b($DUR) (?:ke baad|baad|mein|me)\\b"))
    /** Said of the thing to do as often as of the reminder ("walk for 20 minutes"): the time only when no other is said. */
    private val MAYBE_IN = listOf(Regex("\\bfor ($DUR)\\b"), Regex("\\b($DUR) (?:later|from now)\\b"))
    private const val AMPM = "(?: ?(am|pm|a m|p m|o clock))"
    /** "for 8 tonight" is a time too, but only with the part of the day said: "for 2 people" is none. */
    private const val FOR_TIME = "for(?= \\d{1,2}(?: \\d{2})? ?(?:am|pm|a m|p m|o clock|tonight|tomorrow|kal|in the morning|in the evening|at night)\\b)"
    private val AT_EN = Regex("\\b(?:at|$FOR_TIME) $N(?: $N)?$AMPM?\\b|\\b$N(?: $N)? ?(am|pm)\\b")
    /** "5 baje", "saade 5 baje", "5 bajke 10 minute baje", and "6 30 baje" as "6:30 baje" is written. */
    private val AT_HI = Regex("\\b(?:(saade|sava|paune) )?(?:([01]?\\d|2[0-3]) ([0-5]\\d)|$N(?: bajke $N(?: minute)?)?) baje\\b")

    /** The length of [said] in minutes, or null when it is no length of time. */
    fun duration(said: String): Int? {
        val m = DUR.matchEntire(said.trim()) ?: return null
        val g = m.groupValues
        val fixed = mapOf("half an hour" to HALF, "an hour and a half" to HOUR + HALF, "an hour" to HOUR, "a minute" to 1,
            "a quarter of an hour" to QUARTER, "quarter of an hour" to QUARTER, "aadha ghanta" to HALF, "aadhe ghante" to HALF,
            "sava ghanta" to HOUR + QUARTER, "sava ghante" to HOUR + QUARTER, "dedh ghanta" to HOUR + HALF, "dedh ghante" to HOUR + HALF,
            "dhai ghante" to 2 * HOUR + HALF, "ek ghanta" to HOUR, "ek ghante" to HOUR)
        val hours = g[G1]
        val plus = g[G2]
        val mins = g[G3]
        val andHalf = g[G4]
        val toQuarter = g[G5]
        return fixed[m.value] ?: when {
            hours.isNotEmpty() -> hours.toInt() * HOUR + (plus.toIntOrNull() ?: 0)
            mins.isNotEmpty() -> mins.toInt()
            andHalf.isNotEmpty() -> andHalf.toInt() * HOUR + HALF
            toQuarter.isNotEmpty() -> toQuarter.toInt() * HOUR - QUARTER
            else -> null
        }?.takeIf { it > 0 }
    }

    /** The [time] said, the [text] left of the driver's words, and the [day] when no clock time came with it. */
    class Heard(val time: ReminderWhen?, val text: String, val day: SaidDay? = null)

    /** The time said in [rest], with its day wherever it stands, and what is left. */
    fun split(rest: String): Heard {
        (ReminderBeyond.first(rest) ?: length(rest, IN))?.let { return it }
        val m = AT_EN.find(rest) ?: AT_HI.find(rest)
        val clock = m?.let { if (it.value.endsWith("baje")) hindi(it.groupValues) else english(it.groupValues) }
        val heard = if (m == null || clock == null) {
            val t = ReminderDays.alone(rest)
            val day = t.said.takeIf { it != SaidDay() }
            (if (day == null) length(rest, MAYBE_IN) else null) ?: Heard(null, "${t.before} ${t.after}", day)
        } else {
            val before = rest.substring(0, m.range.first)
            val after = rest.substring(m.range.last + 1)
            ReminderBeyond.beside(before, after) ?: ReminderDays.around(before, after).let { t ->
                Heard(ReminderDays.at(clock.hour, clock.minute, clock.pm, t.said), "${t.before} ${t.after}")
            }
        }
        return ReminderBeyond.last(rest, heard) ?: heard
    }

    private fun length(rest: String, by: List<Regex>): Heard? = by.firstNotNullOfOrNull { rx ->
        rx.find(rest)?.let { m -> duration(m.groupValues[1])?.let { Heard(ReminderWhen.In(it), rest.removeRange(m.range)) } }
    }

    /** Just a time ("at 6", "in 20 minutes", "20 minute baad", "kal subah 8 baje"): the answer to "When?". */
    fun time(said: String): ReminderWhen? {
        val s = SpokenClock.words(figures(said))
        duration(s)?.let { return ReminderWhen.In(it) }
        // "7" and "2 30" are clock times only with an "at" before them; "20 minute baad" is whole as it stands
        val bare = s.firstOrNull()?.isDigit() == true
        return sequenceOf(s, "at $s".takeIf { bare }).filterNotNull().map(::split)
            .firstOrNull { it.time != null && (it.text.isBlank() || it.text.trim() in setOf("please", "karo", "kar do")) }?.time
    }

    private fun english(g: List<String>): ReminderWhen.At? {
        val h = g[G1].ifEmpty { g[G4] }.toIntOrNull() ?: return null
        val pm = when (g[G3].ifEmpty { g[G6] }.replace(" ", "")) { "pm" -> true; "am" -> false; else -> null }
        return clock(h, g[G2].ifEmpty { g[G5] }.toIntOrNull() ?: 0, pm)
    }

    private fun hindi(g: List<String>): ReminderWhen.At? {
        val hour = g[G2].ifEmpty { g[G4] }.toIntOrNull() ?: return null
        val (h, m) = hindiClock(g[G1], hour, g[G3].ifEmpty { g[G5] }.toIntOrNull())
        return clock(h, m, null)
    }

    private const val G6 = 6
    private const val G1 = 1
    private const val G2 = 2
    private const val G3 = 3
    private const val G4 = 4
    private const val G5 = 5

    /** "Saade 5 baje" is 5:30, "sava 5" 5:15, "paune 5" 4:45. */
    private fun hindiClock(prefix: String, h: Int, m: Int?): Pair<Int, Int> = when (prefix) {
        "saade" -> h to HALF
        "sava" -> h to QUARTER
        "paune" -> (if (h == 1) NOON else h - 1) to (HOUR - QUARTER)
        else -> h to (m ?: 0)
    }

    private fun clock(h: Int, m: Int, pm: Boolean?): ReminderWhen.At? = when {
        h !in 0..HOURS_MAX || m !in 0 until HOUR -> null
        h > NOON -> ReminderWhen.At(h, m, true)
        h == 0 -> ReminderWhen.At(0, m, false)
        else -> ReminderWhen.At(h, m, pm)
    }

    private const val HOURS_MAX = 23
    private const val NOON = 12

    /** The driver's words, without the joints around them: "to call Rahul" is "call Rahul"; nothing left is no text. */
    fun text(left: String): String? {
        var t = left.trim().replace(Regex(" +"), " ")
        for (p in listOf("to ", "about ", "that ", "ki ", "ke ", "for ")) t = t.removePrefix(p)
        for (p in listOf(" please", " ki", " ko", " mujhe", " na", " ka", " ke")) t = t.removeSuffix(p)
        return t.trim().takeIf { it.isNotEmpty() && it !in setOf("me", "mujhe", "please") }
    }
}

/** Clock and length words as people say them, put in the one spelling [ReminderWords] reads; and what is left of a time not understood. */
object SpokenClock {
    /**
     * Clock and length words in one spelling the rules read: "quarter past 6" is "6 15", "half past 4" "4 30", "quarter to 6" "5 45";
     * "sadhe 4 baje" is "saade 4 baje", "dedh baje" 1:30, "dhaai baje" 2:30, "saadhe 3 ghante" three and a half hours;
     * "ten past 6" is "6 10" and "6.30" "6 30", where they can only be a clock time ("20.50 litres" is none).
     */
    fun words(said: String): String {
        var s = " $said ".replace(" at midnight ", " at 12 at night ").replace(" at noon ", " at 12 pm ")
            .replace(Regex(" aadhi raat (?:ko |mein |me )?"), " raat 12 baje ")
        if ('.' in s) DOTS.forEach { rx -> s = rx.replace(s, "$1 $2") }
        SPELLINGS.forEach { (rx, to) -> s = rx.replace(s, to) }
        s = PAST.replace(s) { m -> " ${m.groupValues[2]} ${if (m.groupValues[1] == "quarter") QUARTER else HALF} " }
        s = TO.replace(s) { m -> " ${before(m.groupValues[1].toInt())} ${HOUR - QUARTER} " }
        if (" past " in s || " to " in s) MINUTES.forEach { rx ->
            s = rx.replace(s) { m ->
                val (mins, side, hour) = m.destructured
                if (side == "past") "$hour ${mins.padStart(2, '0')}" else "${before(hour.toInt())} ${"${HOUR - mins.toInt()}".padStart(2, '0')}"
            }
        }
        return s.trim()
    }

    private fun before(hour: Int) = if (hour == 1) NOON else hour - 1

    /** True when [left] still holds a word of time: the time was not fully understood. */
    fun left(left: String): Boolean = left.split(' ').any { it in TIME_WORDS } || HALF_SAID.containsMatchIn(left)

    /** [left] without stray words of time, for the text kept when she asks "When?". */
    fun without(left: String): String =
        HALF_SAID.replace(left, " ").split(' ')
            .filter { it.isNotEmpty() && it !in TIME_WORDS && it != "at" && it.toIntOrNull() == null && it !in CLOCK_FIGURES }
            .joinToString(" ")

    private val TIME_WORDS = setOf("saade", "sava", "paune", "dedh", "dhai", "baje", "bajke")
    /** An hour said in words that the figures left as it was ("sadhe paanch" with no "baje"). */
    private val CLOCK_FIGURES = WordRule.words("one two three four five six seven eight nine ten eleven twelve ek do teen char chaar paanch panch " +
        "chhe che saat aath nau das gyarah barah baarah")
    private val HALF_SAID = Regex("\\b(?:quarter|half) (?:past|to)\\b|\\bo clock\\b")
    private const val DOTTED = "([01]?\\d|2[0-3])\\.([0-5]\\d)"
    private val DOTS = listOf(Regex("(?<= at )$DOTTED(?= )"), Regex("(?<= )$DOTTED(?= ?(?:am|pm|a m|p m|baje) )"), Regex("(?<=^ )$DOTTED(?= $)"))
    private val SPELLINGS = listOf(
        Regex(" (?:sadhe|saadhe|sade|saade|saadhey|sadey) ") to " saade ", Regex(" (?:sawa|savaa|sawaa|sava) ") to " sava ",
        Regex(" (?:pone|paune|pauney) ") to " paune ", Regex(" (?:dhaai|dhayi|dhaayi|dhai|adhai|addhai) ") to " dhai ",
        Regex(" (?:derh|dedh) ") to " dedh ",
        Regex(" (past|to) one ") to " $1 1 ", Regex(" dedh baje ") to " saade 1 baje ", Regex(" dhai baje ") to " saade 2 baje ",
        Regex(" saade (\\d{1,2}) (ghante|ghanta|hours?) ") to " $1 and a half $2 ",
        Regex(" sava (\\d{1,2}) (ghante|ghanta|hours?) ") to " $1 $2 15 minute ",
    )
    private val PAST = Regex(" (quarter|half) past (\\d{1,2}) ")
    private val TO = Regex(" quarter to (\\d{1,2}) ")
    /** "At ten past 6", "at 5 minutes to 6", or that alone as an answer: minutes in fives, never a range ("5 to 10 minutes baad"). */
    private const val PAST_TO = "(5|10|20|25|35|40|50|55)(?: minutes?)? (past|to) (1[0-2]|[1-9])"
    private val MINUTES = listOf(Regex("(?<= at )$PAST_TO(?= )(?! (?:minutes?|mins?|minat|hours?|ghante|days?|din|people|log)\\b)"),
        Regex("(?<=^ )$PAST_TO(?= $| (?:am|pm|a m|p m|in the|at night|tonight|today|tomorrow)\\b)"))

    private const val HOUR = 60
    private const val HALF = 30
    private const val QUARTER = 15
    private const val NOON = 12
}

/** What a reminder asked for comes to, from the clock and zone as they are now. Pure: the change itself is an [Effect]. */
object ReminderPlan {
    fun set(cmd: MegCommand.SetReminder, ctx: PlanContext): Outcome {
        val r = ReminderReplies(ctx.lang)
        val w = cmd.time ?: return Outcome.Ask(r.ask.whenQ(), r.ask.hintWhen(), Question.ReminderWhen(cmd.text, cmd.day))
        if (w is ReminderWhen.Beyond) return Outcome.Say(ReminderBeyond.says(w, ctx.lang))
        val now = ctx.nowMs()
        // "at 6" by a clock that is not set is no time at all; "in 20 minutes" is counted, whatever the clock says (ReminderBook)
        if (w is ReminderWhen.At && !WallClock.plausible(now)) return Outcome.Say(Replies(ctx.lang).clockNotSet())
        val at = due(w, now, ctx.zone)
        return Outcome.Done(listOf(Effect.Remind(at, cmd.text, ctx.lang)), r.set(cmd.text, at, w is ReminderWhen.In, now, ctx.zone))
    }

    /**
     * The answer to "When?": a time. A day or a part of it alone ("in the evening") is kept and the hour asked for; anything else that is
     * no command of its own is asked again, so the reminder is not lost to one mishearing (the controller ends it: MAX_REASKS).
     */
    fun answer(q: Question.ReminderWhen, text: String, ctx: PlanContext): Outcome {
        val s = LocalGrammar.normalize(text)
        val w = ReminderWords.time(s) ?: CHANGED.find(s)?.let { ReminderWords.time(it.groupValues[1]) }
        if (w != null) return answered(q, w, ctx)
        val day = sequenceOf(s, "$s ko").map { ReminderDays.alone(it) }.firstOrNull { it.before.isBlank() && it.after.isBlank() }?.said
        val command = LocalGrammar.parse(text)?.command?.takeIf { day == null && it !is MegCommand.Loose }
        if (command is MegCommand.SetReminder) return set(command.copy(text = command.text ?: q.text), ctx)
        if (command != null) return Planner.plan(command, ctx)
        val known = SaidDay(day?.day ?: q.day?.day, day?.part ?: q.day?.part).takeIf { it != SaidDay() }
        val ask = ReminderReplies(ctx.lang).ask
        return Outcome.Ask(ask.whatTime(known), ask.hintWhen(), Question.ReminderWhen(q.text, known))
    }

    private fun answered(q: Question.ReminderWhen, w: ReminderWhen, ctx: PlanContext): Outcome {
        if (w is ReminderWhen.Beyond) return Outcome.Ask(ReminderBeyond.says(w, ctx.lang), ReminderAsks(ctx.lang).hintWhen(), q)
        // "Tomorrow to call Rahul", "When?", "6 pm": the day was said already
        val at = q.day?.let { day -> (w as? ReminderWhen.At)?.takeIf { it.day == null }?.let { ReminderDays.at(it.hour, it.minute, it.pm, day) } }
        return set(MegCommand.SetReminder(at ?: w, q.text), ctx)
    }

    /** "At 6, no, 7", "no make it 7": the time said last. */
    private val CHANGED = Regex("^(?:.* )?(?:no|nahi|nahin|sorry|make it|i mean|actually) (.+)$")

    fun list(ctx: PlanContext): Outcome {
        val r = ReminderReplies(ctx.lang)
        val open = ctx.reminders().filter { it.saidMs == null }.sortedBy { it.atMs }
        return Outcome.Say(if (open.isEmpty()) r.ask.none() else r.list(open, ctx.nowMs(), ctx.zone))
    }

    /** The reminders already kept: listed, cancelled or said again later. */
    fun kept(cmd: MegCommand, ctx: PlanContext): Outcome = when (cmd) {
        is MegCommand.CancelReminder -> ReminderPick.cancel(cmd, ctx)
        is MegCommand.SnoozeReminder -> snooze(cmd, ctx)
        else -> list(ctx)
    }

    /** The answer to "Which one?" ([ReminderPick]). */
    fun pick(q: Question.PickReminder, a: MegCommand?, text: String, ctx: PlanContext): Outcome = ReminderPick.pick(q, a, text, ctx)

    /** "10 minute baad phir": the reminder just said, again later. */
    fun snooze(cmd: MegCommand.SnoozeReminder, ctx: PlanContext): Outcome {
        val r = ReminderReplies(ctx.lang)
        val now = ctx.nowMs()
        val last = ctx.reminders().filter { it.saidMs != null && now - it.saidMs <= SNOOZE_WINDOW_MS }.maxByOrNull { it.saidMs ?: 0L }
            ?: return Outcome.Say(r.ask.nothingToSnooze())
        val at = now + cmd.minutes * MINUTE_MS
        return Outcome.Done(listOf(Effect.Remind(at, last.text, ctx.lang)), r.set(last.text, at, true, now, ctx.zone))
    }

    /** The wall-clock time [w] names, from [now] in [zone]: "at 6" is the next 6 o'clock, morning or evening. */
    fun due(w: ReminderWhen, now: Long, zone: String): Long = when (w) {
        is ReminderWhen.Beyond -> error("never kept: ReminderPlan.set turns it down")
        is ReminderWhen.In -> now + w.minutes * MINUTE_MS
        is ReminderWhen.At -> {
            val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())
            val t = Instant.ofEpochMilli(now).atZone(z)
            val hours = when (w.pm) {
                true -> listOf(if (w.hour < NOON) w.hour + NOON else w.hour)
                false -> listOf(if (w.hour == NOON) 0 else w.hour)
                null -> listOf(w.hour % NOON, w.hour % NOON + NOON)
            }
            // the coming weekday, today's own when the time is still ahead, else a week on
            val ahead = w.day?.weekday?.let { (it.value - t.dayOfWeek.value + WEEK) % WEEK } ?: 0
            val base = t.truncatedTo(ChronoUnit.DAYS).plusDays((w.day?.days ?: 0).toLong() + ahead)
            val turns = if (w.day?.weekday != null) listOf(0, WEEK) else listOf(0, 1, 2)
            turns.asSequence().flatMap { d -> hours.asSequence().map { h -> base.plusDays(d.toLong()).withHour(h).withMinute(w.minute) } }
                .first { it.isAfter(t) }.toInstant().toEpochMilli()
        }
    }

    private const val NOON = 12
    private const val WEEK = 7
    const val MINUTE_MS = 60_000L
    /** "10 minute baad phir" takes the reminder said in the last this long. */
    const val SNOOZE_WINDOW_MS = 10 * MINUTE_MS
}

/** Her words about reminders. */
class ReminderReplies(private val lang: Lang) {
    /** Her questions and her "no" about reminders. */
    val ask = ReminderAsks(lang)
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun clock(atMs: Long, zone: String): String {
        val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())
        val at: ZonedDateTime = Instant.ofEpochMilli(atMs).atZone(z)
        val h = at.hour % HALF_DAY
        return "${if (h == 0) HALF_DAY else h}:${"%02d".format(at.minute)} ${if (at.hour < HALF_DAY) "am" else "pm"}"
    }

    /** The day of [atMs] from [nowMs]'s: nothing today, "tomorrow", "in 2 days", "yesterday", "3 days ago" (qa-drive 39, 47). */
    private fun day(atMs: Long, nowMs: Long, zone: String): String {
        val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())
        val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(nowMs).atZone(z).toLocalDate(), Instant.ofEpochMilli(atMs).atZone(z).toLocalDate())
        return when {
            days == 0L -> ""
            days == 1L -> t(" tomorrow", " kal")
            days == -1L -> t(" yesterday", " kal (beeta)")
            days < 0 -> t(" ${-days} days ago", " ${-days} din pehle")
            else -> t(" in $days days", " $days din baad")
        }
    }

    /** Its time and its day, as the notes page and the list say it. */
    fun at(atMs: Long, nowMs: Long, zone: String): String = clock(atMs, zone) + day(atMs, nowMs, zone)

    fun set(text: String?, atMs: Long, relative: Boolean, nowMs: Long, zone: String): String {
        val time = clock(atMs, zone) + day(atMs, nowMs, zone)
        val mins = ((atMs - nowMs + ReminderPlan.MINUTE_MS - 1) / ReminderPlan.MINUTE_MS).toInt()
        // the unit's clock is not set yet: the time it would name is wrong, the minutes are not
        val named = !relative || WallClock.plausible(nowMs)
        val whenEn = if (!relative) "At $time" else "In ${span(mins, true)}," + if (named) " at $time," else ""
        val whenHi = if (!relative) "$time pe" else "${span(mins, false)} baad," + if (named) " $time pe," else ""
        return if (text == null) t("$whenEn I'll tell you it's time.", "$whenHi main bata dungi ki time ho gaya.")
            else t("$whenEn I'll remind you: $text.", "$whenHi yaad dila dungi: $text.")
    }

    private fun span(mins: Int, en: Boolean): String {
        val h = mins / HOUR
        val m = mins % HOUR
        return when {
            h == 0 -> if (en) "$m minute${if (m == 1) "" else "s"}" else "$m minute"
            m == 0 -> if (en) "$h hour${if (h == 1) "" else "s"}" else "$h ghante"
            else -> if (en) "$h h $m min" else "$h ghante $m minute"
        }
    }

    /** What she says when it comes due: the driver's words, or that it is time. */
    fun due(rem: Reminder, late: Boolean, zone: String): String {
        val at = clock(rem.atMs, zone)
        return when {
            late && rem.text != null -> t("At $at you asked me to remind you: ${rem.text}.", "$at pe aapne yaad dilane ko kaha tha: ${rem.text}.")
            late -> t("You asked me to tell you at $at that it's time.", "$at pe aapne bataane ko kaha tha ki time ho gaya.")
            rem.text != null -> t("You asked me to remind you: ${rem.text}.", "Aapne yaad dilane ko kaha tha: ${rem.text}.")
            else -> t("It's time: you asked me to tell you.", "Time ho gaya: aapne bataane ko kaha tha.")
        }
    }

    fun list(open: List<Reminder>, nowMs: Long, zone: String): String = open.joinToString(" ", prefix = t("Your reminders: ", "Aapke reminders: ")) {
        "${at(it.atMs, nowMs, zone)}${it.text?.let { s -> ", $s" }.orEmpty()}${if (it.missed) t(" (missed)", " (chhoot gaya)") else ""}."
    }

    private companion object {
        const val HALF_DAY = 12
        const val HOUR = 60
    }
}

/** Her questions and her "no" about reminders ([ReminderReplies.ask]). */
class ReminderAsks(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private val clock = { atMs: Long, zone: String -> ReminderReplies(lang).clock(atMs, zone) }

    fun which(open: List<Reminder>, zone: String) = t("Which one? ", "Kaunsa? ") +
        open.joinToString(t(" or ", " ya ")) { it.text ?: clock(it.atMs, zone) } + "?"
    fun cancelled(hit: List<Reminder>, zone: String) = if (hit.size == 1) t("Cancelled: ${hit[0].text ?: clock(hit[0].atMs, zone)}.",
        "Cancel kar diya: ${hit[0].text ?: clock(hit[0].atMs, zone)}.") else t("Cancelled all ${hit.size} reminders.",
            "Saare ${hit.size} reminders cancel kar diye.")
    fun none() = t("You have no reminders.", "Koi reminder nahi hai.")
    fun notFound(which: String) = t("There's no reminder about $which; \"what are my reminders\" lists them.",
        "$which ka koi reminder nahi hai; \"reminders batao\" boliye.")
    fun nothingToSnooze() = t("There's no reminder just said to put off; tell me when, and what.", "Abhi koi reminder nahi bola; kab aur kya, bataiye.")
    fun whenQ() = t("When?", "Kab?")
    fun hintWhen() = t("in 20 minutes · at 6", "20 minute baad · 6 baje")
    /** The reminders file could not be written: a new one is not set ([cancel] false), or a cancelled one is still set. */
    fun notKept(cancel: Boolean = false) = if (cancel) t("That reminder couldn't be cancelled on this unit; it's still set.",
        "Reminder cancel nahi ho paya; woh abhi bhi set hai.") else t("That reminder couldn't be saved on this unit; nothing is set.",
        "Reminder save nahi ho paya; kuch set nahi hua.")
    /** The hour, with the day or the part of it she has already: "What time tomorrow in the evening?". */
    fun whatTime(known: SaidDay?): String {
        val part = known?.part?.let { if (it == DayPart.Night) "at night" else "in the ${it.name.lowercase()}" }
        val en = listOfNotNull(known?.day?.let { dayWords(it, Lang.En) }, part)
        val hi = listOfNotNull(known?.day?.let { dayWords(it, lang) }, known?.part?.let { PARTS_HI.getValue(it) })
        return if (known == null) t("What time? Say it like \"at 6\".", "Kitne baje? Aise boliye: \"6 baje\".")
            else t("What time ${en.joinToString(" ")}?", "${hi.joinToString(" ").replaceFirstChar { it.uppercase() }} kitne baje?")
    }
}

private val PARTS_HI = mapOf(DayPart.Morning to "subah", DayPart.Afternoon to "dopahar ko", DayPart.Evening to "shaam ko", DayPart.Night to "raat ko")

private fun dayWords(d: ReminderDay, lang: Lang): String {
    val name = d.weekday?.name?.lowercase()?.replaceFirstChar { it.uppercase() }
    return if (lang == Lang.En) name?.let { "on $it" } ?: when (d.days) { 0 -> "today"; 1 -> "tomorrow"; else -> "in ${d.days} days" }
    else name?.let { "$it ko" } ?: when (d.days) { 0 -> "aaj"; 1 -> "kal"; else -> "${d.days} din baad" }
}
