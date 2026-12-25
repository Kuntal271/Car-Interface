package dev.kuntal.cockpit.voice.core

/**
 * Screen control's confirmation gate (ADR-0016): an act that cannot be undone (send, delete, pay, buy, call, post, uninstall, sign
 * out...) is asked about by voice first, in a few words that name what she will do ("Send 'running late' to Rahul?"). Decided from
 * the target's label and the act alone, so a model that forgets to ask cannot get past it.
 */
object FinalActs {
    /** English words on a button that make tapping it final. Whole words: "Facebook" is not "book", "Sender" is not "send". */
    private val EN = listOf(
        "send", "delete", "remove", "pay", "buy", "order", "call", "post", "submit", "uninstall", "sign out", "log out", "logout",
        "transfer", "book", "confirm", "place order", "checkout", "purchase", "publish", "reply all",
    )
    /** The same in Hindi and Hinglish, as an app in Hindi or the driver's own words label them. */
    private val HI = listOf(
        "bhejo", "bhej do", "bhejein", "delete karo", "hatao", "hata do", "mitao", "mita do", "pay karo", "kharido", "call karo",
        "भेजें", "भेजो", "हटाएं", "हटाओ", "मिटाएं", "भुगतान", "खरीदें", "कॉल करें",
    )
    private val WORDS = Regex(
        "(?<![\\p{L}\\p{N}])(" + (EN + HI + ScreenGate.MORE).sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])",
    )
    /** A field a message is written in: typing there with the send key is sending. */
    private val MESSAGE_FIELD = Regex("(?i)\\b(message|reply|comment|post|chat|tweet|caption|text|email|sms|सन्देश|संदेश)\\b")
    private val SEND_WORDS = setOf("send", "bhejo", "bhej do", "bhejein", "भेजें", "भेजो", "reply all", "post")
    /** A line under a chat's title that is not who it is with. */
    private val NOT_A_NAME = Regex("(?i)^(online|typing.*|last seen.*|\\d{1,2}:\\d{2}.*|today|yesterday|search|back|more options|.{0,1})$")

    /** The final word in [label], lowercased; null when it has none. */
    fun word(label: String): String? = WORDS.find(label.lowercase())?.value

    /** Whether [act], chosen from [look], cannot be undone and needs the driver's yes first. */
    fun isFinal(act: ScreenAct, look: ScreenLook): Boolean = when (act) {
        // a tap by id, a long press and a tap by coordinates: judged alike, on the item they land on (guard G-01)
        is ScreenAct.Tap, is ScreenAct.LongPress, is ScreenAct.TapAt ->
            ScreenGate.target(act, look)?.let { t ->
                ScreenGate.final(t, look) { l -> word(l) != null } || ScreenGate.around(act, t, look)?.let { ScreenGate.finalPart(it, ::word) } != null
            } == true
        is ScreenAct.Type -> act.submit && look.item(act.id)?.let { MESSAGE_FIELD.containsMatchIn(it.label) || look.isChat() } == true
        else -> false
    }

    /**
     * What she asks before [act]: "Send 'running late' to Rahul?", "Tap Delete in Gmail?". [typed]: the text typed into this
     * screen's field earlier in the run (a Send tap after a Type), so she can say what will be sent.
     */
    fun question(act: ScreenAct, look: ScreenLook, typed: String?, lang: Lang): String {
        val pressed = pressed(act, look)
        val label = named(pressed)
        // What the field on this screen holds wins over the last text typed in the run (which may have been on another screen).
        val text = (act as? ScreenAct.Type)?.text ?: look.items.firstOrNull { it.editable && !it.hidden && !it.value.isNullOrBlank() }?.value ?: typed
        val sending = act is ScreenAct.Type || word(label) in SEND_WORDS || (label.isEmpty() && text != null)
        val who = if (sending) recipient(look) else null
        return when {
            sending && text != null -> sendLine(text, who, lang)
            else -> tapLine(label, ScreenCost.of(pressed, look).takeIf { ScreenCost.SPENDS.containsMatchIn(label) }, look.app, lang)
        }
    }

    /** The item touched, and the button around it when it is only a text inside one. */
    private fun pressed(act: ScreenAct, look: ScreenLook): List<ScreenItem> =
        ScreenGate.target(act, look)?.let { listOfNotNull(it, ScreenGate.around(act, it, look)) }.orEmpty()

    /** The words she names it by: its own, or what the button around it does. */
    private fun named(pressed: List<ScreenItem>): String {
        val own = pressed.firstOrNull()?.label.orEmpty().trim()
        return pressed.getOrNull(1)?.takeIf { word(own) == null }?.let { ScreenGate.finalPart(it, ::word) } ?: own
    }

    /** "Tap Place order in Swiggy, 486 rupees?": what it costs is said when it spends money, and that she cannot tell when she cannot. */
    private fun tapLine(label: String, cost: ScreenCost.Cost?, app: String, lang: Lang): String {
        val en = lang == Lang.En
        // said already when it is in the button's own words
        val sum = (cost as? ScreenCost.Cost.Of)?.amount?.takeIf { it !in label }?.let { if (en) ", $it rupees" else ", $it rupaye" }.orEmpty()
        val unsure = if (cost != ScreenCost.Cost.Unclear) "" else if (en) " I can't tell the total." else " Total pata nahi chal raha."
        return if (en) "Tap ${label.ifEmpty { "that" }} in $app$sum?$unsure" else "$app mein ${label.ifEmpty { "woh" }} dabaun$sum?$unsure"
    }

    /** All of a message she can read out; past that its start and how many words more (guard G-05). */
    private fun sendLine(message: String, who: String?, lang: Lang): String {
        val (head, more) = ScreenGate.quote(message)
        val text = if (more == 0) "'$head'" else if (lang == Lang.En) "'$head...' and $more more words" else "'$head...' aur $more shabd"
        return when {
            lang == Lang.En && who != null -> "Send $text to $who?"
            lang == Lang.En -> "Send $text?"
            who != null -> "$who ko $text bhej doon?"
            else -> "$text bhej doon?"
        }
    }

    /** Who a chat is with: the top-most line of text near the top of the screen (WhatsApp's title bar). */
    fun recipient(look: ScreenLook): String? = look.items
        .filter { it.kind == ItemKind.TEXT && !it.hidden && it.box.top < look.height * TITLE_BAND && it.label.isNotBlank() }
        .filter { it.label.trim() != look.app && !NOT_A_NAME.matches(it.label.trim()) }
        .minByOrNull { it.box.top }?.label?.trim()?.take(MAX_NAME)

    private fun ScreenLook.isChat(): Boolean = items.any { it.kind == ItemKind.BUTTON && word(it.label) in SEND_WORDS }

    private const val TITLE_BAND = 0.2
    private const val MAX_NAME = 40
}

/** The item with [id] in this look; null when there is none. */
fun ScreenLook.item(id: Int): ScreenItem? = items.firstOrNull { it.id == id }
