package dev.kuntal.cockpit.voice.core

/**
 * "Say that again", "what did you say", "phir se bolo": a truck passed while she talked (PM backlog item 4). The words are fixed and
 * whole: "repeat" alone and "repeat this" are the player's repeat mode, and "dobara chalao" / "dobara bajao" restart the song.
 */
object SayAgainPhrases {
    private val PHRASES = setOf(
        "say that again", "say it again", "say again", "say that once more", "say it once more", "can you say that again",
        "could you say that again", "please say that again", "say that again please", "repeat that", "repeat that please",
        "please repeat that", "can you repeat that", "could you repeat that", "repeat what you said", "what did you say", "what did you just say",
        "what was that", "come again", "sorry what", "sorry what was that", "pardon", "pardon me", "i didn t catch that", "i didn t hear you",
        "i didn t hear that", "one more time", "phir se sunao", "fir se sunao", "phir se suna do",
        "phir se bolo", "fir se bolo", "phir se boliye", "fir se boliye", "phir se batao",
        "fir se batao", "dobara bolo", "dobara boliye", "dubara bolo", "ek baar aur bolo", "ek baar phir se bolo", "kya bola", "kya bola aapne",
        "aapne kya bola", "kya kaha", "aapne kya kaha", "kya kaha aapne", "kya bola tumne", "suna nahi", "sunai nahi diya",
        "फिर से बोलो", "दोबारा बोलो", "क्या बोला", "क्या कहा", "फिर से बताओ",
    )

    fun parse(s: String): MegCommand? = if (s in PHRASES) MegCommand.SayAgain else null
}
