package dev.kuntal.cockpit.voice.core

/**
 * Builds the grammar before it is needed: its hundreds of patterns are made on first use, which was the driver's first command of the
 * day, on the main thread. Run once, off it, soon after the start. In this order: [ActForms] reads its own phrases through the grammar.
 */
object GrammarWarm {
    fun run() {
        LocalGrammar.detectLang(TALK)
        LocalGrammar.parse(TALK)
        check(ActForms.ALL.isNotEmpty())
    }

    /** No command, so every rule is tried. */
    private const val TALK = "the hills look lovely this evening"
}
