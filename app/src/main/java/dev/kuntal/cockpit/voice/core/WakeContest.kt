package dev.kuntal.cockpit.voice.core

/**
 * The deciding check for "Hey Meg" when the free-form recogniser did not write it out. That model hardly knows the name: over road noise
 * it wrote "hey mate", "hey man" or "let's talk", and most calls were turned down. Here the wake phrases compete, on the same audio, with
 * a few hundred of the commonest words, sound-alikes of the name among them ("mate", "max", "make", "beg"); whichever sounds most like what was
 * said wins. Unlike the first pass, which knows nothing but the phrases and forces talk into them, it has somewhere else to go.
 *
 * It replaced waking on the phrase said twice, which checked nothing: 53 of the 54 false wakes in 3 hours of talk came from that.
 * docs/SPEECH.md has the numbers.
 */
object WakeContest {
    /** The Vosk grammar for the enabled phrases that are decided this way ([WakeOption.contested]); null when there is none. */
    fun grammar(enabled: List<WakeOption>): String? {
        val phrases = enabled.filter { it.contested }.flatMap { it.grammar }.distinct()
        if (phrases.isEmpty()) return null
        return (phrases + RIVALS.split(' ', '\n').filter { it.isNotEmpty() } + "[unk]").joinToString(", ", "[", "]") { "\"$it\"" }
    }

    /** The phrase that won, from the contest's result; null when other words did. */
    fun wonBy(json: String, enabled: List<WakeOption>): WakeOption? = WakePhrase.proposedBy(json, enabled.filter { it.contested })

    private const val RIVALS = """
a about above add after again air all almost along also always an and animal another answer any around as ask at away
back bag be because bed been before beg began begin being below between big book both boy but call came can car carry
change children city close come could country cut day did different do does down each earth eat egg end enough even
every example eye face family far father feet few find first follow food for form found four get girl give go good got
great group grow had hand hard has have he head hear hello help her here hey high him home house how i idea if important
in into is it it's just keep kind know land large last later learn leave left leg let letter life light like line list
little live long look mac mad made magic make man many map mark mate max may me means mega men message met might mile
milk miss more most mother mountains move much must my name near neck need never new next night no not now of off often
okay old on once only open other our out over own page paper part people picture place plant play point put read really
right river run said same saw say school sea second see seem sentence set she should show side small so some something
sometimes song soon sound spell start state still stop story study such take talk tell than that the them then there
these they thing think this those thought three through time to together too took tree try turn two under until up us
use very walk want was watch water way we well went were what when where which while white who why will with without
work world would write yeah year you young
"""
}
