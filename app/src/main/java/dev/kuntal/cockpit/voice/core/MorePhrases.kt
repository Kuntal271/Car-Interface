package dev.kuntal.cockpit.voice.core

/**
 * "Dusra gaana lagao", "ek aur sunao", "kuch aur lagao": another one, not a song called "dusra" or "ek aur" (night M2). Only when
 * every word is one of these: "dusra aadmi ke gaane lagao" and "aur is pyaar bajao" name something.
 */
object MorePhrases {
    private val ANOTHER = WordRule.words("aur agla agli next dusra doosra dusri doosri")
    private val AROUND = WordRule.words("ek kuch koi wala wali")
    private val SONG = WordRule.words("gaana gana gaane gane song")
    private val AWAY = Regex("^(?:ye |yeh |is )?(?:gaana|gana|song) (?:hatao|hata do|nahi) ")
    private val PLAY_VERB = Regex(" (?:lagao|bajao|chalao|laga do|baja do|chala do)$")
    private val TELL_VERB = Regex(" (?:sunao|suna do)$")
    private val CHANGE = Regex("^(?:ye |yeh |is )?(?:gaana|gana|gaane|song)(?: ko)? (?:change|skip|next) (?:karo|kar do)$")

    /** The next song; null for "ek aur sunao" with no word for a song, which after a joke is one more of those (her chat has it). */
    fun parse(s: String): MegCommand? {
        if (CHANGE.matches(s)) return MegCommand.Media(MediaOp.Next)
        val asked = s.replaceFirst(AWAY, "")
        val what = asked.replace(PLAY_VERB, "").replace(TELL_VERB, "")
        val song = PLAY_VERB.containsMatchIn(asked) || what.split(' ').any { it in SONG }
        return MegCommand.Media(MediaOp.Next).takeIf { song && another(what) }
    }

    /** Whether [q] says only "another": no name to search for. */
    fun another(q: String): Boolean = q.split(' ').let { w -> w.any { it in ANOTHER } && w.all { it in ANOTHER || it in AROUND || it in SONG } }
}
