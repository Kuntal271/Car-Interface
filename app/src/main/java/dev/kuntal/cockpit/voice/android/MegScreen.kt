package dev.kuntal.cockpit.voice.android

import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.ScreenAnswers
import dev.kuntal.cockpit.voice.core.ScreenDriver
import dev.kuntal.cockpit.voice.core.ScreenEnd
import dev.kuntal.cockpit.voice.core.ScreenHands
import dev.kuntal.cockpit.voice.core.ScreenLoop
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import dev.kuntal.cockpit.voice.core.ScreenRuns
import dev.kuntal.cockpit.voice.core.ScreenTalk
import dev.kuntal.cockpit.voice.core.ScreenText
import dev.kuntal.cockpit.voice.core.ScreenWhy
import dev.kuntal.cockpit.voice.core.StepBrain
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** What screen control is made of on the unit; fakes in tests. Null hands: no accessibility service in this build or not yet wired. */
class ScreenParts(
    val hands: () -> ScreenHands? = { null },
    val prefs: () -> ScreenPrefs = { ScreenPrefs() },
    val brain: StepBrain? = null,
    val hasKey: (() -> Boolean)? = null,
    /** An app's package from its name or package; null when not installed. */
    val apps: (String) -> String? = { it },
    val appName: (String) -> String = { it },
    /** Where runs go: a thread of their own (they block on the screen, the model and the driver's answers). */
    val runner: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "meg-screen").apply { isDaemon = true } },
) {
    /** One look at the app in front, as the model reads it; null when screen control is off or the app is blocked. Blocking. */
    fun text(): String? {
        val h = hands()?.takeIf { it.ready && prefs().on } ?: return null
        return h.look()?.takeIf { it.pkg !in prefs().blocked }?.let { ScreenText.render(it) }
    }
}

/**
 * Meg's screen control inside her turns (ADR-0016): "read the screen" (one look, answered by her chat in a second round) and runs of
 * a task ([ScreenLoop]) on a thread of their own. A run outlives the turn that started it: she says "On it", the turn ends and the
 * wake word comes back, so "Hey Meg, stop" works mid-run; her yes/no questions are turns of their own ([Turn.offer]) whose answer
 * comes back here ([answered]); when the run ends she says what really happened. Main thread, except the run.
 */
class MegScreen(private val main: Handler, private val parts: ScreenParts, private val brain: () -> Brain, private val turn: Turn) {
    /** What screen control needs from Meg's turns ([MegController]). Main thread. */
    interface Turn {
        /** The turn counter now: a look that ends after it moved on is told to nobody. */
        val now: Int
        val host: MegHost?
        val online: Boolean
        /** Her chat is on and has a key. */
        val canChat: Boolean
        fun finish(heard: String, says: String, lang: Lang)
        /** Ends the turn without a word. */
        fun close()
        /** A second round with [happened]; [fallback] when it does not answer. */
        fun retell(talk: MegChat.Talk, happened: String, fallback: String, heard: String, lang: Lang)
        /** Hands [heard] to her chat (which can choose "read the screen" itself). */
        fun chat(heard: String, lang: Lang)
        /** Asks [says] and listens for the answer to [q]; false when she cannot ask now (a turn or a call). */
        fun offer(says: String, q: Question, lang: Lang): Boolean
        /** Says [says] unprompted; false when she cannot now. */
        fun announce(says: String): Boolean
    }

    /** A run is going. */
    @Volatile var running = false
        private set
    @Volatile private var waiting: CompletableFuture<String?>? = null

    /** Takes [cmd] when it is screen control's; false for any other command. */
    fun takes(cmd: MegCommand, heard: String, lang: Lang, talk: MegChat.Talk?): Boolean {
        when (cmd) {
            MegCommand.ReadScreen -> read(heard, lang, talk)
            is MegCommand.ScreenTask -> start(cmd, heard, lang, talk)
            else -> return false
        }
        return true
    }

    /**
     * What the driver said while a run is going ([q]: the question she is waiting on). "Meg, stop", "ruko", "bas" stop it; the
     * answer to the run's own question goes back to it. True when the words were for the run, and the turn is dealt with.
     */
    fun heard(q: Question?, text: String): Boolean = when {
        running && ScreenAnswers.stop(text) -> {
            val w = waiting
            waiting = null                                  // this turn answers: [halt] must not close it
            ScreenRuns.stop()
            w?.complete(null)
            turn.finish(text, ScreenTalk.stopping(LocalGrammar.detectLang(text)), LocalGrammar.detectLang(text))
            true
        }
        q is Question.ScreenAsk -> { waiting?.complete(text); turn.close(); true }
        else -> false
    }

    /** Stop, from her button or by voice: the model's request is dropped, a question on the way ends unanswered and its turn closes. */
    private fun halt() {
        (parts.brain as? ScreenBrainClient)?.cancel()
        val w = waiting ?: return
        waiting = null
        w.complete(null)
        main.post { turn.close() }
    }

    /** Her question was dropped (silence, a cancel, a call): the run takes it as no answer. */
    fun dropped() { waiting?.complete(null) }

    /** "What's on the screen": the chat answers from one look (or from Cockpit's own screen when that is in front). */
    private fun read(heard: String, lang: Lang, talk: MegChat.Talk?) {
        if (talk == null) {
            val why = if (hasKey()) ScreenWhy.UNREACHABLE else ScreenWhy.NO_KEY
            if (turn.canChat) turn.chat(heard, lang) else turn.finish(heard, ScreenTalk.says(ScreenEnd(why, heard), lang), lang)
            return
        }
        val t = turn.now
        fun tell(seen: String?, why: ScreenWhy) {
            if (t != turn.now) return
            val happened = seen?.let { "The screen shows:\n$it\nAnswer the driver from it; read out only what they asked for." }
                ?: ScreenTalk.happened(ScreenEnd(why, heard))
            turn.retell(talk, happened, ScreenTalk.says(ScreenEnd(if (seen == null) why else ScreenWhy.UNREACHABLE, heard), lang), heard, lang)
        }
        val cockpit = turn.host?.takeIf { it.inFront }?.cockpitScreen
        when {
            cockpit != null -> tell("Cockpit's own screen is in front: $cockpit", ScreenWhy.OFF)
            // the run has the thread, for minutes maybe: said now, not looked at when the question is long over
            running -> turn.finish(heard, busy(lang), lang)
            else -> parts.runner.execute {
                val seen = parts.text()
                val why = if (parts.hands()?.ready == true && parts.prefs().on) ScreenWhy.BLOCKED else ScreenWhy.OFF
                main.post { tell(seen, why) }
            }
        }
    }

    private fun hasKey(): Boolean = parts.hasKey?.invoke() ?: brain().hasKey

    /** A run of [cmd]: checked first (switched off, no key, offline), then "On it" and the run on its own thread. */
    private fun start(cmd: MegCommand.ScreenTask, heard: String, lang: Lang, talk: MegChat.Talk?) {
        val hands = parts.hands()
        val step = parts.brain
        val refused = refusal(hands, step, cmd.task, lang)
        if (refused != null || hands == null || step == null) { turn.finish(heard, refused.orEmpty(), lang); return }
        running = true
        ScreenRuns.takeStop()                       // a stop from before this run is not for it
        ScreenRuns.onStop = ::halt
        turn.finish(heard, ScreenTalk.starting(lang, cmd.app), lang)
        val runLang = if (lang == Lang.En) LocalGrammar.detectLang(cmd.task) else lang
        val loop = ScreenLoop(hands, step, Driver(runLang), parts.prefs, apps = parts.apps, appName = parts.appName)
        parts.runner.execute { finished(runCatching { loop.run(cmd.task, cmd.app, runLang) }.getOrElse { ScreenEnd(ScreenWhy.GAVE_UP, cmd.task) }, lang, talk) }
    }

    /** Why a run cannot start now, as she says it; null when it can. */
    private fun refusal(hands: ScreenHands?, step: StepBrain?, task: String, lang: Lang): String? {
        val why = when {
            running -> return busy(lang)
            hands == null || !hands.ready || !parts.prefs().on -> ScreenWhy.OFF
            !hasKey() || step == null -> ScreenWhy.NO_KEY
            !turn.online -> ScreenWhy.UNREACHABLE
            else -> null
        }
        return why?.let { ScreenTalk.says(ScreenEnd(it, task), lang) }
    }

    /** The run ended: her last words come from what the loop reported, worded by the chat when it can, else her own line. Run thread. */
    private fun finished(end: ScreenEnd, lang: Lang, talk: MegChat.Talk?) {
        val says = talk?.let { runCatching { brain().report(it.answer, ScreenTalk.happened(end)) }.getOrNull()?.text } ?: ScreenTalk.says(end, lang)
        running = false
        ScreenRuns.onStop = null
        tell(says, SystemClock.uptimeMillis() + SAY_WITHIN_MS)
    }

    /** Says [says] once she is free (no turn, no call), trying until [until]. */
    private fun tell(says: String, until: Long) {
        main.post { if (!turn.announce(says) && SystemClock.uptimeMillis() < until) main.postDelayed({ tell(says, until) }, RETRY_MS) }
    }

    /** The driver as a run reaches them: questions as turns of their own, the speed from the car. */
    private inner class Driver(private val lang: Lang) : ScreenDriver {
        override fun speedKmh(): Double? = turn.host?.speedKmh

        override fun ask(question: String, yesNo: Boolean): String? {
            // Waiting starts once she has asked: the close of an earlier turn (its linger) must not count as no answer.
            val f = CompletableFuture<String?>()
            val q = Question.ScreenAsk(yesNo, question)
            val until = SystemClock.uptimeMillis() + ScreenLoop.ANSWER_MS
            try {
                while (!offered(question, q, f)) {
                    if (ScreenRuns.stopping || SystemClock.uptimeMillis() > until) return null
                    Thread.sleep(RETRY_MS)
                }
                return runCatching { f.get(ScreenLoop.ANSWER_MS, TimeUnit.MILLISECONDS) }.getOrNull()
            } finally {
                waiting = null
            }
        }

        private fun offered(says: String, q: Question, f: CompletableFuture<String?>): Boolean {
            val ok = CompletableFuture<Boolean>()
            main.post { ok.complete(turn.offer(says, q, lang).also { if (it) waiting = f }) }
            return runCatching { ok.get(OFFER_WAIT_MS, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        }
    }

    companion object {
        const val RETRY_MS = 500L
        const val OFFER_WAIT_MS = 2_000L
        /** A run's last words wait at most this long for her to be free (a call, another turn). */
        const val SAY_WITHIN_MS = 60_000L
    }
}

/** A run is going, and there is one pair of hands. */
private fun busy(lang: Lang) =
    if (lang == Lang.En) "I'm still on the last one. Say stop first." else "Pichla kaam chal raha hai. Pehle stop bolo."

/**
 * Screen control wired into Meg's turns: [MegController] gives its life, chat, host and the ways she asks and speaks up, and gets a
 * [MegScreen]. Kept out of the controller so it stays one screen of code.
 */
fun MegTurnLife.screen(
    ctx: android.content.Context,
    parts: ScreenParts?,
    chats: MegChat,
    host: () -> MegHost?,
    online: () -> Boolean,
    offer: (String, Question, Lang) -> Boolean,
    announce: (String) -> Boolean,
): MegScreen {
    val life = this
    val p = parts ?: ScreenParts(
        // The accessibility service (team core's ScreenService) through the shell's host: null while it is switched off.
        hands = { host()?.screen },
        // The driver's choices (Settings > Screen control), read at each use.
        prefs = { host()?.screenPrefs ?: ScreenPrefs() },
        brain = ScreenBrainClient(online),
        apps = { name -> ScreenApps.pkg(ctx, name) },
        appName = { pkg -> dev.kuntal.cockpit.ui.shell.InstalledApps.label(ctx, pkg) ?: pkg },
    )
    return MegScreen(main, p, { life.brain }, object : MegScreen.Turn {
        override val now get() = life.turn
        override val host get() = host()
        override val online get() = online()
        override val canChat get() = life.settings.flow.value.megChat && life.brain.hasKey
        override fun finish(heard: String, says: String, lang: Lang) = life.finishWith(heard, says, lang)
        override fun close() = life.close()
        override fun retell(talk: MegChat.Talk, happened: String, fallback: String, heard: String, lang: Lang) =
            chats.retell(talk, happened, fallback, heard, lang)
        override fun chat(heard: String, lang: Lang) = chats.talk(heard, lang)
        override fun offer(says: String, q: Question, lang: Lang) = offer(says, q, lang)
        override fun announce(says: String) = announce(says)
    })
}

/** An installed app's package from what the step model or the driver called it ("WhatsApp", "com.whatsapp"). */
object ScreenApps {
    fun pkg(ctx: android.content.Context, name: String): String? {
        val apps = dev.kuntal.cockpit.ui.shell.InstalledApps.query(ctx)
        return apps.firstOrNull { it.pkg == name }?.pkg ?: dev.kuntal.cockpit.data.AppIndex.best(apps, name)?.pkg
    }
}
