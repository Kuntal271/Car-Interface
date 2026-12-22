package dev.kuntal.cockpit.voice.core

/** What the planner does with [MegCommand.Cockpit] and [MegCommand.Close]: the cockpit acts, then says what came of it. */
internal object CockpitPlan {
    fun act(cmd: MegCommand.Cockpit, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        if (!cmd.act.asksFirst || cmd.confirmed) return Outcome.Done(listOf(Effect.Cockpit(cmd.act)), "")
        return Outcome.Ask(CockpitReplies(ctx.lang).ask(cmd.act), r.hintYesNo(), Question.Confirm(cmd.copy(confirmed = true), "Delete", "Keep it"))
    }

    fun close(what: CloseWhat, ctx: PlanContext): Outcome = when (what) {
        CloseWhat.Cockpit -> Outcome.Say(CloseReplies(ctx.lang).cockpitStays())
        is CloseWhat.App -> {
            val app = AppPhrases.find(ctx.apps(), what.name, exact = what.exact)
            // not an app on the unit ("turn off the oven"): the chat may still make sense of it, its claims are checked
            if (app == null) Outcome.Pass(SettingsReplies(ctx.lang).noApp(Planner.titleCase(what.name)))
            else Outcome.Done(listOf(Effect.Close(what, app.pkg, app.label)), "")
        }
        else -> Outcome.Done(listOf(Effect.Close(what)), "")
    }
}
