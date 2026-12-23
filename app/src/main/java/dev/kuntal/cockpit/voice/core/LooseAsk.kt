package dev.kuntal.cockpit.voice.core

/**
 * A LOOSE command ([MegCommand.Loose]) without the chat: one short question, and [Outcome.Done] only on a yes. The question names
 * what would be done ("Navigate to Goa?", "Take KFC off the route?"). What she would only say anyway (no trip running, nobody by
 * that name) or ask anyway (forget recent places) is left as planned; anything else she is not sure of goes to the chat's fallback.
 */
class LooseAsk(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private val r = Replies(lang)

    fun plan(guess: MegCommand, planned: Outcome, before: List<String>): Outcome = when (planned) {
        is Outcome.Done -> question(guess, planned, before)
            ?.let { q -> Outcome.Ask(q, r.hintYesNo(), Question.Confirm(guess, t("Yes", "Haan"), t("No", "Nahi"))) }
            ?: Outcome.Pass(r.notSure())
        is Outcome.Ask -> planned
        else -> Outcome.Pass(r.notSure())
    }

    private fun question(guess: MegCommand, planned: Outcome.Done, before: List<String>): String? = when (guess) {
        is MegCommand.Navigate -> named(guess.query).let { t("Navigate to $it?", "$it chalein?") }
        is MegCommand.AddStop -> t("Add a stop for ${guess.query}?", "Raste mein ${guess.query} ka stop jod doon?")
        is MegCommand.FindNearby -> t("Look for ${guess.query} nearby?", "Paas mein ${guess.query} dhoondhoon?")
        is MegCommand.RemoveStop -> stopTaken(guess, before - planned.nav?.stops.orEmpty().toSet())
        MegCommand.StopNavigation -> t("End the navigation?", "Navigation band kar doon?")
        is MegCommand.Call -> named(guess.name).let { t("Call $it?", "$it ko call karoon?") }
        is MegCommand.Message -> message(named(guess.name.orEmpty()), planned)
        is MegCommand.Cockpit -> cockpit(guess.act)
        is MegCommand.Media -> t("Next song?", "Agla gaana?")
        else -> null
    }

    /** Read back as it will be sent ("I'm ten minutes out"), not as it was heard. */
    private fun message(to: String, planned: Outcome.Done): String? = planned.effects.filterIsInstance<Effect.Message>().firstOrNull()?.body
        ?.let { t("Send $to a message: \"$it\"?", "$to ko message bhejoon: \"$it\"?") }

    /** A place or a person as she says it: "majestic" is "Majestic". */
    private fun named(s: String) = s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private fun stopTaken(guess: MegCommand.RemoveStop, gone: List<String>): String? = when {
        guess.all -> t("Take all the stops off the route?", "Saare stops hata doon?")
        gone.size == 1 -> t("Take ${gone[0]} off the route?", "${gone[0]} route se hata doon?")
        else -> null
    }

    private fun cockpit(act: CockpitAct): String? = when (act) {
        CockpitAct.KeepArea -> t("Save this map area for when there's no signal?", "Is area ka map offline save kar doon?")
        is CockpitAct.Traffic ->
            if (act.on) t("Show the traffic on the map?", "Map pe traffic dikhaoon?") else t("Hide the traffic on the map?", "Map se traffic hata doon?")
        else -> null
    }
}
