package dev.kuntal.cockpit.voice.core

/**
 * The answer to "Where to?": a command the grammar knows ("take me home", "nearest petrol pump") is carried out; a place name
 * ("Indiranagar", "the airport", "home") is navigated to; anything else ("umm", "what can you do") is asked again, so she keeps going
 * until a destination is clear (the controller caps the re-asks). A refusal never gets here ([Answers.turnsDown]).
 */
internal object WhereTo {
    fun answer(text: String, ctx: PlanContext, r: Replies): Outcome =
        place(text)?.let { Planner.plan(it, ctx) } ?: Outcome.Ask(r.whereTo(), r.hintWhereTo(), Question.Destination)

    private fun place(text: String): MegCommand? {
        val heard = LocalGrammar.normalize(text)
        if (unclear(heard) || LocalGrammar.parseAnswer(text) == MegCommand.Yes) return null
        val s = heard.replace(LEAD, "")
        // the answer to "Where to?" is a place: "go to the airport" is the route even if an app by that name could be meant
        val said = LocalGrammar.parse(if (s == heard) text else s)?.command.let(::meant)
        return when {
            HOME.matches(s) -> MegCommand.Navigate("home")                      // here home is the place, not the cockpit's Home screen
            said is MegCommand.Navigate || said is MegCommand.FindNearby || said is MegCommand.AddStop -> said
            said != null -> null
            else -> named(s.removePrefix("to ").removePrefix("the ").trim())
        }
    }

    private fun unclear(heard: String) = heard in NOT_PLACES || THINKING.containsMatchIn(heard) || Negation.refuses(heard) && !Refusal.command(heard)

    /** [place] read as "navigate to ...", so a change of mind in it is heard: "airport, no, the railway station". */
    private fun named(place: String): MegCommand? {
        val go = LocalGrammar.parse("navigate to $place")?.command as? MegCommand.Navigate ?: return null
        val w = go.query.split(' ').filter { it.isNotEmpty() }
        return go.takeIf { w.size in 1..MAX_PLACE_WORDS || w.size in 1..MAX_ADDRESS_WORDS && w.none { word -> word in CHATTER } }
    }

    /** Asked "Where to?", a guess at a place ("mujhe Hebbal jaana hai") is the answer. */
    private fun meant(c: MegCommand?): MegCommand? = (c as? MegCommand.OpenApp)?.otherwise ?: (c as? MegCommand.Loose)?.guess ?: c

    private const val MAX_PLACE_WORDS = 6
    /** An address read out in full: "Phoenix Marketcity Whitefield Main Road Mahadevapura Bengaluru". */
    private const val MAX_ADDRESS_WORDS = 12
    /** So many words with one of these in them are the passengers talking. "Main" (a road) and "IT" (a park) are not here. */
    private val CHATTER = WordRule.words(
        "i me my you your we us that this is are was were he she they what why who how when mujhe mujhko tum tumne hum maine kya kyun kab kaise " +
            "hai hain tha thi hoon hun raha rahi rahe gaya gayi nahi bahut woh wo yeh ye bola bolo aaj kal said think know because",
    )
    /** Said in front of the place: "chalo ghar", "haan airport", "no, the airport". "No 5, Church Street" is an address. */
    private val LEAD = Regex("^(?:(?:chalo|haan ji|haanji|haan|no|nahi|nahin) (?!\\d))+")
    private val HOME = Regex("^(?:(?:go|to|back|wapas) )*(?:my )?(?:home|ghar|घर)$")
    /** She is asked to wait, or is told nobody knows yet, whatever follows: "wait let me think", "I'm not sure", "mujhe nahi pata". */
    private val THINKING = Regex("^(?:wait|ek minute|let me think|let me see|sochne do|(?:i m |i am )?not (?:really )?sure|i don t know|i dont know|" +
        "(?:mujhe |humein )?(?:nahi |nahin )?(?:pata|malum|maloom)(?: nahi| nahin)?(?: hai)?$)(?: |$)")
    /** Fillers and doubts that are no place: "umm", "I don't know". */
    private val NOT_PLACES = setOf("um", "umm", "hmm", "uh", "dont know", "don t know", "kahin bhi", "anywhere", "nowhere")
}
