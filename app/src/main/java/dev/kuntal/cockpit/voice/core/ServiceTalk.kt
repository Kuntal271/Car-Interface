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
data class ServiceLine(val item: String, val state: DueState, val kmLeft: Int? = null, val daysLeft: Int? = null)

/** The items, their keys and how they are named and said. The intervals live with the data (data/Service.kt). */
object ServiceItems {
    const val OIL = "oil"
    const val TYRES = "tyres"
    const val AIR_FILTER = "air_filter"
    const val BRAKES = "brakes"
    const val INSURANCE = "insurance"
    const val PUC = "puc"
    val ALL = listOf(OIL, TYRES, AIR_FILTER, BRAKES, INSURANCE, PUC)

    fun name(item: String) = when (item) {
        OIL -> "Oil change"; TYRES -> "Tyre rotation"; AIR_FILTER -> "Air filter"; BRAKES -> "Brake check"
        INSURANCE -> "Insurance"; PUC -> "PUC certificate"; else -> item
    }

    /**
     * How often, by distance and by time (typical for a small turbo petrol in India; the owner's manual wins). Insurance and PUC go
     * by date only: a year, and six months for a PUC on a car older than BS-VI's first year.
     */
    fun everyKm(item: String): Int? = when (item) {
        OIL, TYRES -> OIL_KM; AIR_FILTER, BRAKES -> FILTER_KM; else -> null
    }

    fun everyMonths(item: String): Int? = when (item) {
        OIL, BRAKES, INSURANCE -> YEAR; AIR_FILTER -> 2 * YEAR; PUC -> HALF_YEAR; else -> null
    }

    private const val OIL_KM = 10_000
    private const val FILTER_KM = 20_000
    private const val YEAR = 12
    private const val HALF_YEAR = 6

    /** What doing it is called: "Oil change done", "Insurance renewed". */
    fun done(item: String) = when (item) {
        OIL -> "oil change"; TYRES -> "tyre rotation"; AIR_FILTER -> "air filter change"; BRAKES -> "brake check"
        INSURANCE -> "insurance renewal"; PUC -> "PUC renewal"; else -> item
    }
}

/** "oil change done", "got the tyres rotated", "insurance renew ho gaya"; "what's due", "service kab hai". Input is normalised. */
object ServicePhrases {
    fun parse(s: String): MegCommand? {
        if (s in REPORT) return MegCommand.ServiceReport
        val words = s.split(' ')
        if (words.first() in ASKING || words.none { it in DONE_WORDS } || words.any { it in NOT_DONE }) return null
        val named = ITEM_WORDS.entries.firstOrNull { (_, names) -> names.any { n -> containsPhrase(s, n) } }?.key
        val item = named?.takeIf { words.none { w -> w in TROUBLE } } ?: return null
        // with a date said ("last month", "in October") it is recorded on that day; ServiceDateTalk reads it
        return ServiceDateTalk.said(s)?.let { MarkServicedOn(item, it) } ?: MegCommand.MarkServiced(item)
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
    private val DONE_WORDS = setOf(
        "done", "did", "changed", "got", "had", "rotated", "replaced", "checked", "serviced", "renewed", "paid",
        "finished", "completed", "karwa", "karwaya", "karvaya", "liya", "lia", "gaya", "gayi", "ho",
    )
    private val ITEM_WORDS: Map<String, List<String>> = linkedMapOf(
        ServiceItems.AIR_FILTER to listOf("air filter"),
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
        // one sentence per item (Meg's reply is shown as well as said; the UI uses no semicolons)
        if (urgent.isNotEmpty()) return urgent.joinToString(". ", postfix = ".") { l -> phrase(l).replaceFirstChar { it.uppercase(Locale.US) } }
        val next = lines.filter { it.state == DueState.Ok }.minByOrNull { soonness(it) }
            ?: return t("No service records yet. Tell me when you do one, for example: oil change done.",
                "Abhi koi record nahi. Service ke baad boliye: oil change ho gaya.")
        return t("Nothing is due. Next: ", "Abhi kuch due nahi. Agla: ") + phrase(next) + "."
    }

    /** The start-up reminder, or null when nothing is due or close. */
    fun reminder(lines: List<ServiceLine>): String? {
        val urgent = urgent(lines).takeIf { it.isNotEmpty() } ?: return null
        val list = urgent.map { phrase(it) }
        val body = if (list.size == 1) list[0] else list.dropLast(1).joinToString(", ") + t(", and ", ", aur ") + list.last()
        return t("Service reminder: ", "Service reminder: ") + body +
            t(". Say \"oil change done\" when you've had it done.", ". Ho jaye toh boliye: oil change ho gaya.")
    }

    private fun urgent(lines: List<ServiceLine>) =
        lines.filter { it.state == DueState.Due }.sortedBy { soonness(it) } + lines.filter { it.state == DueState.Soon }.sortedBy { soonness(it) }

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
        if (km < 0) t("$name overdue by ${grouped(-km)} km", "$name ${grouped(-km)} km se overdue")
        else t("$name due in ${grouped(km)} km", "$name ${grouped(km)} km mein due")

    private fun byDays(name: String, days: Int) =
        if (days < 0) t("$name overdue by ${span(-days)}", "$name ${span(-days)} se overdue")
        else t("$name due in ${span(days)}", "$name ${span(days)} mein due")

    private fun span(days: Int) = when {
        days == 0 -> t("0 days", "aaj")
        days == 1 -> t("1 day", "1 din")
        days < DAYS_IN_MONTH * 2 -> t("$days days", "$days din")
        else -> months(days / DAYS_IN_MONTH)
    }

    private fun months(m: Int) = if (m % MONTHS_IN_YEAR == 0 && m >= MONTHS_IN_YEAR) {
        val y = m / MONTHS_IN_YEAR
        t(if (y == 1) "1 year" else "$y years", "$y saal")
    } else t(if (m == 1) "1 month" else "$m months", "$m mahine")

    private companion object {
        const val KM_PER_DAY = 40                 // to compare "in 300 km" with "in 20 days": about what this car does in a day
        const val DAYS_IN_MONTH = 30
        const val MONTHS_IN_YEAR = 12
        fun grouped(n: Int) = String.format(Locale.US, "%,d", n)
        /** Smaller is sooner: days, or km turned into days. */
        fun soonness(l: ServiceLine): Int = listOfNotNull(l.daysLeft, l.kmLeft?.let { it / KM_PER_DAY }).minOrNull() ?: Int.MAX_VALUE
    }
}
