package dev.kuntal.cockpit.voice.core

/**
 * Hindi figures at the pump as the English words [NumberWords] reads: "paintis sau" is "thirty five hundred", "saadhe teen hazaar"
 * "three thousand five hundred", "dhai hazaar" "two thousand five hundred". A figure that was not known was left out of the sum, and
 * a fill-up of 1,500 rupees ("pandrah sau") was logged as 15.
 */
internal object HindiFigures {
    private const val TEN = 10
    private const val TWENTY = 20
    /** "Saadhe teen hazaar": the part, the figure and the scale. */
    private const val PART_WORDS = 3
    private val UNITS = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
        "eighteen nineteen").split(' ')
    private val TENS = "- - twenty thirty forty fifty sixty seventy eighty ninety".split(' ')

    /** From 1 to 99 in order, as recognisers write them in Latin letters; other spellings of one figure after a slash. */
    private val NAMES: Map<String, Int> = """
        ek do teen char/chaar paanch/panch chhe/chhah saat aath nau das
        gyarah/gyaarah barah/baarah terah chaudah/chauda pandrah/pandra solah satrah/satra atharah/athra unnis/unnees bees/bis
        ikkis/ikkees bais/baais teis/teyis chaubis/chaubees pachees/pachis/pachchis chhabbis/chabbis sattais/satais atthais/athais untis/unattis tees/tis
        ikattis/iktis battis/batis taintis/tentis chauntis/chautis paintis/paintees chhattis/chattis saintis/sentis adtis/artis untalis/unchalis chalis/chaalis
        iktalis/ikatalis bayalis/byalis taintalis/tentalis chavalis/chawalis paintalis/paintaalis chhiyalis/chiyalis saintalis/sentalis adtalis/artalis unchas/unanchas pachas/pachaas
        ikyavan/ikyawan bavan/bawan tirpan/tirepan chauvan/chauwan pachpan chhappan/chappan sattavan/sattawan atthavan/atthawan unsath saath/sath
        iksath basath tirsath/tiresath chausath painsath chhiyasath/chiyasath sadsath/sarsath adsath/arsath unhattar sattar
        ikhattar bahattar tihattar chauhattar pachhattar/pachattar chhihattar/chihattar satattar/satahattar athattar/athahattar unasi/unnasi assi
        ikyasi bayasi/byasi tirasi chaurasi pachasi/pachaasi chhiyasi/chiyasi sattasi/satasi atthasi/athasi navasi nabbe/nabbey
        ikyanve/ikyanave bayanve/banve tiranve chauranve pachanve/panchanve chhiyanve/chiyanve sattanve/santanve atthanve/anthanve ninyanve/ninyanave
    """.trim().split(Regex("\\s+")).flatMapIndexed { i, names -> names.split('/').map { it to i + 1 } }.toMap()

    private val SCALES = mapOf("sau" to "hundred", "hundred" to "hundred", "hazaar" to "thousand", "hazar" to "thousand", "thousand" to "thousand")

    /** Words that are everyday ones too ("dalwa do", "ek"): figures only right before what they count. */
    private val EVERYDAY = setOf("ek", "do", "saath", "sath", "tis", "bis")

    /** "Dedh hazaar", "dhai sau": one and a half, two and a half of a scale. */
    private val HALVES = mapOf("dedh" to 1, "dhai" to 2, "dhaai" to 2, "adhai" to 2)
    private val HALF = setOf("saadhe", "sadhe", "saade")
    private val PARTS = mapOf(
        "half" to mapOf("hundred" to "fifty", "thousand" to "five hundred"),
        "quarter" to mapOf("hundred" to "twenty five", "thousand" to "two hundred fifty"),
        "less" to mapOf("hundred" to "seventy five", "thousand" to "seven hundred fifty"),
    )

    /** [w] with every Hindi figure in English words; [counted]: the units a small everyday word may stand before ("do litre"). */
    fun english(w: List<String>, counted: Set<String>): List<String> {
        val out = ArrayList<String>(w.size)
        var i = 0
        while (i < w.size) {
            val parts = parts(w, i)
            if (parts != null) { out += parts.first; i += parts.second } else { out += plain(w, i, counted); i++ }
        }
        return out
    }

    private fun plain(w: List<String>, i: Int, counted: Set<String>): List<String> {
        val next = w.getOrNull(i + 1)
        val known = NAMES[w[i]]?.takeIf { w[i] !in EVERYDAY || next in SCALES || next in counted }
        return known?.let(::words) ?: listOf(SCALES[w[i]] ?: w[i])
    }

    /** A half or a quarter of a scale from [i], in words, and how many words it took; null when there is none. */
    private fun parts(w: List<String>, i: Int): Pair<List<String>, Int>? {
        HALVES[w[i]]?.let { n -> return SCALES[w.getOrNull(i + 1)]?.let { said(n, it, "half") to 2 } }
        val part = when (w[i]) { in HALF -> "half"; "sava", "sawa" -> "quarter"; "paune", "pone" -> "less"; else -> return null }
        val n = w.getOrNull(i + 1)?.let { NAMES[it] ?: it.toIntOrNull() }?.takeIf { it in 1 until UNITS.size } ?: return null
        val scale = SCALES[w.getOrNull(i + 2)]
        return when {
            scale != null -> said(if (part == "less") n - 1 else n, scale, part) to PART_WORDS
            part == "half" -> words(n) + listOf("point", "five") to 2          // "saadhe tees litre"
            else -> null
        }
    }

    private fun said(n: Int, scale: String, part: String): List<String> =
        (if (n == 0) emptyList() else words(n) + scale) + PARTS.getValue(part).getValue(scale).split(' ')

    private fun words(n: Int): List<String> =
        if (n < TWENTY) listOf(UNITS[n]) else listOf(TENS[n / TEN]) + (if (n % TEN == 0) emptyList() else listOf(UNITS[n % TEN]))
}
