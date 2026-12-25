package dev.kuntal.cockpit.voice.core

/** The parts of [Planner] for notes ("remember ..."), messages ("tell Mom ...") and several commands in one breath. */
internal object Compound {
    fun recall(cmd: MegCommand.Recall, ctx: PlanContext, r: Replies): Outcome {
        val m = MemoryReplies(ctx.lang)
        val memos = ctx.memos()
        val q = cmd.query ?: return Outcome.Say(m.list(Memory.find(memos, null)))
        val best = Memory.find(memos, q).firstOrNull()
        return when {
            best != null -> Outcome.Say(m.recall(best, ctx.nowMs()))
            // "What's the weather", "what's the capital of France": no note, so not a note question at all. The chat answers.
            cmd.loose -> Outcome.Pass(r.offlineOnly())
            else -> Outcome.Say(m.nothingAbout(q))
        }
    }

    fun forget(cmd: MegCommand.Forget, ctx: PlanContext): Outcome {
        val m = MemoryReplies(ctx.lang)
        val memos = ctx.memos()
        if (cmd.all) {
            // the spot the car was left at is kept beside the notes: "everything" is that too (night M45)
            val spot = ForgetParked.takeIf { ctx.parked() != null }
            return Outcome.Done(listOfNotNull(Effect.Forget(memos.map { it.id }.toSet()), spot), m.forgotAll(memos.size, parked = spot != null))
        }
        val gone = (if (cmd.query == null) Memory.find(memos, null) else Memory.find(memos, cmd.query)).firstOrNull()
            ?: return Outcome.Say(m.nothingToForget(cmd.query))
        // a note cannot be brought back: one that has only some of the words asked for goes on a yes
        if (cmd.query != null && Memory.unsure(gone, cmd.query)) {
            val yes = if (ctx.lang == Lang.En) "Forget it" else "Haan, bhool jao"
            val no = if (ctx.lang == Lang.En) "Keep it" else "Rehne do"
            return Outcome.Ask(m.forgot(gone, ask = true), Replies(ctx.lang).hintYesNo(), Question.Confirm(MegCommand.Forget(gone.text), yes, no))
        }
        return Outcome.Done(listOf(Effect.Forget(setOf(gone.id))), m.forgot(gone))
    }

    /** "Tell Mom we'll be late": the contact from the phone book, then the message opened ready to send (one tap). */
    fun message(said: MegCommand, ctx: PlanContext, r: Replies): Outcome {
        if (said is MessageTo) return text(said.contact, said.body, ctx, said.whatsApp)
        val whatsApp = said is WhatsAppSay
        val cmd = (said as? WhatsAppSay)?.message ?: said as MegCommand.Message
        if (!ctx.contactsAllowed) return Outcome.Say(r.noContactsAccess())
        val (found, body) = MessageText.of(cmd, ctx.contacts())
        val name = (cmd.name ?: cmd.text).removePrefix("the ").let { if (cmd.name != null) it else it.substringBefore(' ') }
        return when {
            found.isEmpty() -> Outcome.Say(r.noContact(Planner.titleCase(name)))
            found.size > 1 -> CallPlan.which(Question.PickContact(found, message = body, whatsApp = whatsApp), name, r)
            else -> text(found[0], body, ctx, whatsApp)
        }
    }

    /** The message to [c], ready to send. "Text mom" says no words yet: she asks what to write, and the answer is the message. */
    fun text(c: Contact, body: String, ctx: PlanContext, whatsApp: Boolean = false): Outcome {
        if (whatsApp) return WhatsAppPlan.text(c, body, ctx)
        val r = Replies(ctx.lang)
        if (body.isBlank()) return Outcome.Ask(r.whatMessageTo(c.name), r.hintMessage(), Question.WriteMessage(c))
        val n = c.numbers.firstOrNull { it.type == NumberType.Mobile } ?: c.numbers[0]
        return Outcome.Done(listOf(Effect.Message(n.number, body)), r.messageReady(c.name, body))
    }

    /**
     * Several commands in one breath, in order: their effects and replies are joined. A question on the way ("which Rahul?") is asked
     * with what came before already done, and what comes after carried out once it is answered. "Call Mom and tell her ..." sends
     * the message to Mom.
     */
    fun multi(parts: List<MegCommand>, ctx: PlanContext): Outcome {
        val effects = mutableListOf<Effect>()
        val says = mutableListOf<String>()
        var nav = ctx.nav
        var navChanged = false
        var lastName: String? = null
        parts.forEachIndexed { i, raw ->
            val cmd = withName(raw, lastName)
            lastName = nameIn(cmd) ?: lastName
            when (val o = Planner.plan(cmd, ctx.copy(nav = nav))) {
                is Outcome.Done -> {
                    effects += o.effects
                    if (o.says.isNotBlank()) says += o.says
                    if (o.clearNav) { nav = null; navChanged = true }
                    o.nav?.let { nav = it; navChanged = true }
                }
                is Outcome.Say -> says += o.says
                is Outcome.Pass -> says += o.fallback
                is Outcome.Ask -> return o.copy(
                    says = (says + o.says).joinToString(" "), before = effects + o.before, after = o.after + parts.drop(i + 1).map { withName(it, lastName) },
                    nav = if (navChanged) nav else o.nav,
                )
                Outcome.Close -> Unit
            }
        }
        return Outcome.Done(effects, says.joinToString(" "), nav = if (navChanged) nav else null, clearNav = navChanged && nav == null)
    }

    /**
     * What an answered question leads to, followed by the rest of the request it was part of. [answered]: the question and what was
     * said to it, so that "no" to one part leaves the others ("cancel" drops them all) and the Rahul chosen is the one written to.
     */
    fun then(first: Outcome, after: List<MegCommand>, ctx: PlanContext, answered: Answered? = null): Outcome {
        val left = answered?.settled(first, after, ctx) ?: after
        return when {
            left.isEmpty() -> first
            // Asked again, or asked the next thing ("mobile or office?"): the rest of the request waits with the new question.
            first is Outcome.Ask -> first.copy(after = first.after + left)
            first is Outcome.Done -> joined(first, left, ctx)
            first is Outcome.Say && answered != null && !answered.calledOff ->
                answered.refused(left, ctx).let { if (it.isEmpty()) first else joined(Outcome.Done(emptyList(), first.says), it, ctx) }
            else -> first
        }
    }

    private fun joined(first: Outcome.Done, after: List<MegCommand>, ctx: PlanContext): Outcome {
        val rest = multi(after, ctx.copy(nav = first.nav ?: ctx.nav))
        return when (rest) {
            is Outcome.Done -> Outcome.Done(
                first.effects + rest.effects, listOf(first.says, rest.says).filter { it.isNotBlank() }.joinToString(" "),
                nav = rest.nav ?: first.nav, clearNav = rest.clearNav,
            )
            is Outcome.Ask -> rest.copy(
                says = listOf(first.says, rest.says).filter { it.isNotBlank() }.joinToString(" "), before = first.effects + rest.before,
                nav = rest.nav ?: first.nav,
            )
            else -> first
        }
    }

    private fun nameIn(c: MegCommand): String? = when (c) {
        is MegCommand.Call -> c.name
        is MegCommand.Message -> c.name ?: c.text.substringBefore(' ')
        is WhatsAppSay -> nameIn(c.message)
        is MessageTo -> c.contact.name
        else -> null
    }

    /** "her", "him", "them", "unhe" in a later part mean the person named in an earlier one. */
    private fun withName(c: MegCommand, name: String?): MegCommand {
        if (c is WhatsAppSay) return WhatsAppSay(withName(c.message, name) as MegCommand.Message)
        if (name == null || c !is MegCommand.Message) return c
        val first = c.name ?: c.text.substringBefore(' ')
        if (first !in PRONOUNS) return c
        return if (c.name != null) c.copy(name = name) else c.copy(text = name + " " + c.text.substringAfter(' ', ""))
    }

    private val PRONOUNS = setOf("her", "him", "them", "unhe", "unko", "usko", "use")
}
