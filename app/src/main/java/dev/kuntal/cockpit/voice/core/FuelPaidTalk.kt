package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.FuelPrice
import java.util.Locale

/** "2000 ka petrol", "tank full karwaya, 1800 lage": a fill-up bought by [rupees], its litres not said. */
data class FuelPaid(val rupees: Int, val odoKm: Int? = null) : MegCommand

/** An entry for the driver's own logs: their phrases read words anywhere in a sentence. */
internal val MegCommand?.logs: Boolean
    get() = this is MegCommand.LogFuel || this is FuelPaid || this is MegCommand.MarkServiced || this is MarkServicedOn

/** The words around a fill said in rupees ([CarPhrases]). */
internal object PaidWords {
    /** Less buys no litre: "20 ka petrol" is a mishearing, or litres. */
    const val LEAST = 50
    /** It was done, not wished for: "dalwaya", never "daal do" or "dalwana hai". */
    val DONE = setOf(
        "filled", "refuelled", "refueled", "fuelled", "fueled", "tanked", "topped", "put", "paid", "bought", "got", "logged", "log",
        "bhara", "bharaya", "bharwaya", "bharwaaya", "dala", "daala", "dalwaya", "dalwaaya", "dalaya", "karwaya", "karaya", "liya", "lage",
    )
    /** All there may be beside the number when no word says it was done: "2000 ka petrol". */
    val BARE = setOf("petrol", "diesel", "fuel", "ka", "rupees", "rupee", "rs", "rupaye", "rupay", "of", "worth", "for", "full", "tank")
    /** A question, a price, a total, a plan, or somebody else's car. */
    val NOT = setOf(
        "how", "much", "many", "what", "kitna", "kitne", "kitni", "kya", "if", "will", "should", "can", "price", "rate", "cost", "costs", "month", "mahine",
        "mahina", "week", "hafte", "year", "saal", "total", "every", "har", "ne", "he", "she", "they", "his", "her", "their", "days", "din", "hours",
    )

    /** Whether [w] tells of a fill that was bought; [number]: a word that is a figure. */
    fun bought(w: List<String>, number: (String) -> Boolean): Boolean =
        w.none { it in NOT } && (w.any { it in DONE } || w.all { it in BARE || number(it) })
}

/** What she says and does about a fill in rupees: the litres from the last price, by the fuel form's own sum ([FuelPrice]). */
class FuelPaidReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private fun n(v: Int) = String.format(Locale.US, "%,d", v)
    private fun n(v: Double) = if (v == Math.rint(v)) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

    /** Any fill-up: with its litres ([FuelReplies]), or in rupees. */
    fun log(cmd: MegCommand, ctx: PlanContext): Outcome =
        if (cmd is FuelPaid) plan(cmd, ctx) else FuelReplies(lang).plan(cmd as MegCommand.LogFuel, ctx)

    fun plan(cmd: FuelPaid, ctx: PlanContext): Outcome {
        // the demo's invented fills have a price too: never the driver's
        val price = ctx.fuel()?.takeUnless { it.demo }?.perLitre
        val litres = price?.let { FuelPrice.litres(cmd.rupees, it, TANK) }
        if (price == null || litres == null) return Outcome.Ask(
            t("How many litres was that, for ${n(cmd.rupees)} rupees?", "${n(cmd.rupees)} rupaye mein kitne litre aaya?"),
            t("Say it like “19 litres”", "Aise boliye: “19 litre”"), Question.FuelLitres(cmd),
        )
        val logged = FuelReplies(lang).plan(MegCommand.LogFuel(litres, cmd.rupees, cmd.odoKm), ctx)
        return if (logged is Outcome.Done) logged.copy(says = readBack(cmd.rupees, litres, price)) else logged
    }

    private fun readBack(rupees: Int, litres: Double, price: Double) = t(
        "Logged ${n(rupees)} rupees, about ${n(litres)} litres at ${n(price)} a litre. If that's wrong, say undo.",
        "${n(rupees)} rupaye log kiye, ${n(price)} ke bhaav se lagbhag ${n(litres)} litre. Galat ho toh undo boliye.",
    )

    /** The answer to "How many litres?": a figure a tank can take. A price ("105") or the rupees again are not taken for litres. */
    fun answer(q: Question.FuelLitres, text: String, ctx: PlanContext): Outcome {
        val s = LocalGrammar.normalize(text)
        val fill = CarPhrases.fill("filled $s") ?: CarPhrases.fill("filled $s litres")
        val litres = fill?.litres?.takeIf { it <= TANK } ?: return plan(q.paid, ctx.copy(fuel = { null }))
        return FuelReplies(lang).plan(MegCommand.LogFuel(litres, q.paid.rupees, q.paid.odoKm), ctx)
    }

    private companion object { const val TANK = 80.0 }        // no small car's tank takes more: such a figure is money, not litres
}

/** "Nahi, galat", "undo that", soon after a fill-up was logged: it goes again. */
object UndoPhrases {
    private val SAID = setOf(
        "undo", "undo it", "undo that", "undo this", "undo karo", "undo kar do", "please undo", "no undo", "no undo that", "nahi undo karo",
        "galat", "galat hai", "nahi galat", "nahi galat hai", "yeh galat hai", "ye galat hai", "woh galat hai", "nahi nahi galat", "galat log kiya",
        "wrong", "that s wrong", "no wrong", "no that s wrong", "that is wrong", "isko hata do", "use hata do", "remove that", "delete that",
        "अंडू", "गलत", "नहीं गलत",
    )
    fun said(text: String): Boolean = LocalGrammar.normalize(text) in SAID
}
