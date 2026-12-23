package dev.kuntal.cockpit.voice.core

/** What the planner does with [MegCommand.Cockpit] and [MegCommand.Close]: the cockpit acts, then says what came of it. */
internal object CockpitPlan {
    fun act(cmd: MegCommand.Cockpit, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        if (cmd.act == CockpitAct.KeepArea && !cmd.confirmed) return OfflinePlan.keep(cmd, ctx)     // the size first (backlog 17)
        if (!cmd.act.asksFirst || cmd.confirmed) return Outcome.Done(listOf(Effect.Cockpit(cmd.act)), "")
        // The yes deletes the record she asked about, by its id, not whatever is newest by then (team meg)
        val fill = cmd.act == CockpitAct.DeleteLastFill
        val yes = ctx.lastRecord(fill)?.let { cmd.copy(act = CockpitAct.DeleteRecord(fill, it), confirmed = true) } ?: cmd.copy(confirmed = true)
        return Outcome.Ask(CockpitReplies(ctx.lang).ask(cmd.act), r.hintYesNo(), Question.Confirm(yes, "Delete", "Keep it"))
    }

    /**
     * Whether the driver really said the app's name: whole words of it, spaces aside ("you tube", "hotstar" for Disney+ Hotstar). Opening the
     * wrong app is a nuisance; closing it loses what the driver was looking at, so a piece of a word ("chat" in ChatGPT) is not enough.
     */
    private fun named(label: String, said: String): Boolean {
        val words = label.lowercase().split(NOT_WORD).filter { it.isNotEmpty() }
        val spoken = said.lowercase().removePrefix("google ").filter { it.isLetterOrDigit() }
        return words.indices.any { i -> (i until words.size).any { j -> words.subList(i, j + 1).joinToString("") == spoken } } ||
            words.joinToString("") == said.lowercase().filter { it.isLetterOrDigit() }
    }

    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

    fun close(what: CloseWhat, ctx: PlanContext): Outcome = when (what) {
        CloseWhat.Cockpit -> Outcome.Say(CloseReplies(ctx.lang).cockpitStays())
        is CloseWhat.App -> {
            val app = AppPhrases.find(ctx.apps(), what.name, exact = what.exact)?.takeIf { named(it.label, what.name) }
            // not an app on the unit ("turn off the oven"): the chat may still make sense of it, its claims are checked
            if (app == null) Outcome.Pass(SettingsReplies(ctx.lang).noApp(Planner.titleCase(what.name)))
            else Outcome.Done(listOf(Effect.Close(what, app.pkg, app.label)), "")
        }
        else -> Outcome.Done(listOf(Effect.Close(what)), "")
    }
}
