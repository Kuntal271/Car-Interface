package dev.kuntal.cockpit.voice.core

/**
 * One screen-control task (ADR-0016), in the driver's words, run against [ScreenHands]: look, let the step brain pick one act (or
 * done, a question, giving up), the confirmation gate before anything final ([FinalActs]), act, settle, and again. It stops at once
 * on "Meg, stop" or the overlay's button ([ScreenRuns.takeStop]), the driver touching the screen, screen control switched off, a
 * blocked app, a password field, [MAX_STEPS], [MAX_MS], or the same screen [STUCK_LOOKS] times after acting. The overlay sees every
 * step ([ScreenRuns.show]) and nothing once it ends. Blocking: run it on a thread of its own. What she then says comes from the
 * [ScreenEnd] ([ScreenTalk]), never from the model's own claim.
 */
class ScreenLoop(
    private val hands: ScreenHands,
    private val brain: StepBrain,
    private val driver: ScreenDriver,
    private val prefs: () -> ScreenPrefs = { ScreenPrefs() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** An app's package from its name ("WhatsApp") or package; null when no such app is installed. */
    private val apps: (String) -> String? = { it },
    /** An app's name from its package, for what she says. */
    private val appName: (String) -> String = { it },
) {
    /** Runs [goal]; with [app], that app is brought to the front first. [lang]: the driver's, for her questions. */
    fun run(goal: String, app: String? = null, lang: Lang = LocalGrammar.detectLang(goal)): ScreenEnd {
        val run = ScreenRunState(goal, lang, clock())
        return try { go(run, app) } finally { ScreenRuns.show(null) }
    }

    private fun go(r: ScreenRunState, app: String?): ScreenEnd {
        val first = blocked()?.let { r.end(it) } ?: app?.let { launch(r, app) }
        if (first != null) return first
        val step = ScreenStepper(hands, driver, r, prefs, apps, appName)
        while (true) {
            once(r, step)?.let { return it }
        }
    }

    /** One step: the checks that stop a run, a look, the brain's choice and what comes of it. Null: the run goes on. */
    private fun once(r: ScreenRunState, step: ScreenStepper): ScreenEnd? {
        val why = interrupted(r)
        val look = if (why == null) hands.look() else null
        look?.let { r.app = it.app }
        val stop = why ?: unusable(r, look)
        if (stop != null || look == null) return r.end(stop ?: ScreenWhy.OFF)
        r.step++
        r.show(look, if (r.lang == Lang.En) "Looking at ${look.app}" else "${look.app} dekh rahi hoon")
        val choice = brain.next(r.goal, look, picture(r, look), r.notes.toList())
        // A stop or a touch while the model was thinking (seconds): its choice is not carried out.
        val late = lateStop() ?: if (choice == null) ScreenWhy.UNREACHABLE else null
        return if (late != null || choice == null) r.end(late ?: ScreenWhy.UNREACHABLE) else step.choose(choice, look)
    }

    /** A look she cannot work with: none (switched off, or the service hides a blocked app), a blocked app, the same screen again. */
    private fun unusable(r: ScreenRunState, look: ScreenLook?): ScreenWhy? = when {
        look == null -> if (!prefs().on || !hands.ready) ScreenWhy.OFF else ScreenWhy.BLOCKED
        look.pkg in prefs().blocked -> ScreenWhy.BLOCKED
        r.stuck(look) -> ScreenWhy.STUCK
        else -> null
    }

    /** Before anything: switched off, or parked-only while the car moves. */
    private fun blocked(): ScreenWhy? = when {
        !prefs().on || !hands.ready -> ScreenWhy.OFF
        moving() -> ScreenWhy.MOVING
        // parked only, and nothing says the speed (no adapter, no GPS): she cannot tell parked from moving, so she does not go on
        !prefs().whileMoving && driver.speedKmh() == null -> ScreenWhy.NO_SPEED
        else -> null
    }

    private fun interrupted(r: ScreenRunState): ScreenWhy? = when {
        ScreenRuns.takeStop() -> ScreenWhy.STOPPED
        hands.touchedByDriver() -> ScreenWhy.TOUCHED
        !prefs().on -> ScreenWhy.OFF
        moving() -> ScreenWhy.MOVING
        // parked only, and nothing says the speed (no adapter, no GPS): she cannot tell parked from moving, so she does not go on
        !prefs().whileMoving && driver.speedKmh() == null -> ScreenWhy.NO_SPEED
        r.step >= MAX_STEPS -> ScreenWhy.STEP_CAP
        clock() - r.startMs >= MAX_MS -> ScreenWhy.TIME_CAP
        else -> null
    }

    private fun lateStop(): ScreenWhy? = when {
        ScreenRuns.takeStop() -> ScreenWhy.STOPPED
        hands.touchedByDriver() -> ScreenWhy.TOUCHED
        else -> null
    }

    private fun moving(): Boolean = !prefs().whileMoving && (driver.speedKmh() ?: 0.0) > MOVING_KMH

    /** A picture with this look when the brain asked for one or the tree says too little; never for a secure app. */
    private fun picture(r: ScreenRunState, look: ScreenLook): ByteArray? {
        val want = r.wantPicture || ScreenText.wantsPicture(look)
        r.wantPicture = false
        return if (want && !look.secure) hands.picture() else null
    }

    /** "In WhatsApp: ...": the app to the front first. Null when it is there. */
    private fun launch(r: ScreenRunState, app: String): ScreenEnd? {
        val pkg = apps(app) ?: return r.end(ScreenWhy.GAVE_UP, detail = "No app called $app is installed.")
        r.app = appName(pkg)
        if (pkg in prefs().blocked) return r.end(ScreenWhy.BLOCKED)
        val now = hands.look()
        if (now?.pkg == pkg) { r.apps += pkg; return null }
        return when (hands.act(ScreenAct.Launch(pkg), now ?: EMPTY)) {
            null -> { r.acted = true; r.apps += pkg; r.did += ScreenCheck.did(ScreenAct.Launch(pkg), now ?: EMPTY, appName); hands.settle(); null }
            ActFail.BLOCKED_APP -> r.end(ScreenWhy.BLOCKED)
            ActFail.OFF -> r.end(ScreenWhy.OFF)
            else -> r.end(ScreenWhy.GAVE_UP, detail = "${r.app} would not open.")
        }
    }

    companion object {
        const val MAX_STEPS = 25
        const val MAX_MS = 3 * 60_000L
        const val STUCK_LOOKS = 3
        /** Above this the car counts as moving (a crawl in a car park does not). */
        const val MOVING_KMH = 5.0
        /** How long she waits for the driver's answer to one of her questions. */
        const val ANSWER_MS = 20_000L
        private val EMPTY = ScreenLook(pkg = "", app = "", items = emptyList(), width = 0, height = 0)
    }
}

/** One run's state, shared by the loop and its steps. */
class ScreenRunState(val goal: String, val lang: Lang, val startMs: Long = 0L) {
    var app = ""
    var step = 0
    val notes = ArrayList<StepNote>()
    val did = ArrayList<String>()
    /** Those of [did] that cannot be taken back (a message sent): said however the run ends. */
    val finals = ArrayList<String>()
    val typed = ArrayList<String>()
    /** Her questions the driver said yes to. */
    val confirmed = HashSet<String>()
    var acted = false
    var actedSince = false
    var lastSig: String? = null
    var same = 0
    var wantPicture = false
    var doubted = false
    /** Her last question got neither yes nor no: once is told to the brain, the second in a row ends the run. */
    var unclear = false
    /** The apps she has acted in or opened with a yes, first one first. */
    val apps = LinkedHashSet<String>()

    fun note(what: String) {
        notes += StepNote(step, what)
        while (notes.size > MAX_NOTES) notes.removeAt(0)
    }

    /** The same screen again after an act: [ScreenLoop.STUCK_LOOKS] in a row and she stops. */
    fun stuck(look: ScreenLook): Boolean {
        val sig = ScreenText.signature(look)
        same = when {
            sig != lastSig -> 0
            actedSince -> same + 1
            else -> same
        }
        lastSig = sig
        actedSince = false
        return same >= ScreenLoop.STUCK_LOOKS - 1
    }

    fun show(look: ScreenLook, doing: String, target: Box? = null, asking: Boolean = false) =
        ScreenRuns.show(ScreenRun(look.app, step, ScreenLoop.MAX_STEPS, doing, target, asking))

    fun end(why: ScreenWhy, detail: String? = null, answer: String? = null) = ScreenEnd(why, goal, app, step, did.toList(), answer, detail, finals.toList())

    private companion object { const val MAX_NOTES = 12 }
}
