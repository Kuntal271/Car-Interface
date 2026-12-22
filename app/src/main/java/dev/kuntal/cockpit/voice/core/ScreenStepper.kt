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
        val a = driver.ask(question, yesNo = false) ?: return r.end(ScreenWhy.NO_ANSWER, detail = question)
        if (ScreenRuns.takeStop() || ScreenAnswers.stop(a)) return r.end(ScreenWhy.STOPPED)
        r.note("You asked the driver \"$question\"; they said \"$a\".")
        return null
    }

    private fun act(c: StepChoice.Act, look: ScreenLook): ScreenEnd? {
        val a = resolved(c.act)
        if (a == null) { r.note("No installed app matches ${(c.act as? ScreenAct.Launch)?.pkg}."); return null }
        val stop = stopper(a, look)
        if (stop != null || missing(a, look)) return stop
        r.show(look, c.doing.ifBlank { ScreenCheck.did(a, look, appName) }, ScreenCheck.target(a, look))
        val asked = if (FinalActs.isFinal(a, look)) confirm(a, look) else null
        r.actedSince = true
        return asked ?: carried(a, look, hands.act(a, look))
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

    /** She asks before a final act and waits: yes goes on, anything else ends the run with nothing done. */
    private fun confirm(a: ScreenAct, look: ScreenLook): ScreenEnd? {
        val q = FinalActs.question(a, look, r.typed.lastOrNull(), r.lang)
        // One yes covers one act (guard G-02). The only carry-over: a message typed with the send key, then the Send button for the
        // same message, the very next final act. Used once.
        if (r.confirmed.remove(q)) return null
        r.show(look, q, ScreenCheck.target(a, look), asking = true)
        val said = driver.ask(q, yesNo = true)
        return when {
            ScreenRuns.takeStop() -> r.end(ScreenWhy.STOPPED)
            said == null -> r.end(ScreenWhy.NO_ANSWER, detail = q)
            ScreenAnswers.yes(said) -> { r.confirmed.clear(); r.confirmed += listOfNotNull(q.takeIf { a is ScreenAct.Type }); null }
            ScreenAnswers.stop(said) -> r.end(ScreenWhy.STOPPED)
            else -> r.end(ScreenWhy.DECLINED, detail = q)
        }
    }

    /** What [ScreenHands.act] answered: done (noted, then the screen settles), a stop, or a miss the brain is told about. */
    private fun carried(a: ScreenAct, look: ScreenLook, fail: ActFail?): ScreenEnd? {
        val what = ScreenCheck.did(a, look, appName)
        return when (fail) {
            null -> {
                r.acted = true; r.did += what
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

    /** A yes: "haan bhej do", "yes send it", "okay". Any no word wins ("no don't send"), and so does a stop. */
    fun yes(said: String): Boolean {
        val words = said.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}']+")).filter { it.isNotEmpty() }
        if (ScreenYes.notYes(words, NO_WORDS) || stop(said)) return false
        val a = LocalGrammar.parseAnswer(said)
        return a == MegCommand.Yes || (a as? MegCommand.Pick)?.index == 0 || words.first() in YES_WORDS
    }

    /** "Meg stop", "stop", "ruko", "bas": the run stops. */
    fun stop(said: String): Boolean = STOP_WORDS.matches(LocalGrammar.normalize(said).ifEmpty { said.lowercase().trim() }) ||
        STOP_WORDS.matches(said.lowercase().replace(Regex("[^\\p{L}\\p{M} ]"), "").trim())
}
