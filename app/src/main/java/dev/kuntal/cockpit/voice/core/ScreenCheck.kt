package dev.kuntal.cockpit.voice.core

/**
 * What the loop checks itself rather than taking the model's word: whether a "done" agrees with the screen ([contradicts]), whether a
 * goal is only a question ([isQuestion]), and how an act is said once done ([did]). She never says done when the screen shows not.
 */
object ScreenCheck {
    private val QUESTION = Regex(
        "^(what|whats|what's|how|when|where|which|who|whom|is|are|does|can you see|tell me|read|kya|kitna|kitni|kitne|kab|kahan|" +
            "kaun|kaunsa|batao|bata do|padho|padh ke)\\b|\\?$|\\b(kya hai|kitna hai|kitni der|batao|bata do|padh do|padho)$",
        RegexOption.IGNORE_CASE,
    )
    /** Switching something on or off, not any "on" ("play it on YouTube Music" wants no switch). */
    private val TURN_ON = Regex("\\b((turn|switch|put) (it |\\w+ )?on|on (karo|kar do)|chalu|chaalu|enable|activate)\\b|\\bon$", RegexOption.IGNORE_CASE)
    private val TURN_OFF = Regex("\\b((turn|switch) (it |\\w+ )?off|off (karo|kar do)|band|bandh|disable|deactivate)\\b|\\boff$", RegexOption.IGNORE_CASE)
    private val SENDING = Regex("\\b(send|reply|message|text|tell|bhejo|bhej|likho|bolo|msg|post|comment)\\b", RegexOption.IGNORE_CASE)
    private const val MIN_WORD = 3

    /** Whether [goal] only asks about the screen ("how much time is left", "what does Rahul's message say"). */
    fun isQuestion(goal: String): Boolean = QUESTION.containsMatchIn(goal.trim())

    /**
     * Why "done" cannot be true on [look]; null when nothing contradicts it. [acted]: some act was carried out in the run. [typed]:
     * every text typed in it. Checked: an action with nothing done; a switch named in the goal still showing the other state; a
     * message typed for a send still sitting in its box.
     */
    fun contradicts(goal: String, look: ScreenLook, acted: Boolean, typed: List<String>): String? = when {
        isQuestion(goal) -> null
        !acted -> "Nothing has been done on the screen yet."
        else -> switchAgainst(goal, look) ?: unsent(goal, look, typed)
    }

    /** A message typed for a send that still sits in its box. */
    private fun unsent(goal: String, look: ScreenLook, typed: List<String>): String? {
        if (!SENDING.containsMatchIn(goal)) return null
        val waiting = look.items.firstOrNull { i -> i.editable && !i.hidden && typed.any { t -> t.isNotBlank() && i.value?.trim() == t.trim() } }
        return waiting?.let { "The message \"${it.value?.trim()}\" is still in the box: it was not sent." }
    }

    private fun switchAgainst(goal: String, look: ScreenLook): String? {
        val want = when {
            TURN_OFF.containsMatchIn(goal) -> "off"
            TURN_ON.containsMatchIn(goal) -> "on"
            else -> return null
        }
        val words = goal.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= MIN_WORD }.toSet()
        val sw = look.items.firstOrNull { i ->
            (i.kind == ItemKind.SWITCH || i.kind == ItemKind.CHECKBOX) && i.value != null &&
                i.label.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).any { it.length >= MIN_WORD && it in words }
        } ?: return null
        val now = if (sw.value == "on" || sw.value == "checked") "on" else "off"
        return if (now == want) null else "${sw.label.trim()} still shows $now."
    }

    /** [act] as it is said once done: "typed 'running late' in Message", "tapped Send", "scrolled down". */
    fun did(act: ScreenAct, look: ScreenLook, app: (String) -> String = { it }): String = when (act) {
        is ScreenAct.Tap -> "tapped ${name(act.id, look)}"
        is ScreenAct.TapAt -> "tapped the screen at ${act.x},${act.y}"
        is ScreenAct.LongPress -> "long-pressed ${name(act.id, look)}"
        is ScreenAct.Type -> "typed '${act.text}' in ${name(act.id, look)}" + if (act.submit) " and pressed enter" else ""
        is ScreenAct.Scroll -> "scrolled ${act.dir.name.lowercase()}" + (act.id?.let { " in ${name(it, look)}" }.orEmpty())
        ScreenAct.Back -> "went back"
        ScreenAct.Home -> "went to the home screen"
        is ScreenAct.Launch -> "opened ${app(act.pkg)}"
    }

    /** An item as she names it: its label, its kind when it has none; a password field only as one. */
    private fun name(id: Int, look: ScreenLook): String {
        val i = look.item(id) ?: return "the screen"
        return if (i.hidden) "a password field" else i.label.trim().ifEmpty { i.kind.name.lowercase() }
    }

    /** The item [act] works on, for the overlay's highlight. */
    fun target(act: ScreenAct, look: ScreenLook): Box? = when (act) {
        is ScreenAct.Tap -> look.item(act.id)?.box
        is ScreenAct.LongPress -> look.item(act.id)?.box
        is ScreenAct.Type -> look.item(act.id)?.box
        is ScreenAct.Scroll -> act.id?.let { look.item(it)?.box }
        is ScreenAct.TapAt -> Box(act.x - TAP_BOX, act.y - TAP_BOX, act.x + TAP_BOX, act.y + TAP_BOX)
        else -> null
    }

    private const val TAP_BOX = 24
}
