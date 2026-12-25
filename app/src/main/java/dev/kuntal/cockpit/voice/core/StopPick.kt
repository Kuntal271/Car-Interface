package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import java.text.Normalizer

/**
 * Which stop "remove the coffee stop" means (qa-voice 72, 79 to 89), and the places driven to forgotten by voice (76): planned here,
 * with her words. A stop is named by its place in the row ("the last", "doosra") or by its name: on whole words, Hindi letters and
 * Latin alike ("nandini" finds "नंदिनी मिल्क पार्लर"), a word of its kind counting for the kind ("petrol pump" finds "Indian Oil"),
 * and a name said whole winning over one that only shares a word. None: she names the stops. Several: she asks which, and the answer
 * counts. She always says the name of the stop she took off.
 */
class StopPick(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private val r = Replies(lang)

    fun remove(nav: NavSession, cmd: MegCommand.RemoveStop): Outcome {
        val stops = nav.stops
        val name = cmd.name
        return when {
            stops.isEmpty() -> Outcome.Say(r.noStops())
            cmd.all -> Outcome.Done(listOf(Effect.RemoveStop(true, all = true)), allOff(stops.size), nav = nav.copy(stops = emptyList()))
            cmd.at != null -> if (cmd.at in stops.indices) off(nav, cmd.at) else Outcome.Say(fewer(stops))
            name == null -> off(nav, if (cmd.next) 0 else stops.lastIndex)
            else -> named(nav, name)
        }
    }

    private fun named(nav: NavSession, name: String): Outcome {
        val stops = nav.stops
        val hits = hits(name, stops)
        return when (hits.size) {
            0 -> Outcome.Say(notFound(name, stops))
            1 -> off(nav, hits[0])
            else -> Outcome.Ask(which(hits.map { stops[it] }), r.hintPick(), Question.PickStop(hits.map { it to stops[it] }))
        }
    }

    /** The answer to "Which one?": its place among those asked about, or words of its name. */
    fun answer(q: Question.PickStop, a: MegCommand?, text: String, nav: NavSession?): Outcome? {
        nav ?: return Outcome.Say(r.noTrip())
        val (at, name) = (a as? MegCommand.Pick)?.index?.let { q.stops.getOrNull(it) }
            ?: Answers.choice(q.stops.size, text) { hits(it, q.stops.map { s -> s.second }).singleOrNull() }?.let { q.stops[it] }
            ?: q.stops.filter { (_, name) -> hits(LocalGrammar.normalize(text), listOf(name)).isNotEmpty() }.singleOrNull()
            ?: return null
        // a stop reached while she asked moves the rest up: the one named goes, not the one now in its place
        val i = if (nav.stops.getOrNull(at) == name) at else nav.stops.indexOf(name)
        return if (i >= 0) off(nav, i) else Outcome.Say(t("$name is no longer on the route.", "$name ab route pe nahi hai."))
    }

    private fun off(nav: NavSession, i: Int): Outcome = Outcome.Done(
        listOf(Effect.RemoveStop(i == 0, index = i)),
        t("Okay, ${nav.stops[i]} is off the route.", "Theek hai, ${nav.stops[i]} route se hata diya."),
        nav = nav.copy(stops = nav.stops.filterIndexed { j, _ -> j != i }),
    )

    fun forgetRecents(cmd: MegCommand.ForgetRecents): Outcome = if (cmd.confirmed) {
        Outcome.Done(listOf(Effect.ForgetRecents), t("Done, the places you've driven to are forgotten.", "Ho gaya, purani jagahen bhula di."))
    } else {
        Outcome.Ask(
            t("Forget the places you've driven to? Home and Office stay saved.", "Jin jagahon pe gaye the, unhe bhula doon? Ghar aur Office save rahenge."),
            r.hintYesNo(), Question.Confirm(MegCommand.ForgetRecents(confirmed = true), t("Forget them", "Haan, bhula do"), t("Keep them", "Rehne do")),
        )
    }

    private fun allOff(n: Int) = if (n == 1) t("Okay, the stop is off the route.", "Theek hai, stop hata diya.")
        else t("Okay, all $n stops are off the route.", "Theek hai, saare $n stops hata diye.")
    private fun notFound(name: String, stops: List<String>) = t(
        "There's no stop called \"$name\". The stops are ${stops.joinToString(", ")}.",
        "\"$name\" naam ka koi stop nahi hai. Stops hain: ${stops.joinToString(", ")}.",
    )
    private fun which(names: List<String>) = t("Which one: ${names.joinToString(" or ")}?", "Kaunsa: ${names.joinToString(" ya ")}?")
    private fun fewer(stops: List<String>) = t(
        "There are only ${stops.size} stops: ${stops.joinToString(", ")}.", "Sirf ${stops.size} stops hain: ${stops.joinToString(", ")}.",
    )

    companion object {
        /** Words of a kind of place and the words names of that kind carry. */
        private val KINDS = mapOf(
            "petrol" to listOf("petrol", "fuel", "hp", "indian oil", "iocl", "bharat petroleum", "bpcl", "shell", "reliance", "nayara", "essar", "pump"),
            "pump" to listOf("petrol", "fuel", "hp", "indian oil", "iocl", "bharat petroleum", "bpcl", "shell", "pump"),
            "coffee" to listOf("coffee", "cafe", "starbucks", "ccd", "barista"),
            "cafe" to listOf("coffee", "cafe", "starbucks", "ccd"),
            "atm" to listOf("atm", "bank"),
            "medical" to listOf("medical", "pharmacy", "chemist", "apollo", "medplus"),
            "pharmacy" to listOf("medical", "pharmacy", "chemist", "apollo", "medplus"),
        )
        private val FILLER = WordRule.words("the a an my wala wali waala vala waali stop wahan waha one ka ki ke in at near from wo woh vo")
        private val NON_WORD = Regex("[^a-z0-9]+")

        private val ACCENTS = Regex("\\p{Mn}+")

        /** A stop's name in plain lower-case Latin words: Hindi letters as she reads them out, then "Café" as "cafe". */
        private fun words(name: String): List<String> =
            Normalizer.normalize(HinglishScript.toLatin(name), Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().split(NON_WORD).filter { it.isNotEmpty() }

        /**
         * The stops [said] names. A name said whole wins; else every word said must be a whole word of the name, or of its kind. "Coffee
         * board" is not "Cafe Coffee Day"; "ice" is not "Service Road Dhaba".
         */
        fun hits(said: String, stops: List<String>): List<Int> {
            val want = words(said).filter { it !in FILLER }
            if (want.isEmpty()) return emptyList()
            val exact = stops.indices.filter { words(stops[it]) == want }
            if (exact.isNotEmpty()) return exact
            return stops.indices.filter { i -> fits(want, words(stops[i])) }
        }

        private fun fits(want: List<String>, name: List<String>): Boolean {
            val joined = " ${name.joinToString(" ")} "
            return want.all { w -> w in name || KINDS[w].orEmpty().any { k -> " $k " in joined } }
        }
    }
}
