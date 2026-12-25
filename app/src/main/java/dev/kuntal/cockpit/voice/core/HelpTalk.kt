package dev.kuntal.cockpit.voice.core

/*
 * "What can you do?" with no connection (night M34): three things to say, picked for the moment and this build, each one a phrase the
 * grammar takes. They stand as cards, so a touch does them too.
 */

/** [alone]: only "help" was said, which may be a call for it: she says how to reach the emergency number as well. */
data class HelpAsked(val alone: Boolean) : HelpAsk

/** Any call for help: what to say to her ([HelpAsked]), or something wrong on the road ([RoadHelpAsked]). */
sealed interface HelpAsk : MegCommand

object HelpPhrases {
    /** Whole sentences only: "help, call an ambulance" is a call. */
    fun parse(s: String): MegCommand? = when (s) {
        in ALONE -> HelpAsked(alone = true)
        in ASKS -> HelpAsked(alone = false)
        else -> RoadHelpPhrases.parse(s)
    }

    private val ALONE = setOf("help", "help me", "madad", "madad karo", "meri madad karo", "मदद", "मदद करो")
    private val ASKS = setOf(
        "what can you do", "what all can you do", "what can i say", "what can i ask", "what can i ask you", "what do you do", "what are the commands",
        "what are your commands", "what commands do you know", "which commands do you know", "list commands", "show commands", "commands",
        "how do i use you", "how can you help", "how can you help me", "what else can you do", "kya kya kar sakti ho", "kya kar sakti ho",
        "tum kya kar sakti ho", "tum kya kya kar sakti ho", "aap kya kar sakti hain", "aap kya kya kar sakti hain", "aap kya kar sakti ho",
        "kya kya kar sakte ho", "main kya bol sakta hoon", "main kya bol sakti hoon", "kya bolna hai", "kya kya bol sakte hain",
    )
}

object HelpPlan {
    fun any(cmd: HelpAsk, ctx: PlanContext): Outcome = when (cmd) {
        is HelpAsked -> plan(cmd, ctx)
        is RoadHelpAsked -> RoadHelpPlan.plan(cmd, ctx)
    }

    fun plan(cmd: HelpAsked, ctx: PlanContext): Outcome {
        val q = Question.Try(phrases(ctx))
        val (a, b, c) = q.phrases
        val en = ctx.lang == Lang.En
        val first = if (!cmd.alone) "" else if (en) "In an emergency, say: call 112. " else "Emergency mein boliye: call 112. "
        val says = if (en) "Try: $a, $b, or $c." else "Aise boliye: $a, $b, ya $c."
        return Outcome.Ask(first + says, if (en) "Say one, or tap it" else "Boliye, ya tap kijiye", q)
    }

    /** Her card touched or named, or any other command; what is neither is the chat's. */
    fun answer(q: Question.Try, a: MegCommand?, text: String, ctx: PlanContext): Outcome {
        val said = (a as? MegCommand.Pick)?.index?.let { q.phrases.getOrNull(it) } ?: text
        val p = LocalGrammar.parse(said) ?: return Outcome.Pass(Replies(ctx.lang).notSure())
        return Planner.plan(p.command, ctx.copy(lang = if (a is MegCommand.Pick) ctx.lang else p.lang))
    }

    /** The road, the music, the car: one each, as they stand now. */
    fun phrases(ctx: PlanContext): List<String> {
        val en = ctx.lang == Lang.En
        fun t(e: String, h: String) = if (en) e else h
        val song = ctx.playing()?.let { it.status == PlayerStatus.Known && it.hasTrack } == true
        return listOf(
            if (ctx.nav != null) t("add a petrol pump on the way", "raste mein petrol pump") else t("find a petrol pump", "petrol pump dhundo"),
            if (song) t("play more like this", "aise hi gaane bajao") else t("play old Hindi songs", "purane gaane bajao"),
            if (ctx.carData) t("check the car", "gaadi check karo") else t("where did I park", "gaadi kahan park ki"),
        )
    }
}
