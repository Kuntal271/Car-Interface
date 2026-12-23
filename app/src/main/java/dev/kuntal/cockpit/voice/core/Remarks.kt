package dev.kuntal.cockpit.voice.core

/** Team meg: a command of the cockpit said with a remark around it. */
internal object Remarks {
    /**
     * A control with a remark around it (qa-voice round 4): "it's glaring dim the display", "i pressed the wrong thing go back",
     * "youtube bas karo ab". The words left after dropping some at the start, or the last one, are tried as a control of the cockpit
     * alone (closing, back, brightness, a setting, Home): never a song, a place, a call or a message, which a remark could be part of.
     */
    fun command(s: String, controls: (String) -> MegCommand?): MegCommand? {
        val w = s.split(' ')
        // a question or a "don't" is no command with a remark: "how do I go back", "don't reset my home screen"
        if (w.size < ASIDE_MIN || asks(w)) return null
        // Hinglish puts the verb last: "dhoop aa rahi hai brightness badha do", after a remark that says what happened ("ho gaya")
        val hinglish = w.last() in LAST_VERBS && w.any { it in HAPPENED }
        val tails = (2..minOf(w.size - 2, ASIDE_MAX)).map { w.drop(it) }.filter { hinglish || it.first() in ASIDE_VERBS } +
            listOfNotNull(w.dropLast(1).takeIf { w.last() in ASIDE_LAST })
        return tails.firstNotNullOfOrNull { t -> controls(t.joinToString(" "))?.takeIf { ActForms.of(it) in ASIDE_OK } }
    }

    /** A control said last, Hinglish style, after a remark ("... bluetooth settings kholo"): only where the whole read as a call. */
    fun after(s: String, controls: (String) -> MegCommand?): MegCommand? {
        val w = s.split(' ')
        if (w.last() !in LAST_VERBS) return null
        return (2..w.size - 2).map { w.drop(it) }.firstNotNullOfOrNull { t ->
            controls(t.joinToString(" "))?.takeIf { ActForms.of(it) in ASIDE_OK || ActForms.of(it) in AFTER_OK }
        }
    }

    private val AFTER_OK = setOf("radio", "settings_page")
    private val LAST_VERBS = setOf("kholo", "karo", "hatao", "lagao", "dikhao", "kardo", "do", "jao")
    /** The words of a remark that tells what happened: "galat screen khul gayi", "andhera ho gaya", "dhoop aa rahi hai". */
    private val HAPPENED = setOf("gaya", "gayi", "gaye", "hai", "hain", "rahi", "raha", "rahe", "diya", "di")

    private fun asks(w: List<String>) = w.first() in ASIDE_ASKS || w.last() == "kya" || w.any { it in ASIDE_NOT }

    private const val ASIDE_MIN = 3
    private const val ASIDE_MAX = 8
    /** What a command after a remark starts with: "... dim the display", "... go back". */
    private val ASIDE_VERBS = setOf("go", "dim", "brighten", "close", "shut", "turn", "switch", "set", "put", "make", "show", "open", "stop",
        "hide", "reduce", "increase", "lower", "raise", "remove", "add", "change", "use")
    /** A word said after the command: "youtube bas karo ab". */
    private val ASIDE_LAST = setOf("ab", "now", "please", "yaar", "na", "bhai", "jaldi", "abhi", "plz")
    private val ASIDE_ASKS = setOf("is", "are", "was", "were", "does", "did", "how", "why", "what", "when", "where", "which", "who", "kya", "kyun",
        "kaise", "kab", "can", "could", "should")
    private val ASIDE_NOT = setOf("don", "dont", "never", "not", "mat", "nahi", "nahin", "t")
    private val ASIDE_OK = setOf("close", "back", "brightness", "night", "standby", "panel", "drive_view", "map", "camera", "dismiss",
        "setting", "home_layout", "theme")
}
