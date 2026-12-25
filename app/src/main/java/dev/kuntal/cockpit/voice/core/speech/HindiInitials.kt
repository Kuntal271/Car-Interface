package dev.kuntal.cockpit.voice.core.speech

/**
 * Initials written in Hindi letters: "एमजी रोड" is MG Road, not "emji road" (night M28). A word made of nothing but the names of English
 * letters, two or more, is its initials; letters written apart ("एम जी रोड") are joined only before a word that makes them a place,
 * since "जी" and "के" are Hindi words of their own.
 */
internal object HindiInitials {
    // Longest first: "एच" is H, not A and a leftover. Spelled as [HinglishScript] looks words up, without the nukta.
    private val LETTERS: List<Pair<String, String>> = (
        "डब्ल्यू=W डब्लू=W क्यू=Q एक्स=X वाई=Y जेड=Z एफ=F एच=H एल=L एम=M एन=N आर=R एस=S आई=I बी=B सी=C डी=D जी=G जे=J के=K पी=P टी=T यू=U वी=V " +
            "ई=E ओ=O ए=A"
        ).split(' ').map { it.substringBefore('=') to it.substringAfter('=') }.sortedByDescending { it.first.length }

    /** Hindi words, and names, that happen to spell letters: "come", "drink", "live", "vaccines", "heel". */
    private val WORDS = setOf("आईए", "पीए", "पीओ", "जीए", "जीओ", "जीजी", "बीबी", "बीवी", "टीके", "एडी", "सीटी", "ओए", "ओके")

    /** "एचएसआर" as "HSR"; null for any other word. [bare]: the word without its nukta. */
    fun of(bare: String): String? = if (bare in WORDS) null else spell(bare)?.takeIf { it.length > 1 }

    private fun spell(rest: String): String? = if (rest.isEmpty()) "" else
        LETTERS.firstNotNullOfOrNull { (hindi, letter) -> if (rest.startsWith(hindi)) spell(rest.substring(hindi.length))?.let { letter + it } else null }

    private val ONE = LETTERS.joinToString("|", "(?:", ")") { it.first }
    private val APART = Regex("(?<![\\u0900-\\u097F])$ONE(?: $ONE)+" +
        "(?= (?:रोड|लेआउट|ले आउट|नगर|मार्ग|सर्कल|कॉलोनी|बैंक|स्ट्रीट|पार्क|मॉल|हॉस्पिटल)(?![\\u0900-\\u097F]))")

    /** Letters written apart before a place word, joined: "एम जी रोड" as "एमजी रोड". A "के" before two more is "of": "ऑफिस के एम जी रोड". */
    fun joined(text: String): String = APART.replace(text) { m ->
        val w = m.value.split(' ')
        if (w.size > 2 && w.first() == "के") "के " + w.drop(1).joinToString("") else w.joinToString("")
    }
}
