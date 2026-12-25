package dev.kuntal.cockpit.data

import java.time.LocalDate
import java.time.MonthDay

/**
 * The word the start-up screen opens with on a day that has one (night review L20): only the fixed days for now. Moving festivals
 * (Diwali, Holi, Eid) stay out until their dates have been checked against an official list: a guessed date would greet the driver
 * on the wrong day. Null on any other day, and when the date is not known (the unit's clock not set yet).
 */
object Greetings {
    private val FIXED = mapOf(
        MonthDay.of(1, 1) to "Happy New Year",
        MonthDay.of(1, 26) to "Happy Republic Day",
        MonthDay.of(8, 15) to "Happy Independence Day",
        MonthDay.of(12, 25) to "Merry Christmas",
    )

    fun of(date: LocalDate?): String? = date?.let { FIXED[MonthDay.from(it)] }
}
