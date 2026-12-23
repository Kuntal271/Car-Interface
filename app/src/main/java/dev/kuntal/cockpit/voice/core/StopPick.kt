package dev.kuntal.cockpit.voice.core

/**
 * Which stop "remove the coffee stop" means (qa-voice 72), and the places driven to forgotten by voice (76): planned here, with her
 * words. A stop is found by a word of its name or of its kind ("petrol pump" finds "HP Petrol"); when none or several match she says
 * which stops there are and nothing is taken off.
 */
class StopPick(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private val r = Replies(lang)

    fun remove(nav: NavSession, cmd: MegCommand.RemoveStop): Outcome {
        val name = cmd.name
        return when {
            nav.stops.isEmpty() -> Outcome.Say(r.noStops())
            cmd.all -> Outcome.Done(listOf(Effect.RemoveStop(true, all = true)), allOff(nav.stops.size), nav = nav.copy(stops = emptyList()))
            name == null -> nextOrLast(nav, cmd.next)
            else -> named(nav, name)
        }
    }

    private fun named(nav: NavSession, name: String): Outcome {
        val stops = nav.stops
        val i = stops.indices.filter { matches(name, stops[it]) }.singleOrNull() ?: return Outcome.Say(which(name, stops))
        return Outcome.Done(listOf(Effect.RemoveStop(i == 0, index = i)), off(stops[i]), nav = nav.copy(stops = stops.filterIndexed { j, _ -> j != i }))
    }

    private fun nextOrLast(nav: NavSession, next: Boolean): Outcome {
        val left = if (next) nav.stops.drop(1) else nav.stops.dropLast(1)
        return Outcome.Done(listOf(Effect.RemoveStop(next)), r.stopRemoved(), nav = nav.copy(stops = left))
    }

    fun forgetRecents(cmd: MegCommand.ForgetRecents): Outcome = if (cmd.confirmed) {
        Outcome.Done(listOf(Effect.ForgetRecents), t("Done, the places you've driven to are forgotten.", "Ho gaya, purani jagahen bhula di."))
    } else {
        Outcome.Ask(
            t("Forget the places you've driven to? Home and Office stay saved.", "Jin jagahon pe gaye the, unhe bhula doon? Ghar aur Office save rahenge."),
            r.hintYesNo(), Question.Confirm(MegCommand.ForgetRecents(confirmed = true), t("Forget them", "Haan, bhula do"), t("Keep them", "Rehne do")),
        )
    }

    private fun off(stop: String) = t("Okay, $stop is off the route.", "Theek hai, $stop route se hata diya.")
    private fun allOff(n: Int) = if (n == 1) t("Okay, the stop is off the route.", "Theek hai, stop hata diya.")
        else t("Okay, all $n stops are off the route.", "Theek hai, saare $n stops hata diye.")
    private fun which(name: String, stops: List<String>) = t(
        "I'm not sure which stop \"$name\" is. The stops are ${stops.joinToString(", ")}.",
        "\"$name\" kaunsa stop hai, pakka nahi. Stops hain: ${stops.joinToString(", ")}.",
    )

    private companion object {
        /** Words of a kind of place and the words names of that kind carry. */
        val KINDS = mapOf(
            "petrol" to setOf("petrol", "fuel", "hp", "indian oil", "iocl", "bharat", "bpcl", "shell", "reliance", "nayara", "essar", "pump"),
            "pump" to setOf("petrol", "fuel", "hp", "indian oil", "iocl", "bharat", "bpcl", "shell", "pump"),
            "coffee" to setOf("coffee", "cafe", "café", "starbucks", "ccd", "barista", "brew"),
            "cafe" to setOf("coffee", "cafe", "café", "starbucks", "ccd"),
            "atm" to setOf("atm", "bank"),
            "medical" to setOf("medical", "pharmacy", "chemist", "apollo", "medplus"),
            "pharmacy" to setOf("medical", "pharmacy", "chemist", "apollo", "medplus"),
        )
        val FILLER = WordRule.words("the a an my wala wali waala vala stop wahan waha that this one")

        fun matches(said: String, stop: String): Boolean {
            val name = stop.lowercase()
            return said.lowercase().split(' ').filter { it.length > 1 && it !in FILLER }
                .any { w -> (w.length > 2 && w in name) || KINDS[w].orEmpty().any { it in name } }
        }
    }
}
