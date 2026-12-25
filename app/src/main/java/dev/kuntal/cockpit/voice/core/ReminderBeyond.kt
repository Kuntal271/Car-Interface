package dev.kuntal.cockpit.voice.core

/**
 * A reminder by date ("on 5 January at 9") or over and over ("every day at 9", "har roz"). She keeps neither, so she says so instead of
 * setting one for the next 9 o'clock. Like a day ([ReminderDays]), it counts only where it says when: at the start, at the end or beside
 * the clock time, never after "for" or "before" ("book tickets for 5 January").
 */
internal object ReminderBeyond {
    private const val MONTH = "(?:january|february|march|april|may|june|july|august|september|october|november|december|" +
        "jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec)"
    private const val NTH = "\\d{1,2}(?:st|nd|rd|th)"
    private const val DATE = "(?:(?:on )?(?:the )?(?:(?:$NTH|\\d{1,2})(?: of)? $MONTH|$MONTH (?:$NTH|\\d{1,2}))(?: \\d{4})?|on (?:the )?$NTH|" +
        "\\d{1,2} (?:tarikh|taarikh))(?: ko)?"
    private const val PART = "(?:morning|afternoon|evening|night|subah|dopahar|shaam|sham|raat)"
    private const val SPAN = "(?:minutes?|hours?|days?|weeks?|months?|years?|minat|ghante|ghanta|din|hafte|mahine|saal)"
    private val AGAIN = "(?:everyday|daily(?= (?:at|to|about|in|for|that|\\d)|$)|roz|rozana|har roz|(?:on )?(?:weekdays|weekends)|on ${ReminderDays.WD}s|" +
        "(?:every|har) (?:single |other |\\d{1,3} )?(?:$SPAN|$PART|${ReminderDays.WD}))(?: ko)?"
    private const val PART_TOO = "(?: (?:in the |at )?$PART(?: ko| mein| me)?)?"

    /** One kind of it, at the start of the words or at their end. */
    private class Where(what: String, val means: ReminderWhen.Beyond) {
        private val first = Regex("^$what(?= |$)(?! (?:ka|ki|ke|s)(?: |$))")
        private val last = Regex("(?:^| )($what)$PART_TOO$")
        fun starts(s: String) = first.containsMatchIn(s)
        /** "At 7 that rent is due on 5 January" is told at 7: what follows a "that" is the thing itself. */
        fun ends(s: String) = last.find(s)?.let { m ->
            s.substring(0, m.range.first).split(' ').let { lead -> lead.last() !in OF_THE_THING && "that" !in lead }
        } ?: false
    }

    private val OF_THE_THING = setOf("for", "the", "by", "before", "till", "until", "from", "since", "after", "about", "of", "a", "my")
    private val KINDS = listOf(Where(AGAIN, ReminderWhen.Beyond(again = true)), Where(DATE, ReminderWhen.Beyond(again = false)))

    /** Said at the start or the end of the whole of it. */
    fun of(rest: String): ReminderWhen.Beyond? = rest.trim().let { s -> KINDS.firstOrNull { it.starts(s) || it.ends(s) }?.means }

    /** Her no, with what she can set instead. */
    fun says(w: ReminderWhen.Beyond, lang: Lang): String = when {
        w.again && lang == Lang.En -> "I can't repeat a reminder. I can set it once, like \"tomorrow at 9\"."
        w.again -> "Baar baar yaad nahi dila sakti. Ek baar ke liye boliye, jaise \"kal 9 baje\"."
        lang == Lang.En -> "I can't set a reminder by date. Say the day, like \"on Friday at 9\" or \"in 10 days at 9\"."
        else -> "Date se reminder nahi laga sakti. Din boliye, jaise \"kal 9 baje\" ya \"10 din baad 9 baje\"."
    }

    /** Said right [before] or right [after] the clock time. */
    fun beside(before: String, after: String): ReminderWhen.Beyond? =
        KINDS.firstOrNull { it.ends(before.trim()) || it.starts(after.trim()) }?.means
}
