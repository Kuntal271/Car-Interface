package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.LocalGrammar

/**
 * Writes the Hindi in a transcript with Latin letters, the way people type Hinglish: "Volume थोड़ा कम करो" becomes "Volume thoda kam
 * karo". A cloud recogniser writes each language in its own script, inside one sentence too; the grammar, the phone book and the
 * captions all expect Hinglish in Latin letters (docs/VOICE.md 3.6a), and no phrase of the grammar mixes the two.
 *
 * Words people have a settled spelling for come from [WORDS], spelled as the grammar spells them. Everything else, mostly names, goes
 * letter by letter ([letters]). Text without Devanagari comes back untouched.
 */
object HinglishScript {
    /**
     * [text] as the rest of Meg should read it: in Latin letters, unless the grammar knows the sentence only as it was written. It has
     * Hindi phrases of its own, and one of them must not be lost to an unusual spelling here.
     */
    fun forMeg(text: String): String {
        val latin = toLatin(if (ENOUGH.matches(text)) text.replace("बस", "bas") else text)
        return if (latin != text && LocalGrammar.parse(latin) == null && LocalGrammar.parse(text) != null) text else latin
    }

    /**
     * "बस", "मेग, बस करो": enough. Only as the whole of what was said: in a longer sentence it is the bus ("बस स्टैंड ले चलो"), and "bas ..."
     * there would read as something to close.
     */
    private val ENOUGH = Regex(
        "^\\s*(?:(?:(?:hey|hi|ok|okay|हे|हाय|ओके)[\\s,]+)?(?:meg|मेग)[\\s,]+)?बस(?:\\s+(?:करो|कर दो|अब))?[\\s.!,।]*$", RegexOption.IGNORE_CASE,
    )

    /** The settled spelling of one Hindi word, or null when the table has none: a name, or not Hindi. */
    fun known(word: String): String? = WORDS[bare(word)]

    fun toLatin(text: String): String {
        if (text.none { it in DEVANAGARI }) return text
        val clean = text.replace(JOINERS, "").replace("।", ".").replace(OF, "of").replace("ज्ञ", "ग्य").let(HindiInitials::joined)
        val said = PHRASES.fold(clean) { s, (hindi, latin) -> s.replace(hindi, latin) }
        return RX_WORD.replace(said) { m -> bare(m.value).let { WORDS[it] ?: HindiInitials.of(it) } ?: letters(m.value) }
    }

    /**
     * One spelling per word to look up: the nukta dropped (ज़/ज, whether written as one character or two) and chandrabindu as anusvara
     * (हाँ/हां). Recognisers use either form.
     */
    private fun bare(w: String): String = buildString {
        for (c in w) when (c) {
            NUKTA -> Unit
            'ँ' -> append('ं')
            else -> append(WITHOUT_NUKTA[c] ?: c)
        }
    }

    /** A sound of the word: a consonant with the vowel after it. [vowel] null: the unwritten "a", which may be silent. */
    private class Sound(val consonant: String, var vowel: String?) {
        fun close(end: String) { vowel = (vowel ?: "a") + end }
    }

    /**
     * Letter by letter. The unwritten "a" after a consonant is silent at the end of a word ("राहुल" is Rahul) and between two sounded
     * syllables ("बदलो" is badlo); a name of four or more consonants keeps it often enough that only the last rule applies there.
     */
    private fun letters(word: String): String {
        val sounds = sounds(word)
        for (i in sounds.indices.reversed()) if (sounds[i].vowel == null) sounds[i].vowel = if (isSilent(sounds, i)) "" else "a"
        return sounds.joinToString("") { it.consonant + it.vowel }
    }

    private fun isSilent(sounds: List<Sound>, i: Int): Boolean {
        if (i == sounds.lastIndex) return sounds.size > 1
        if (i == 0 || sounds.size > SHORT_WORD) return false
        return !sounds[i - 1].vowel.isNullOrEmpty() && !sounds[i + 1].vowel.isNullOrEmpty() && sounds[i + 1].consonant.isNotEmpty()
    }

    private fun sounds(word: String): List<Sound> {
        val out = mutableListOf<Sound>()
        word.forEachIndexed { i, c ->
            val next = word.getOrNull(i + 1)
            when (c) {
                in CONSONANTS -> out += Sound(NUKTA_SOUNDS[c].takeIf { next == NUKTA } ?: CONSONANTS.getValue(c), null)
                in VOWELS -> out += Sound("", VOWELS.getValue(c))
                in SIGNS -> out.lastOrNull()?.vowel = SIGNS.getValue(c)
                // A nasal belongs to its syllable: "m" before a lip sound ("अंबानी" Ambani), else "n" ("इंदिरा" Indira).
                'ं', 'ँ' -> out.lastOrNull()?.close(if (next in LIPS) "m" else "n")
                'ः' -> out.lastOrNull()?.close("h")
                in '०'..'९' -> out += Sound((c - '०').toString(), "")
            }
        }
        return out
    }

    private const val SHORT_WORD = 3
    private const val NUKTA = '\u093C'
    private val DEVANAGARI = '\u0900'..'\u097F'
    private val RX_WORD = Regex("[\\u0900-\\u0963\\u0966-\\u097F]+")
    private val JOINERS = Regex("[\\u200B-\\u200D\\uFEFF]")
    /** "शेप ऑफ यू चलाओ": inside a name it is "of"; "off" stands last or before a word of doing ("ब्लूटूथ ऑफ करो"). */
    private val OF = Regex("(?<![\\u0900-\\u097F])ऑ[फ\\u095E]\\u093C?(?=\\s+[^\\s])(?!\\s+(?:कर|की|हो|है|रख|रहन|दो|और|मत|ना|प्ली))")
    private val LIPS = setOf<Char?>('प', 'फ', 'ब', 'भ', 'म')
    private val WITHOUT_NUKTA = mapOf('\u0958' to 'क', '\u0959' to 'ख', '\u095A' to 'ग', '\u095B' to 'ज', '\u095C' to 'ड', '\u095D' to 'ढ', '\u095E' to 'फ')

    // "फ" is f: recognisers leave its dot out, and it is one in every loanword and name (daftar, Farhan); the few true ph words are in the table.
    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z", '\u095C' to "d", '\u095D' to "dh", '\u095E' to "f",
    )
    private val NUKTA_SOUNDS = mapOf('ज' to "z", 'क' to "q")
    private val VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o",
        'औ' to "au", 'ऑ' to "o", 'ऍ' to "e",
    )
    private val SIGNS = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॉ' to "o", 'ॅ' to "e", '्' to "",
    )

    private val PHRASES = HinglishWords.PHRASES
    private val WORDS: Map<String, String> = HinglishWords.TABLE.lineSequence().flatMap { it.trim().splitToSequence(' ') }.filter { it.isNotEmpty() }
        .associate { pair -> bare(pair.substringBefore('=')) to pair.substringAfter('=').replace('_', ' ') }
}
