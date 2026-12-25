package dev.kuntal.cockpit.data

/**
 * "Ready to drive" (backlog 20): one list of what Android allows Cockpit, what is missing and what that costs the driver. Each
 * [ReadyItem] is read from the system ([ReadyState]) every time the page comes to the front; [ReadyRows] turns the states into the
 * words and the one button of each row. Nothing here asks for anything by itself: only the driver's tap on a row's button does.
 */
enum class ReadyItem(val title: String) {
    Mic("Microphone"),
    Location("Location (precise)"),
    Contacts("Contacts and calls"),
    Music("Music access"),
    Overlay("Show over other apps"),
    Notifications("Notifications"),
    WakeModel("\u201cHey Meg\u201d model"),
    Internet("Internet"),
}

/** What the system says about one item. */
enum class ReadyState {
    Ok,

    /** Not allowed yet, and Android will still ask (or opens its own page for it). */
    Missing,

    /** Refused for good: Android no longer asks, so only the app's own settings page can change it. */
    Refused,

    /** Location allowed only as approximate: the map cannot follow the car on the road. */
    Approximate,

    /** The whole unit's switch for it is off (location): Android's own page switches it on. */
    SwitchedOff,

    /** Under way by itself ("Hey Meg" model downloading): nothing to tap. */
    Working,

    /** This build cannot have it (the plain demo has no notification listener): said, with no button. */
    NotInBuild,
}

/** What the row's button does: ask Android (its dialog), open the app's own settings page, or open the item's own system page. */
enum class ReadyFix { Ask, AppPage, SystemPage, Retry }

/** One row as drawn: [line] says OK or what does not work without it; [button] and [fix] are null when there is nothing to tap. */
data class ReadyRow(val item: ReadyItem, val state: ReadyState, val line: String, val button: String?, val fix: ReadyFix?) {
    val ok: Boolean get() = state == ReadyState.Ok
}

object ReadyRows {
    /**
     * A runtime permission is refused for good when it was asked before and Android would no longer show the reason for it
     * ([rationale] false): its dialog will not come up again. Before the first ask the rationale is false too, so [asked] tells them
     * apart.
     */
    fun refusedForGood(asked: Boolean, rationale: Boolean): Boolean = asked && !rationale

    /**
     * Android's question was closed with back or a tap beside it: that is not a refusal, and Android will ask again, but the rationale
     * reads as after a refusal for good (false [before] and [after]). Told apart by time: refused for good, the "no" comes at once
     * ([tookMs]), with no question on the screen.
     */
    fun closedUnanswered(before: Boolean, after: Boolean, tookMs: Long): Boolean = !before && !after && wasSeen(tookMs)

    /** Long enough for a question to have been on the screen. */
    fun wasSeen(tookMs: Long): Boolean = tookMs >= NO_QUESTION_MS

    /** Quicker than this, nobody saw a question. */
    private const val NO_QUESTION_MS = 600L

    /**
     * Android's question, asked [sinceMs] ago and not answered yet, may still be on its way: a slow unit takes a while to show it and
     * Cockpit gets the taps until then. Not for ever: an answer that got lost must not leave the button dead.
     */
    fun onItsWay(sinceMs: Long): Boolean = sinceMs in 0 until ON_ITS_WAY_MS

    private const val ON_ITS_WAY_MS = 5_000L

    fun row(item: ReadyItem, state: ReadyState): ReadyRow {
        val line = when (state) {
            ReadyState.Ok -> OK_LINE[item].orEmpty()
            ReadyState.NotInBuild -> NOT_IN_BUILD[item] ?: "This build of Cockpit can't have it"
            ReadyState.SwitchedOff -> "Location is off on this unit: no position, no routes"
            ReadyState.Approximate -> "Only approximate: the map can't follow the car"
            ReadyState.Working -> WORKING[item] ?: "Under way"
            ReadyState.Missing, ReadyState.Refused -> COST[item].orEmpty()
        }
        val (button, fix) = when (state) {
            ReadyState.Ok, ReadyState.NotInBuild, ReadyState.Working -> null to null
            ReadyState.Refused -> "Allow" to ReadyFix.AppPage            // the same word: Android no longer asks, so it opens Cockpit's own page
            ReadyState.Approximate -> "Make precise" to ReadyFix.Ask
            ReadyState.SwitchedOff -> "Switch on" to ReadyFix.SystemPage
            ReadyState.Missing -> MISSING_FIX.getValue(item)
        }
        return ReadyRow(item, state, line, button, fix)
    }

    /** The whole list, in [ReadyItem] order. */
    fun all(states: Map<ReadyItem, ReadyState>): List<ReadyRow> = ReadyItem.entries.map { row(it, states[it] ?: ReadyState.Missing) }

    /** The rows that still cost something and can be fixed: not OK, not impossible in this build, not under way by itself. */
    fun open(rows: List<ReadyRow>): Int = rows.count { !it.ok && it.state != ReadyState.NotInBuild && it.state != ReadyState.Working }

    /**
     * Home's line, only while something essential (the microphone, location) is not OK; else null. It names what is left: a count of
     * every row ("7 things to set up") made a new install look broken (PM, night round four).
     */
    fun homeLine(rows: List<ReadyRow>): String? {
        val left = rows.filter { it.item in ESSENTIAL && !it.ok }.map { it.item }
        return when {
            left.isEmpty() -> null
            left.size > 1 -> "Microphone and location to set up"
            left.first() == ReadyItem.Mic -> "Microphone to set up"
            else -> "Location to set up"
        }
    }

    private val ESSENTIAL = setOf(ReadyItem.Mic, ReadyItem.Location)

    /** The heading line: all set, or how many rows still cost something (a row this build cannot have is not counted). */
    fun summary(rows: List<ReadyRow>): String {
        val open = open(rows)
        return when (open) {
            0 -> "Everything Cockpit needs is allowed"
            1 -> "1 thing is missing: tap its button to fix it"
            else -> "$open things are missing: tap a button to fix each"
        }
    }

    private val OK_LINE = mapOf(
        ReadyItem.Mic to "OK: Meg hears you",
        ReadyItem.Location to "OK: the map follows the car",
        ReadyItem.Contacts to "OK: Meg calls your contacts by name",
        ReadyItem.Music to "OK: Meg sees and controls what is playing",
        ReadyItem.Overlay to "OK: Cockpit comes back to the front by itself",
        ReadyItem.Notifications to "OK: car warnings and reminders show over other apps",
        ReadyItem.WakeModel to "OK: \u201cHey Meg\u201d wakes her, offline",
        ReadyItem.Internet to "OK: online",
    )

    /** What does not work without it. */
    private val COST = mapOf(
        ReadyItem.Mic to "Meg can't hear you: no voice commands, no \u201cHey Meg\u201d",
        ReadyItem.Location to "No position on the map, no routes, no GPS speed",
        ReadyItem.Contacts to "Meg can't call anyone by name",
        ReadyItem.Music to "Meg can't see or control YouTube Music and other players",
        ReadyItem.Overlay to "Calls and other apps cover Cockpit, with no button back",
        ReadyItem.Notifications to "Car warnings and reminders can't show over other apps",
        ReadyItem.WakeModel to "\u201cHey Meg\u201d can't wake her; the mic button still can",
        ReadyItem.Internet to "No chat, place search, routes or streaming",
    )

    private val WORKING = mapOf(ReadyItem.WakeModel to "Downloading now (37 MB, once)")

    private val NOT_IN_BUILD = mapOf(
        ReadyItem.Music to "Not in this build (the -media build has it)",
        ReadyItem.Overlay to "Not on this unit: Android here has no such page",
        ReadyItem.Contacts to "Not in this build: calls go through the phone",
    )

    private val MISSING_FIX = mapOf(
        ReadyItem.Mic to ("Allow" to ReadyFix.Ask),
        ReadyItem.Location to ("Allow" to ReadyFix.Ask),
        ReadyItem.Contacts to ("Allow" to ReadyFix.Ask),
        ReadyItem.Music to ("Allow" to ReadyFix.SystemPage),
        ReadyItem.Overlay to ("Allow" to ReadyFix.SystemPage),
        ReadyItem.Notifications to ("Allow" to ReadyFix.SystemPage),
        ReadyItem.WakeModel to ("Download" to ReadyFix.Retry),
        ReadyItem.Internet to ("Wi-Fi" to ReadyFix.SystemPage),
    )
}
