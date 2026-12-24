package dev.kuntal.cockpit.voice.core

/**
 * What every touch is judged on by the confirmation gate ([FinalActs]): a tap by id, a long press and a tap by coordinates all go
 * through the item they land on (guard G-01), so a model cannot get past the gate by choosing another way to touch the same button.
 */
object ScreenGate {
    /** An amount in rupees, its figures in the first group. */
    const val MONEY = "(?:₹|\\brs\\.?|\\binr)\\s?(\\d[\\d,]*(?:\\.\\d{1,2})?)"

    /**
     * Words on a button the first list ([FinalActs]) did not know, which also cannot be undone (guard G-03): clearing or erasing,
     * blocking and reporting, leaving a group, installing or allowing, accepting, paying in other words, forwarding, sharing a live
     * location, cancelling or requesting a ride. "OK", "Yes", "Continue" and "Proceed" are what a dialog's final button says.
     */
    val MORE = listOf(
        "clear chat", "clear all", "clear data", "clear history", "clear storage", "erase", "factory reset", "reset", "block",
        "report", "leave group", "leave", "exit group", "empty trash", "empty bin", "discard", "install", "allow", "accept", "agree",
        "subscribe", "donate", "recharge", "proceed", "continue", "ok", "okay", "yes", "forward", "share live location",
        "share location", "start now", "deactivate", "unfriend", "unfollow", "cancel booking", "cancel ride", "cancel order",
        "cancel subscription", "request ride", "request", "add money", "withdraw", "unsubscribe",
        "block karo", "report karo", "group chhodo", "haan", "theek hai", "ठीक है", "हाँ", "अनुमति दें", "ब्लॉक करें",
    )

    /** The item a touch lands on: by its id, or for a tap by coordinates the smallest item under the point (clickable first). */
    fun target(act: ScreenAct, look: ScreenLook): ScreenItem? = when (act) {
        is ScreenAct.Tap -> look.item(act.id)
        is ScreenAct.LongPress -> look.item(act.id)
        is ScreenAct.TapAt -> look.items.filter { !it.box.empty && act.x in it.box.left..it.box.right && act.y in it.box.top..it.box.bottom }
            .sortedWith(compareByDescending<ScreenItem> { it.clickable }.thenBy { area(it.box) }).firstOrNull()
        else -> null
    }

    /**
     * What a tap by id really presses when [item] takes no tap itself: the smallest thing around it that does ("₹486" inside
     * "₹486 · Place order"). Null when the item is clickable, or nothing around it is.
     */
    fun around(act: ScreenAct, item: ScreenItem, look: ScreenLook): ScreenItem? {
        val byId = act is ScreenAct.Tap || act is ScreenAct.LongPress
        if (!byId || item.clickable || item.box.empty) return null
        return look.items.filter { it.id != item.id && it.clickable && it.box.holds(item.box) }.minByOrNull { area(it.box) }
    }

    /**
     * The words of [outer] that make pressing it final; null when none do. A chat's row joins all its words too ("Rahul · call me
     * later"), so only a button is judged on any final word in it; else one of its parts must be nothing but one, with "now", "all" or
     * an amount at most.
     */
    fun finalPart(outer: ScreenItem, finalWord: (String) -> String?): String? {
        val parts = outer.label.split(" · ").map { it.trim() }.filter { it.isNotEmpty() && !SOFT.matches(it.lowercase()) }
        return parts.firstOrNull { p ->
            val w = finalWord(p) ?: return@firstOrNull false
            val l = p.lowercase()
            outer.kind == ItemKind.BUTTON || (l.startsWith(w) && ONLY.matches(l.removePrefix(w)))
        }
    }
    private val ONLY = Regex("(\\s+(now|all|abhi|sab|${MONEY}))*[.!]?")

    private fun Box.holds(b: Box) = left <= b.left && top <= b.top && right >= b.right && bottom >= b.bottom

    /**
     * A touch on [item] is final: its words are final, or it is a button with no words at all beside a message that is written and
     * waiting (an image button: in a chat that is the send button).
     */
    fun final(item: ScreenItem, look: ScreenLook, finalWord: (String) -> Boolean): Boolean = when {
        // a plain "OK" or "Continue" asks only when its dialog says what it does: a written message, money, deleting, an account
        SOFT.matches(item.label.trim().lowercase()) -> look.hasWrittenMessage() || look.items.any { it.id != item.id && risky(it.label, finalWord) }
        finalWord(item.label) -> true
        else -> item.label.isBlank() && !item.hidden && !item.editable && (item.clickable || item.kind == ItemKind.BUTTON) && look.hasWrittenMessage()
    }

    /** A line of the dialog that makes its plain "OK" final: a final word that is not itself a plain one, or money or an account. */
    private fun risky(label: String, finalWord: (String) -> Boolean): Boolean {
        val l = label.trim().lowercase()
        return l.isNotEmpty() && ((finalWord(l) && !SOFT.matches(l)) || STAKES.containsMatchIn(l))
    }

    /** The answers of a dialog, with nothing else on the button. "Allow" is not one: a permission is asked about. */
    private val SOFT = Regex("^(ok|okay|continue|proceed|yes|got it|haan|theek hai|ठीक है|हाँ)[.!]?$")
    private val STAKES = Regex(
        "(₹|\\brs\\.?\\s?\\d|\\bamount\\b|\\bpay|\\bupi\\b|\\bbank|\\bdelete|\\bremove|\\berase|\\baccount|\\bpassword|\\bsign (in|out)|" +
            "\\blog ?out|\\bsubscri|\\bcharge|\\bpermanent|\\bcannot be undone|\\bcan't be undone|\\bsend|\\bmessage)",
    )

    private fun ScreenLook.hasWrittenMessage(): Boolean = items.any { it.editable && !it.hidden && !it.value.isNullOrBlank() }

    private fun area(b: Box): Long = (b.right - b.left).toLong() * (b.bottom - b.top)

    /**
     * The message as she reads it out before sending (guard G-05): all of it up to [MAX_READ] characters; past that its start, and
     * how many words more she is not reading, so a yes is never to words she did not say. (start, words left out).
     */
    fun quote(text: String): Pair<String, Int> {
        val t = text.trim()
        if (t.length <= MAX_READ) return t to 0
        val head = t.take(MAX_HEAD).substringBeforeLast(' ')
        return head to t.removePrefix(head).trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    }

    const val MAX_READ = 160
    private const val MAX_HEAD = 80
}
