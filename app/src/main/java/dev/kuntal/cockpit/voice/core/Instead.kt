package dev.kuntal.cockpit.voice.core

/**
 * "Ankit?" "No, Rohit": the yes-or-no question about a call or a trip, answered with who or where was meant (night M12). It was asked
 * "Yes or no?" again until she gave up.
 */
internal object Instead {
    private const val MAX_PLACE_WORDS = 4
    private const val CHALO = "chalo "
    /** Words that make it talk, not a place: "no, leave me alone". */
    private val TALK = setOf("i", "me", "my", "you", "we", "us", "it", "that", "this", "is", "what", "why", "mujhe", "tum", "main", "kya")

    /** The command meant in place of [then]; null when [text] names nobody and no place. */
    fun of(then: MegCommand, text: String, ctx: PlanContext): MegCommand? {
        val s = LocalGrammar.normalize(text)
        val said = Answers.insteadOf(s) ?: s
        val corrected = said != s
        return when {
            LocalGrammar.commandLike(said) || Negation.refuses(s) && !Refusal.command(s) || LocalGrammar.parseAnswer(said) == MegCommand.Yes -> null
            then is MegCommand.Call -> MegCommand.Call(said).takeIf { known(said, corrected, ctx) }
            then is MegCommand.Navigate && corrected ->
                (if (said.startsWith(CHALO)) chalo(said) else said.takeIf(::place))?.let { MegCommand.Navigate(it.removePrefix("to ").removePrefix("the ")) }
            else -> null
        }
    }

    /** The place in "chalo airport" (the verb first); null for "chalo theek hai", "chalo rehne do". */
    fun chalo(s: String): String? = s.removePrefix(CHALO).takeIf {
        it != s && place(it) && Plausible.place(it) && !SpokenNames.manner(it) && LocalGrammar.parseAnswer(it) == null && !Refusal.whole(it)
    }

    /** In the phone book. A bare word with no "no" before it must be a name for sure: talk in the car is not a near miss. */
    private fun known(name: String, corrected: Boolean, ctx: PlanContext): Boolean =
        ctx.contactsAllowed && ContactMatch.match(name, ctx.contacts()).any { corrected || ContactMatch.sure(name, it) }

    private fun place(s: String) = s.split(' ').let { w -> w.size <= MAX_PLACE_WORDS && w.none { it in TALK || Refusal.refuses(it) } }
}
