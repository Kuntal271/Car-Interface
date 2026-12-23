package dev.kuntal.cockpit.voice.core

import java.util.Locale

/**
 * What keeps Meg's words and the car in step when her chat model answers: the chat can say "Done, destination set" and call no act
 * (the owner heard exactly that). [claims] spots such words in an answer that called no act; [unclaim] is the round that asks again;
 * [leaked] finds her joke angle sent as a command. MegChat applies them; MegChatRealTest replays real answers through them.
 */
object MegClaims {
    /**
     * Whether [words] say she did (or is doing, or will do) something in the car: "Done, destination set", "I've turned it down",
     * "Playing some jazz", "daal rahi hoon", "kar diya". Asked only of an answer that called no act, where any such claim is false:
     * nothing in the car happened. First person and sentence starts only, so a joke about someone "playing cricket" is no claim.
     */
    fun claims(words: String): Boolean = SENTENCE.split(words).filterNot { SECOND_PERSON.containsMatchIn(it) }.any { s -> CLAIMS.any { it.containsMatchIn(s) } }

    // A sentence about what the driver did is no claim of hers: "Arre, tumne toh kamaal kar diya!" was praise, and was replaced
    // with "Sorry, I didn't actually do that."
    private val SENTENCE = Regex("""(?<=[.!?])\s+""")
    private val SECOND_PERSON = Regex("""\b(tumne|aapne|apne|tune|you've|you have|you did)\b""", RegexOption.IGNORE_CASE)

    /**
     * The round after an answer that claimed an action but called no act ([claims]): the driver's words are asked again, with a note
     * that last time nothing was done. Measured live: with her claim kept and a system note after it the model went off the rails
     * ("Sign in to access your Google Account... I can't set destinations"); asked afresh with the note it called act every time,
     * and plain talk that only looked like a claim was simply answered again. [first]: the first round's messages.
     */
    fun unclaim(first: List<BrainMessage>): List<BrainMessage> {
        val last = first.lastOrNull()?.takeIf { it.role == "user" } ?: return first
        return first.dropLast(1) + last.copy(content = last.content + UNCLAIM_NOTE)
    }

    /**
     * The phrases in [commands] that came from her joke angle, not from the driver: "play filter coffee pun joke" when the angle was
     * "a silly pun about filter coffee" and the driver only asked for a joke. Never carried out. [sent]: the first round's messages,
     * whose system prompt holds the angle; [said]: what the driver said (a topic of their own is theirs to ask for).
     */
    fun leaked(commands: List<String>, sent: List<BrainMessage>, said: String): List<String> {
        val topic = sent.firstOrNull { it.role == "system" }?.content?.let { SPARK.find(it)?.groupValues?.get(1) }?.lowercase(Locale.US)
        val asked = said.lowercase(Locale.US)
        return commands.filter { c ->
            val p = c.lowercase(Locale.US)
            (topic != null && topic in p && topic !in asked) || JOKE_WORDS.findAll(p).any { it.value !in asked }
        }
    }

    /** The second round's result for phrases [leaked] from her joke angle: nothing was done, and she tells the joke in words. */
    fun jokeNotCommand(phrases: List<String>): String =
        "Nothing was done: " + phrases.joinToString(", ") { "\"$it\"" } + " came from your joke angle and is not a command. " +
            "If they asked for a joke, tell it now in words."

    internal const val UNCLAIM_NOTE = "\n\n(A note from the car, not the driver: last time you said you did this without calling act, " +
        "so nothing happened. To do it, call act. If it is only talk, just answer, without saying you did anything.)"

    /** The joke angle as [facts] writes it; group 1 is the topic. */
    private val SPARK = Regex("""about (.+?)\. Never use this""")
    private val JOKE_WORDS = Regex("""\b(joke|jokes|pun|one-liner|punchline)\b""")

    private const val HI_DO = "(delete kar|export kar|kar|daal|dal|laga|chala|chalu|set|band|bhej|dhoond|dhoondh|dhundh|baja|khol|rakh" +
        "|shuru|hata|badal|badha|ghata)"

    /** First-person claims of an action, English and Hinglish ([claims]). */
    private val CLAIMS = listOf(
        Regex(
            """\b(i'?ve|i have|i'?m|i am|i'?ll|i will|let me|i just)\s+(just\s+|now\s+|already\s+)?(set|setting|put|putting|turn(ed|ing)?|""" +
                """play(ed|ing)?|start(ed|ing)?|call(ed|ing)?|dial(l?ed|l?ing)?|navigat(e|ed|ing)|find|found|finding|search(ed|ing)?|""" +
                """open(ed|ing)?|add(ed|ing)?|remember(ed)?|not(e|ed|ing)|sav(e|ed|ing)|lower(ed|ing)?|rais(e|ed|ing)|send(ing)?|sent|""" +
                """messag(e|ed|ing)|text(ed|ing)?|skip(ped|ping)?|paus(e|ed|ing)|mut(e|ed|ing)|book(ed|ing)?|switch(ed|ing)?|""" +
                """queu(e|ed|ing)|tak(e|ing) you|chang(e|ed|ing)|enabl(e|ed|ing)|disabl(e|ed|ing)|updat(e|ed|ing)|reset(ting)?|""" +
                """clos(e|ed|ing)|dimm(ed|ing)|brighten(ed|ing)?|zoom(ed|ing)?|delet(e|ed|ing)|export(ed|ing)?|remov(e|ed|ing)|""" +
                """shut(ting)?)\b""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """(^|[.!?]\s+)(done|all set|ok(ay)?,? done|calling|playing|navigating|setting|turning|opening|starting|finding|searching|""" +
                """lowering|raising|muting|pausing|skipping|changing|enabling|disabling|switching|closing|closed|dimming|zooming|deleting|""" +
                """exporting|adding|removing|cancell?ing|ending|stopping|saving|logging|sending|showing|hiding|taking (you|us|it|that)|""" +
                """putting (it|that|on)|heading to)\b""",
            RegexOption.IGNORE_CASE,
        ),
        Regex("""\b(destination|route|alarm|reminder|volume) (is )?(set|changed|lowered|raised)\b|\bstarting navigation\b""", RegexOption.IGNORE_CASE),
        // a setting or Home said to be changed ("the clock is now 12-hour", "chat is turned off", "Home updated") with nothing run
        Regex("""\b(setting|settings|clock|units?|theme|voice|standby|home( screen)?|splash|motion|alerts|chat|wake (word|phrase)) """ +
            """(is |are |has been |have been )?(now|changed|switched|updated|turned (on|off)|set to|reset)\b""", RegexOption.IGNORE_CASE),
        // Hinglish verbs do not say who did it ("traffic ne humein hostage kar liya hai"): only forms that are hers count, "daal rahi
        // hoon", "chalata hoon", "laga dungi", "maine ... kar diya", or a sentence that starts with the deed ("Kar diya, ...").
        Regex("""(?<!baat )\b$HI_DO\s?(rahi|raha|deti|deta|leti|leta|ti|ta|chuki|chuka)\s(hoon|hu|hun)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b$HI_DO\s?(dungi|dunga|lungi|lunga|doongi|doonga)\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[.!?,]\s*)$HI_DO\s?(diya|di|dia|liya|li)\b|\bmaine\b[^.!?]{0,40}\b(diya|di|dia|liya|li)\b""", RegexOption.IGNORE_CASE),
        // "Trip delete kar diya hai": with "hai" only for deeds of the cockpit's ("traffic ne pareshaan kar diya hai" is no claim).
        Regex("""\b(delete|export|close|band|set|dim|zoom|hata)\s(kar\s)?(diya|di|dia)\shai\b""", RegexOption.IGNORE_CASE),
        // "Gaana laga diya!": given at the end of a sentence it is her deed ("liya", taken, is left out: "hostage kar liya").
        Regex("""\b$HI_DO\s?(diya|di|dia)\s*($|[!.])""", RegexOption.IGNORE_CASE),
    )
}
