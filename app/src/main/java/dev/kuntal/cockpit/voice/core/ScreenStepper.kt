package dev.kuntal.cockpit.voice.core

/**
 * What [ScreenLoop] does with one choice of the step brain: an act through the confirmation gate, a picture, a question for the
 * driver, a "done" checked against the screen ([ScreenCheck.contradicts]), or giving up. Null: the run goes on; else how it ended.
 */
class ScreenStepper(
    private val hands: ScreenHands,
    private val driver: ScreenDriver,
    private val r: ScreenRunState,
    private val prefs: () -> ScreenPrefs,
    private val apps: (String) -> String?,
    private val appName: (String) -> String,
) {
    private val consent = ScreenConsent(hands, driver, r, appName)

    fun choose(c: StepChoice, look: ScreenLook): ScreenEnd? = when (c) {
        is StepChoice.Act -> act(c, look)
        StepChoice.Picture -> {
            if (look.secure) r.note("No picture: ${look.app} does not allow screenshots. Work from the text.") else r.wantPicture = true
            null
        }
        is StepChoice.Done -> done(c, look)
        is StepChoice.Ask -> ask(c.question, look)
        is StepChoice.GiveUp -> r.end(ScreenWhy.GAVE_UP, detail = c.reason)
    }

    /** "Done" is taken only when the screen does not show otherwise; once doubted and said again, she says it is not done. */
    private fun done(c: StepChoice.Done, look: ScreenLook): ScreenEnd? {
        val against = ScreenCheck.contradicts(r.goal, look, r.acted, r.typed)
        return when {
            against == null -> r.end(if (ScreenCheck.isQuestion(r.goal)) ScreenWhy.ANSWERED else ScreenWhy.DONE, answer = c.answer)
            r.doubted -> r.end(ScreenWhy.NOT_DONE, detail = against, answer = c.answer)
            else -> { r.doubted = true; r.note("You said done, but the screen shows otherwise: $against Carry on, or give up."); null }
        }
    }

    private fun ask(question: String, look: ScreenLook): ScreenEnd? {
        r.show(look, question, asking = true)
        val a = driver.ask(question, yesNo = false)
        val stop = consent.interrupted()
        if (stop != null) return stop
        if (a == null) return r.end(ScreenWhy.NO_ANSWER, detail = question)
        if (ScreenAnswers.stop(a)) return r.end(ScreenWhy.STOPPED)
        r.note("You asked the driver \"$question\"; they said \"$a\".")
        return null
    }

    private fun act(c: StepChoice.Act, look: ScreenLook): ScreenEnd? {
        val a = resolved(c.act)
        if (a == null) { r.note("No installed app matches ${(c.act as? ScreenAct.Launch)?.pkg}."); return null }
        val stop = stopper(a, look)
        if (stop != null || missing(a, look)) return stop
        r.show(look, c.doing.ifBlank { ScreenCheck.did(a, look, appName) }, ScreenCheck.target(a, look))
        val gate = consent.of(a, look)
        r.actedSince = true
        return when (gate) {
            is ScreenConsent.Gate.Go -> carried(gate.act, gate.on, hands.act(gate.act, gate.on))
            is ScreenConsent.Gate.End -> gate.end
            ScreenConsent.Gate.Again -> null
        }
    }

    /** What ends the run before [a] reaches the hands: an app on the blocked list, or typing into a password field. */
    private fun stopper(a: ScreenAct, look: ScreenLook): ScreenEnd? = when {
        a is ScreenAct.Launch && a.pkg in prefs().blocked -> r.end(ScreenWhy.BLOCKED).copy(app = appName(a.pkg))
        a is ScreenAct.Type && look.item(a.id)?.hidden == true -> r.end(ScreenWhy.PASSWORD)
        else -> null
    }

    /** [a] names an item this look does not have: the brain is told, and nothing is done. */
    private fun missing(a: ScreenAct, look: ScreenLook): Boolean {
        val id = idOf(a) ?: return false
        if (look.item(id) != null) return false
        r.actedSince = true
        r.note("There is no item [$id] on this screen.")
        return true
    }

    /** What [ScreenHands.act] answered: done (noted, then the screen settles), a stop, or a miss the brain is told about. */
    private fun carried(a: ScreenAct, look: ScreenLook, fail: ActFail?): ScreenEnd? {
        val what = ScreenCheck.did(a, look, appName)
        return when (fail) {
            null -> {
                r.acted = true; r.did += what
                if (FinalActs.isFinal(a, look)) r.finals += what
                r.apps += (a as? ScreenAct.Launch)?.pkg ?: look.pkg
                if (a is ScreenAct.Type) r.typed += a.text
                r.note("$what: done.")
                hands.settle()
                null
            }
            ActFail.OFF -> r.end(ScreenWhy.OFF)
            ActFail.BLOCKED_APP -> r.end(ScreenWhy.BLOCKED)
            ActFail.HIDDEN_ITEM -> r.end(ScreenWhy.PASSWORD)
            ActFail.NO_SUCH_ITEM -> { r.note("$what: failed, the item is no longer on screen."); null }
            ActFail.REFUSED -> { r.note("$what: failed, the app did not take it."); null }
        }
    }

    /** A Launch by app name becomes one by package; null when no app matches. */
    private fun resolved(a: ScreenAct): ScreenAct? = if (a is ScreenAct.Launch) apps(a.pkg)?.let { ScreenAct.Launch(it) } else a

    private fun idOf(a: ScreenAct): Int? = when (a) {
        is ScreenAct.Tap -> a.id
        is ScreenAct.LongPress -> a.id
        is ScreenAct.Type -> a.id
        is ScreenAct.Scroll -> a.id
        else -> null
    }
}

/** The driver's answer to one of her screen questions. */
object ScreenAnswers {
    private val YES_WORDS = setOf(
        "yes", "yeah", "yep", "yup", "ok", "okay", "sure", "haan", "han", "ha", "haa", "hanji", "haanji", "ji", "theek", "thik", "send",
        "bhejo", "bhej", "go", "confirm", "do", "kar", "karo", "correct", "right", "absolutely", "please", "हाँ", "हां", "भेजो",
    )
    private val NO_WORDS = setOf("no", "nope", "nah", "nahi", "nahin", "mat", "don't", "dont", "not", "na", "cancel", "नहीं", "मत")
    private val STOP_WORDS = Regex("^(?:meg )?(?:stop|ruko|ruk jao|bas|bas karo|band karo|cancel|रुको|बस)(?: it| now| meg| karo)?$")

    /**
     * A yes to [question] and nothing else: "haan bhej do", "yes send it", "okay". Any no word wins ("no don't send"), and so do a stop, a
     * question back ("ok how much is it") and anything her question did not say ("send it to Priya").
     */
    fun yes(said: String, question: String = ""): Boolean {
        val words = words(said)
        if (ScreenYes.notYes(words, NO_WORDS) || stop(said) || !ScreenYes.onlyYes(words, YES_WORDS, question)) return false
        val a = LocalGrammar.parseAnswer(said)
        return a == MegCommand.Yes || (a as? MegCommand.Pick)?.index == 0 || words.first() in YES_WORDS
    }

    /** The words of [said] without the "na" that only softens the end ("haan bhej do na"); "na" and "na na" stay a no. */
    private fun words(said: String): List<String> = ScreenYes.split(said).let { if (it.size > 1 && it.last() == "na") it.dropLast(1) else it }

    /** Neither yes, no, "later" nor stop: a question back, or a correction. */
    fun unclear(said: String, question: String): Boolean {
        val words = words(said)
        return words.isNotEmpty() && !ScreenYes.notYes(words, NO_WORDS) && !stop(said) && !yes(said, question)
    }

    /** "Meg stop", "stop", "ruko", "bas": the run stops. */
    fun stop(said: String): Boolean = STOP_WORDS.matches(LocalGrammar.normalize(said).ifEmpty { said.lowercase().trim() }) ||
        STOP_WORDS.matches(said.lowercase().replace(Regex("[^\\p{L}\\p{M} ]"), "").trim())
}
