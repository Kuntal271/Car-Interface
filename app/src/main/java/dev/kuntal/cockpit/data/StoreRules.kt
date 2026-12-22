package dev.kuntal.cockpit.data

/**
 * Rules the file-backed logs share. The history is ordered by the time a record names, but that time can be wrong: a drive or a
 * fill-up saved while the unit's clock still read 1970 sorts last, and trimming a full history by "oldest first" threw the record
 * just saved away at once. [trim] drops the oldest records except the one being kept.
 */
object StoreRules {
    /** [sorted] (newest first) cut to [max], never dropping the record [keep] matches. */
    fun <T> trim(sorted: List<T>, max: Int, keep: (T) -> Boolean): List<T> {
        if (sorted.size <= max) return sorted
        val out = sorted.toMutableList()
        var i = out.lastIndex
        while (out.size > max && i >= 0) {
            if (!keep(out[i])) out.removeAt(i)
            i--
        }
        return out
    }
}

/**
 * Delete in two taps ("Delete" then "Confirm"): the second tap deletes the record the first one armed, never one that took its place
 * in between (a trip the recorder saved, a fill-up Meg logged). A tap on a different record than the armed one arms that one instead.
 */
object TwoTapDelete {
    /** What a tap on [current] does with [armed]: the id armed after it, and the id to delete now (null: nothing yet). */
    data class Tap(val armed: Long?, val delete: Long?)

    fun tap(armed: Long?, current: Long?): Tap = when {
        current == null -> Tap(null, null)
        armed == current -> Tap(null, current)
        else -> Tap(current, null)
    }
}
