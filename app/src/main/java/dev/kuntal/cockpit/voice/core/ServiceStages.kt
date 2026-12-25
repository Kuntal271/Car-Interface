package dev.kuntal.cockpit.voice.core

/*
 * When the start-up service reminder has something new to say (night M21). Every due item was read out on the first start of each day,
 * for as long as it stayed due. Now an item is said when it enters a new stage: 14, 7, 3 and 1 days before, on the day, then once a week;
 * 500 and 100 km before, when it is due, then every 500 km. Pure; the app keeps what was told (ServiceTold in MegCar.kt).
 */

/** How far along an item is, by [date] and by [km]; 0 is not close yet, and a higher number is later. */
data class ServiceStage(val date: Int, val km: Int) {
    val none get() = date == 0 && km == 0
    /** "3:1", as it is stored. */
    fun code() = "$date:$km"

    companion object {
        fun of(code: String): ServiceStage? {
            val n = code.split(':').map { it.toIntOrNull()?.takeIf { v -> v >= 0 } ?: return null }
            return if (n.size == 2) ServiceStage(n[0], n[1]) else null
        }
    }
}

/** [news]: the items to say now. [told]: what to remember once they have been said. */
data class ServiceNews(val news: List<ServiceLine>, val told: Map<String, ServiceStage>)

object ServiceStages {
    private val DAYS = listOf(14, 7, 3, 1, 0)
    private val KM = listOf(500, 100, 0)
    private const val EVERY_DAYS = 7
    private const val EVERY_KM = 500
    /** Due by age, with no date known: one stage, so it is said once. */
    private val AGED = ServiceStage(1, 0)

    fun of(l: ServiceLine): ServiceStage = when {
        l.byAge -> AGED
        l.state == DueState.Unknown -> ServiceStage(0, 0)
        else -> ServiceStage(stage(l.daysLeft, DAYS, EVERY_DAYS), stage(l.kmLeft, KM, EVERY_KM))
    }

    private fun stage(left: Int?, steps: List<Int>, every: Int): Int = when {
        left == null -> 0
        left >= 0 -> steps.count { left <= it }
        else -> steps.size + (-left.coerceAtLeast(-Int.MAX_VALUE)) / every
    }

    /** What is new in [lines] since [told]. An item whose date went back has a new record: it starts over, and is told again. */
    fun next(lines: List<ServiceLine>, told: Map<String, ServiceStage>): ServiceNews {
        val now = lines.associate { it.item to of(it) }.filterValues { !it.none }
        val kept = now.mapValues { (item, s) ->
            // the distance can jump back a little (odometer one day, recorded trips the next): that is not a new record
            told[item]?.takeIf { s.date >= it.date }?.let { ServiceStage(s.date, maxOf(s.km, it.km)) } ?: s
        }
        return ServiceNews(lines.filter { it.item in kept && kept[it.item] != told[it.item] }, kept)
    }
}
