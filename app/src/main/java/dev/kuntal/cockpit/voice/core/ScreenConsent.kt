package dev.kuntal.cockpit.voice.core

/** Her question before an act that needs a yes, and what the driver's answer allows ([ScreenStepper] carries it out). */
class ScreenConsent(
    private val hands: ScreenHands,
    private val driver: ScreenDriver,
    private val r: ScreenRunState,
    private val appName: (String) -> String,
) {
    /** What came of her question: [Go] with the act on the screen as it is now, [Again] when nothing was done and the brain chooses anew. */
    sealed interface Gate {
        data class Go(val act: ScreenAct, val on: ScreenLook) : Gate
        data class End(val end: ScreenEnd) : Gate
        data object Again : Gate
    }

    /**
     * She asks [q] and waits: yes goes on, no or "later" ends the run with nothing done. A question back or a correction ("send it to
     * Priya") is told to the brain, which may answer or change its choice, and is asked about again; the second in a row ends the run,
     * so passengers talking cannot keep it going.
     */
    private fun confirm(a: ScreenAct, look: ScreenLook, q: String): Gate {
        // One yes covers one act (guard G-02). The only carry-over: a message typed with the send key, then the Send button for the
        // same message, the very next final act. Used once.
        if (r.confirmed.remove(q)) return Gate.Go(a, look)
        r.show(look, q, ScreenCheck.target(a, look), asking = true)
        val said = driver.ask(q, yesNo = true)
        val stop = interrupted()
        return when {
            stop != null -> Gate.End(stop)
            said == null -> Gate.End(r.end(ScreenWhy.NO_ANSWER, detail = q))
            ScreenAnswers.yes(said, q) -> agreed(a, look, q)
            ScreenAnswers.stop(said) -> Gate.End(r.end(ScreenWhy.STOPPED))
            !r.unclear && ScreenAnswers.unclear(said, q) -> {
                r.unclear = true
                r.note("You asked the driver \"$q\"; they said \"$said\". That is not a yes, so nothing was done.")
                Gate.Again
            }
            else -> Gate.End(r.end(ScreenWhy.DECLINED, detail = q))
        }
    }

    /** The yes was to what she asked about: carried out only when the screen still shows exactly that, seconds later. */
    private fun agreed(a: ScreenAct, look: ScreenLook, q: String): Gate {
        val now = hands.look()
        val same = now?.let { again(a, look, it) }?.takeIf { again -> a is ScreenAct.Launch || question(again, now) == q }
        if (now == null || same == null) {
            r.note("The driver said yes, but the screen changed meanwhile: nothing was done.")
            return Gate.Again
        }
        r.unclear = false
        if (a is ScreenAct.Launch) r.apps += a.pkg
        else { r.confirmed.clear(); r.confirmed += listOfNotNull(q.takeIf { a is ScreenAct.Type }) }
        return Gate.Go(same, now)
    }

    /** [a] may go on at once, or after her question. */
    fun of(a: ScreenAct, look: ScreenLook): Gate = question(a, look)?.let { confirm(a, look, it) } ?: Gate.Go(a, look)

    /** What she must ask before [a]; null when it needs no yes. */
    private fun question(a: ScreenAct, look: ScreenLook): String? = when {
        FinalActs.isFinal(a, look) -> FinalActs.question(a, look, r.typed.lastOrNull(), r.lang)
        a is ScreenAct.Launch -> ScreenStray.app(a.pkg, r, appName)
        a is ScreenAct.Type -> ScreenStray.address(a, look, r)
        else -> null
    }

    /** The driver's own hand while she waited for an answer: her Stop button, or a touch of the app. */
    fun interrupted(): ScreenEnd? = when {
        ScreenRuns.takeStop() -> r.end(ScreenWhy.STOPPED)
        hands.touchedByDriver() -> r.end(ScreenWhy.TOUCHED)
        else -> null
    }

    /**
     * [a], chosen from [then], on the screen as it is [now]: the same app, the same person in a chat, and the same thing in the same
     * place (its number may differ). Null when any of them changed. An app to open is on no screen.
     */
    private fun again(a: ScreenAct, then: ScreenLook, now: ScreenLook): ScreenAct? {
        if (a is ScreenAct.Launch) return a
        if (now.pkg != then.pkg || FinalActs.recipient(now) != FinalActs.recipient(then)) return null
        val n = (if (a is ScreenAct.Type) then.item(a.id) else ScreenGate.target(a, then))?.let { twin(it, now) }
        return when (a) {
            is ScreenAct.Tap -> n?.let { ScreenAct.Tap(it.id) }
            is ScreenAct.LongPress -> n?.let { ScreenAct.LongPress(it.id) }
            is ScreenAct.Type -> n?.let { a.copy(id = it.id) }
            else -> a.takeIf { ScreenGate.target(a, now)?.id == n?.id }
        }
    }

    /** [t] on the screen as it is now: the same kind of thing, with the same words, in the same place. */
    private fun twin(t: ScreenItem, now: ScreenLook): ScreenItem? = now.items.firstOrNull { it.kind == t.kind && it.label == t.label && it.box == t.box }
}
