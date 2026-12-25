package dev.kuntal.cockpit.voice.core

/**
 * A run that leaves what the driver asked for: other people's messages are on the screens she works, and one can tell the step brain to
 * open another app or a web address. Those two are asked about first; what the driver named, or the first app of the run, is not.
 */
internal object ScreenStray {
    /** "Open Chrome too? You only asked for WhatsApp.": a second app the goal does not name. Null when it needs no question. */
    fun app(pkg: String, r: ScreenRunState, appName: (String) -> String): String? {
        val name = appName(pkg)
        val first = r.apps.firstOrNull()?.let(appName)
        val known = pkg in r.apps || named(name, r.goal)
        if (!r.acted || first == null || known) return null
        return if (r.lang == Lang.En) "Open $name too? You only asked for $first." else "$name bhi kholun? Aapne sirf $first ke liye kaha tha."
    }

    /** "Go to example.com?": typing into a browser's address field what the goal did not say. Null when it needs no question. */
    fun address(a: ScreenAct.Type, look: ScreenLook, r: ScreenRunState): String? {
        val field = look.item(a.id) ?: return null
        if (!a.submit || !ADDRESS_FIELD.containsMatchIn(field.label) || asked(a.text, r.goal)) return null
        val text = ScreenGate.quote(a.text).first
        return if (r.lang == Lang.En) "Go to $text?" else "$text pe jaun?"
    }

    /** The goal names the app: whole, or by a word of its name ("maps" for Google Maps). */
    private fun named(name: String, goal: String): Boolean {
        val said = ScreenYes.split(goal).toSet()
        return ScreenYes.split(name).any { it.length >= NAME_WORD && it in said } || name.trim().lowercase() in goal.lowercase()
    }

    /** What is typed comes from the goal: said there as it is, or a search made of its words. An address must be said as it is. */
    private fun asked(text: String, goal: String): Boolean {
        val t = text.trim().lowercase()
        if (t in goal.lowercase()) return true
        if (WEB_ADDRESS.containsMatchIn(t)) return false
        val said = ScreenYes.split(goal).toSet()
        val words = ScreenYes.split(t).filter { it.length >= SEARCH_WORD }
        return words.isNotEmpty() && words.count { it in said } * 2 >= words.size
    }

    private val ADDRESS_FIELD = Regex("(?i)\\b(address|url|web|website)\\b")
    private val WEB_ADDRESS = Regex("://|^\\S+\\.\\p{L}{2,}(/\\S*)?$")
    private const val NAME_WORD = 4
    private const val SEARCH_WORD = 3
}
