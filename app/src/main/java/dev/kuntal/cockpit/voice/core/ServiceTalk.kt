package dev.kuntal.cockpit.voice.core

import java.util.Locale

/*
 * Service reminders by voice: "what's due?", "oil change done", "insurance renewed", and the reminder Meg gives at start-up when
 * something is due. Pure: the app hands in [ServiceLine]s worked out from its service log (data/Service.kt).
 */

enum class DueState { Ok, Soon, Due, Unknown }

/**
 * One item as Meg talks about it. [item] is the key ([ServiceItems]); [kmLeft] / [daysLeft] are what remains (negative = overdue),
 * null when that item has no such limit or it cannot be told (never recorded).
 */
data class ServiceLine(
    val item: String, val state: DueState, val kmLeft: Int? = null, val daysLeft: Int? = null,
    /** Never recorded, and the car is older than the item's interval: due by age unless it was changed before (no date is known). */
    val byAge: Boolean = false,
)

/** The items, their keys and how they are named and said. The intervals live with the data (data/Service.kt). */
object ServiceItems {
    const val OIL = "oil"
    const val TYRES = "tyres"
    const val AIR_FILTER = "air_filter"
    const val BRAKES = "brakes"
    const val INSURANCE = "insurance"
    const val PUC = "puc"
    const val COOLANT = "coolant"
    const val TIMING_BELT = "timing_belt"
    /** The two lists of the Service panel, four rows each. */
    val ENGINE = listOf(OIL, AIR_FILTER, COOLANT, TIMING_BELT)
    val PAPERS_AND_WHEELS = listOf(INSURANCE, PUC, TYRES, BRAKES)
    val ALL = ENGINE + PAPERS_AND_WHEELS

    /** The owner's car: only the year is known, so "due by age" is told in words, never as a date or a count of days. */
    const val MODEL_YEAR = 2015

    fun name(item: String) = when (item) {
        OIL -> "Oil change"; TYRES -> "Tyre rotation"; AIR_FILTER -> "Air filter"; BRAKES -> "Brake check"
        INSURANCE -> "Insurance"; PUC -> "PUC certificate"; COOLANT -> "Coolant change"; TIMING_BELT -> "Timing belt"; else -> item
    }

    /**
     * How often, by distance and by time (typical for a small turbo petrol in India; the owner's manual wins). Insurance and PUC go
     * by date only: a year, and six months for a PUC on a car older than BS-VI's first year. The timing belt and the coolant go by the
     * long intervals usual for this engine, so their rows say to check the manual.
     */
    fun everyKm(item: String): Int? = when (item) {
        OIL, TYRES -> OIL_KM; AIR_FILTER, BRAKES -> FILTER_KM; TIMING_BELT -> BELT_KM; else -> null
    }

    fun everyMonths(item: String): Int? = when (item) {
        OIL, BRAKES, INSURANCE -> YEAR; AIR_FILTER -> 2 * YEAR; PUC -> HALF_YEAR; TIMING_BELT, COOLANT -> TEN_YEARS; else -> null
    }

    /** How far back a job can be dated, in years: a belt or coolant change can be as old as the car. */
    fun earliestYears(item: String): Long = if (item == TIMING_BELT || item == COOLANT) OLDEST_YEARS else USUAL_YEARS

    /** Never recorded on a car this old in [year]: a ten-year item is due by age, unless a workshop changed it before. */
    fun dueByAge(item: String, year: Int): Boolean =
        everyMonths(item).let { it != null && it >= TEN_YEARS && (year - MODEL_YEAR) * YEAR >= it }

    private const val OIL_KM = 10_000
    private const val FILTER_KM = 20_000
    private const val YEAR = 12
    private const val HALF_YEAR = 6
    private const val BELT_KM = 240_000
    private const val TEN_YEARS = 120
    private const val OLDEST_YEARS = 12L
    private const val USUAL_YEARS = 5L

    /** What doing it is called: "Oil change done", "Insurance renewed". */
    fun done(item: String) = when (item) {
        OIL -> "oil change"; TYRES -> "tyre rotation"; AIR_FILTER -> "air filter change"; BRAKES -> "brake check"
        INSURANCE -> "insurance renewal"; PUC -> "PUC renewal"; COOLANT -> "coolant change"; TIMING_BELT -> "timing belt change"; else -> item
    }
}

/** What to say once [item] is done, as [ServicePhrases] understands it (docs/VOICE.md 4.3b). */
fun ServiceItems.sayDone(item: String, lang: Lang): String = if (lang == Lang.En) when (item) {
    TYRES -> "tyres rotated"; AIR_FILTER -> "air filter replaced"; BRAKES -> "brakes checked"; INSURANCE -> "insurance renewed"
    PUC -> "got the PUC"; COOLANT -> "coolant changed"; TIMING_BELT -> "timing belt changed"; else -> "oil change done"
} else when (item) {
    INSURANCE -> "insurance renew ho gaya"; PUC -> "PUC ho gaya"; else -> done(item) + " ho gaya"
}

/** "oil change done", "got the tyres rotated", "insurance renew ho gaya"; "what's due", "service kab hai". Input is normalised. */
object ServicePhrases {
    fun parse(s: String): MegCommand? {
        if (s in REPORT) return MegCommand.ServiceReport
        val words = s.split(' ')
        if (words.first() in ASKING || !saidDone(s, words) || words.any { it in NOT_DONE }) return null
        val named = ITEM_WORDS.entries.firstOrNull { (_, names) -> names.any { n -> containsPhrase(s, n) } }?.key
            ?: ServiceItems.COOLANT.takeIf { it in words && words.any { w -> w in CHANGED } }        // topped up is not changed
        val item = named?.takeIf { words.none { w -> w in TROUBLE } && !planned(s, words) } ?: return null
        // with a date said ("last month", "in October") it is recorded on that day; ServiceDateTalk reads it
        return ServiceDateTalk.said(s)?.let { MarkServicedOn(item, it) } ?: MegCommand.MarkServiced(item)
    }

    private fun saidDone(s: String, words: List<String>) = words.any { it in DONE_WORDS } || DONE_HI.any { containsPhrase(s, it) }

    /**
     * Still to be done, so no record: "I need to get the oil changed" (which comes here as "get the oil changed": the wish is cut from the
     * front of every command), "I have to ...", "... tomorrow", "karwa lena hai", "ho jayega". "I had to get it changed" is a report.
     * So is any "get" with the job after it ("time to get the oil changed"), unless it tells what was done ([GOT_IT]).
     */
    private fun planned(s: String, words: List<String>): Boolean {
        val toGet = GET.split(GOT_IT.replace(s, " "), 2).drop(1).any { after -> after.split(' ').any { it in DONE_WORDS } }
        return toGet || words.any { it in TO_COME } || TO_DO.any { containsPhrase(s, it) } || PLANNING.containsMatchIn(s)
    }

    private fun containsPhrase(s: String, p: String) = " $s ".contains(" $p ")

    private val REPORT = setOf(
        "what s due", "what is due", "anything due", "service due", "service status", "service reminders", "next service",
        "when is my next service", "when is the next service", "when is my service due", "is my service due", "when is service due",
        "what service is due", "service kab hai", "service kab due hai", "agli service kab hai", "kya due hai",
    )
    /**
     * A question about it is not a report that it was done: "when is the oil change due", "did you check the oil". Nor is trouble
     * with it: "I got a puncture, find a tyre shop" has a done-word and a tyre, and it reset the tyre rotation. "You" means the
     * driver is asking Meg, not telling her what was done to the car.
     */
    private val NOT_DONE = setOf(
        "when", "due", "kab", "should", "need", "needs", "remind", "kya", "you", "puncture", "punctured", "flat", "find", "nearest",
        "shop", "where", "how", "what", "why",
        // not done; done on another day is read with its date (ServiceDateTalk)
        "nahi", "nahin", "not", "don", "didn", "wasn", "weren", "isn", "hasn", "haven", "hadn", "never",
    )
    /** Something broke or ran out: "brake fail ho gaya" is no brake service, "insurance khatam ho gaya" no renewal (night M9). */
    private val TROUBLE = setOf(
        "fail", "failed", "failure", "kharab", "phat", "phata", "burst", "leak", "leaking", "leaked", "khatam", "expire", "expired", "jam", "jammed",
        "toot", "tuta", "toota", "broken", "broke", "worn", "ghis", "ghisa", "smoke", "noise",
    )
    /** First words of a question ("did I get the oil changed", "is the oil done"). "Had" stays a report: "had the brakes checked". */
    private val ASKING = setOf("did", "do", "does", "is", "are", "was", "were", "have", "has", "can", "could", "will", "would", "shall")
    private val CHANGED = setOf("changed", "change", "replaced", "replace", "flushed", "flush", "badla", "badal", "badli")
    private val DONE_WORDS = setOf(
        "flushed", "badla", "badli",
        "done", "did", "changed", "got", "had", "rotated", "replaced", "checked", "serviced", "renewed", "paid",
        "finished", "completed", "karwaya", "karvaya", "liya", "lia", "gaya", "gayi", "ho",
    )
    /** "Karwa" alone is as often a wish ("karwa do", "karwa lena hai"). Insurance is "karwa li", brakes are "karwa diye". */
    private val DONE_HI = listOf("diya", "di", "dee", "diye", "liya", "li", "lee", "liye", "chuka", "chuki", "chuke", "aaya", "aayi", "aaye",
        "ke aaya", "ke aayi", "ke aaye").map { "karwa $it" }
    private val TO_COME = WordRule.words("must tomorrow book will shall ll gonna going jayega jayegi jayenge jaye jaaye jaega hoga hogi dena lena lo " +
        "karwana karwani karwane karvana karana karani karwaunga karwaungi karwaenge karaunga chahiye padega")
    private val TO_DO = listOf("have to", "has to", "want to", "wants to", "need to", "needs to", "got to get", "got to have", "let s")
    private val PLANNING = Regex("\\b(?:(?:plan|planning|thinking|hope|hoping) (?:to|of|on|about)|(?:going to|about to|time to|let me|maybe) (?:have|be))\\b")
    private val GET = Regex("\\bget\\b|(?:^|\\b(?:i m|am|are|re|be|of|about|on) )getting\\b")
    /** "I had to get ...", "went to the workshop to get ...", "paid 3000 to get ...": it was done. */
    private val GOT_IT = Regex("\\b(?:(?:had|found|got) (?:the )?time to|had to|managed to|(?:was|were) able to|remembered to|did|" +
        "(?:went|paid|spent|took|drove)(?: \\w+){0,6} to) get\\b")
    private val ITEM_WORDS: Map<String, List<String>> = linkedMapOf(
        ServiceItems.AIR_FILTER to listOf("air filter"),
        ServiceItems.TIMING_BELT to listOf("timing belt", "cam belt", "cambelt"),        // before "oil": the belt runs in it
        ServiceItems.OIL to listOf("oil", "engine oil"),
        ServiceItems.TYRES to listOf("tyres", "tires", "tyre", "tire", "tyre rotation", "tire rotation"),
        ServiceItems.BRAKES to listOf("brakes", "brake", "brake pads"),
        ServiceItems.INSURANCE to listOf("insurance"),
        ServiceItems.PUC to listOf("puc", "pollution", "pollution certificate", "p u c", "pollution check"),
    )
}

/** Meg's service sentences, in the turn's language (Hinglish in Latin script). */
class ServiceReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun marked(item: String, everyKm: Int?, everyMonths: Int?): String {
        val next = listOfNotNull(everyKm?.let { "${grouped(it)} km" }, everyMonths?.let { months(it) }).joinToString(t(" or ", " ya "))
        val what = ServiceItems.done(item)
        return if (next.isEmpty()) t("Noted: $what done today.", "Note kar liya: $what aaj ho gaya.")
        else t("Noted: $what done today. The next one is due in $next.", "Note kar liya: $what aaj ho gaya. Agla $next mein.")
    }

    /** Due and soon first; otherwise the next thing coming up. */
    fun report(lines: List<ServiceLine>?): String {
        if (lines.isNullOrEmpty()) return t("I don't have any service records yet.", "Abhi koi service record nahi hai.")
        val urgent = urgent(lines)
        val aged = aged(lines, lang)
        // one sentence per item (Meg's reply is shown as well as said; the UI uses no semicolons)
        if (urgent.isNotEmpty()) return urgent.joinToString(". ", postfix = ".") { l -> phrase(l).replaceFirstChar { it.uppercase(Locale.US) } } +
            aged?.let { " $it" }.orEmpty()
        return aged?.let { "$it " }.orEmpty() + quiet(lines, nothing = aged == null)
    }

    /** Nothing with a date is due: what comes next. [nothing]: not even a belt or coolant that may be due by age. */
    private fun quiet(lines: List<ServiceLine>, nothing: Boolean): String {
        val next = lines.filter { it.state == DueState.Ok }.minByOrNull { soonness(it) }
            ?: return t("No service records yet. Tell me when you do one, for example: oil change done.",
                "Abhi koi record nahi. Service ke baad boliye: oil change ho gaya.")
        return (if (nothing) t("Nothing is due. Next: ", "Abhi kuch due nahi. Agla: ") else t("Next: ", "Agla: ")) + phrase(next) + "."
    }

    /**
     * The start-up reminder for [lines] (the ones with something new to say: [ServiceStages]), or null when nothing is due or close.
     * At most two are named. How to record it is said only when one is: with only the PUC due, "say oil change done" logged an oil change.
     */
    fun reminder(lines: List<ServiceLine>): String? {
        val urgent = urgent(lines)
        val aged = aged(lines, lang)
        if (urgent.isEmpty()) return aged?.let { "Service reminder: " + it.replaceFirstChar { c -> c.lowercase(Locale.US) } }
        val more = (urgent.size - MAX_SAID).takeIf { it > 0 }?.let { t("$it more on the Service page", "$it aur Service page pe") }
        val list = urgent.take(MAX_SAID).map { phrase(it) } + listOfNotNull(more)
        val hint = urgent.singleOrNull()?.takeIf { aged == null }?.let { ServiceItems.sayDone(it.item, lang) }
        return "Service reminder: " + sentence(list, t(" and ", " aur ")) + "." +
            hint?.let { t(" Say \"$it\" when you've had it done.", " Ho jaye toh boliye: $it.") }.orEmpty() + aged?.let { " $it" }.orEmpty()
    }

    /** "oil change due in 290 km", "PUC certificate overdue by 30 days". The km or the days, whichever comes first. */
    fun phrase(l: ServiceLine): String {
        val name = ServiceItems.name(l.item).let { if (l.item == ServiceItems.PUC) it else it.lowercase(Locale.US) }
        val km = l.kmLeft?.coerceAtLeast(-Int.MAX_VALUE)          // -Int.MIN_VALUE is itself: "overdue by -2147483648 days"
        val days = l.daysLeft?.coerceAtLeast(-Int.MAX_VALUE)
        return when {
            l.state == DueState.Unknown -> t("$name not recorded", "$name ka record nahi")
            km != null && (days == null || km / KM_PER_DAY < days) -> byKm(name, km)
            days != null -> byDays(name, days)
            else -> t("$name not recorded", "$name ka record nahi")
        }
    }

    private fun byKm(name: String, km: Int) =
        if (km == 0) t("$name due now", "$name abhi due")
        else if (km < 0) t("$name overdue by ${grouped(-km)} km", "$name ${grouped(-km)} km se overdue")
        else t("$name due in ${grouped(km)} km", "$name ${grouped(km)} km mein due")

    private fun byDays(name: String, days: Int) =
        if (days == 0) t("$name due today", "$name aaj due")
        else if (days < 0) t("$name overdue by ${span(-days)}", "$name ${span(-days)} se overdue")
        else t("$name due in ${span(days)}", "$name ${span(days)} mein due")

    private fun span(days: Int) = when {
        days == 1 -> t("1 day", "1 din")
        days < DAYS_IN_MONTH * 2 -> t("$days days", "$days din")
        else -> months(days / DAYS_IN_MONTH)
    }

    private fun months(m: Int) = if (m % MONTHS_IN_YEAR == 0 && m >= MONTHS_IN_YEAR) {
        val y = m / MONTHS_IN_YEAR
        t(if (y == 1) "1 year" else "$y years", "$y saal")
    } else t(if (m == 1) "1 month" else "$m months", "$m mahine")

    private companion object {
        const val MAX_SAID = 2
        const val KM_PER_DAY = 40                 // to compare "in 300 km" with "in 20 days": about what this car does in a day
        const val DAYS_IN_MONTH = 30
        const val MONTHS_IN_YEAR = 12
        fun grouped(n: Int) = String.format(Locale.US, "%,d", n)
        fun urgent(lines: List<ServiceLine>) =
            lines.filter { it.state == DueState.Due }.sortedBy { soonness(it) } + lines.filter { it.state == DueState.Soon }.sortedBy { soonness(it) }
        /** Smaller is sooner: days, or km turned into days. */
        fun soonness(l: ServiceLine): Int = listOfNotNull(l.daysLeft, l.kmLeft?.let { it / KM_PER_DAY }).minOrNull() ?: Int.MAX_VALUE
    }
}

/** "The coolant and timing belt are due by age if never changed. Check the manual.", or null when none is. */
private fun aged(lines: List<ServiceLine>, lang: Lang): String? {
    val names = lines.filter { it.byAge }.map { ServiceItems.name(it.item).lowercase(Locale.US).removeSuffix(" change") }.ifEmpty { return null }
    return if (lang == Lang.En) "The ${names.joinToString(" and ")} ${if (names.size == 1) "is" else "are"} due by age if never changed. Check the manual."
    else "Agar ${names.joinToString(" aur ")} kabhi change nahi hua, toh umar ke hisaab se due hai. Manual dekh lijiye."
}
