package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.Telling
import java.util.concurrent.Executors

/**
 * Meg's harness inside a turn: talk that is not a command goes to the brain, which answers in words, in commands, or both. The
 * commands are phrases of her own grammar ([ActForms]), so they go through LocalGrammar and the Planner exactly as if the driver had
 * said them ([Turn.plan]), and the model can never do what the grammar cannot. What she says after acting is decided by
 * [MegHarness.telling]: the model's own words, or a second round with what really happened. Main thread, except the requests.
 */
class MegChat(private val brain: Brain, private val turn: Turn, private val facts: () -> BrainFacts) {
    /** What the chat needs from the turn it runs in ([MegController]). */
    interface Turn {
        /** The turn counter now: a result that arrives after it moved on is dropped. */
        val now: Int
        fun finish(heard: String, says: String, lang: Lang, mood: Mood? = null, keep: Boolean = true)
        /** Plans [cmd] and hands the outcome back with [talk] (to [tell]). */
        fun plan(cmd: MegCommand, heard: String, lang: Lang, talk: Talk)
        /** Words alone: she says them, and the chat may go on. */
        fun chatted(heard: String, words: BrainReply)
        /** Runs [r] on the main thread. */
        fun post(r: Runnable)
    }

    /**
     * A turn the brain started: its answer, the words it chose before knowing how things went, how many commands it sent, and the
     * ones the grammar did not know (never carried out).
     */
    class Talk(val answer: BrainAnswer.Said, val words: BrainReply?, val sent: Int, val dropped: List<String>)

    /**
     * The requests: threads of their own, so a slow answer never holds up planning the next command, and a new question never
     * queues behind an old one still reading the car or looking up the server (where [Brain.cancel] cannot reach).
     */
    private val thinking = OffMain(Executors.newCachedThreadPool { r -> Thread(r, "meg-brain").apply { isDaemon = true } }) { turn.post(it) }

    /** What the planner said once the effects ran: said when the second round never answers (the turn's deadline). Main thread. */
    var afterEffects: String? = null

    /** Not a command and her chat is on: asks the brain. */
    fun talk(text: String, lang: Lang) {
        if (!brain.hasKey) { turn.finish(text, MegBrain.NEEDS_KEY, lang, Mood.Sorry, keep = false); return }
        val t = turn.now
        thinking.run({ brain.ask(facts(), text, System.currentTimeMillis()) }, stillWanted = { t == turn.now }) { r ->
            when (val a = r.getOrNull() ?: BrainAnswer.Unreachable) {
                BrainAnswer.Unreachable -> turn.finish(text, MegBrain.offline(lang), lang, Mood.Sorry, keep = false)
                BrainAnswer.KeyRefused -> turn.finish(text, MegBrain.keyRefused(lang), lang, Mood.Sorry, keep = false)
                BrainAnswer.Empty -> turn.finish(text, Replies(lang).notSure(), lang, keep = false)
                is BrainAnswer.Said -> answered(a, text, lang)
            }
        }
    }

    /** The brain answered [a]: words alone are spoken and the chat goes on; commands are planned and carried out. */
    private fun answered(a: BrainAnswer.Said, text: String, lang: Lang) {
        val acts = ActForms.parse(a.turn.commands)
        val words = a.turn.reply
        val talk = Talk(a, words, a.turn.commands.size, a.turn.commands.filter { ActForms.parse(listOf(it)).isEmpty() })
        when {
            acts.isNotEmpty() -> turn.plan(acts.singleOrNull() ?: MegCommand.Multi(acts), text, lang, talk)
            // It meant to act but sent nothing her grammar knows ("turn on the AC"): she says so in her own words, never pretends.
            a.turn.commands.isNotEmpty() -> retold(talk, text, lang, MegHarness.cannotDo(a.turn.commands), Replies(lang).notSure())
            words == null -> turn.finish(text, Replies(lang).notSure(), lang, keep = false)
            else -> turn.chatted(text, words)
        }
    }

    /** After the brain's commands were planned and carried out ([problem]: what went wrong): she tells it. */
    fun tell(talk: Talk, out: Outcome, problem: String?, heard: String, lang: Lang) {
        when (val t = MegHarness.telling(talk.words, out, problem, talk.sent, talk.dropped)) {
            is Telling.Words -> turn.finish(heard, t.reply.text, lang, t.reply.mood)
            is Telling.Retell -> { afterEffects = t.fallback; retold(talk, heard, lang, t.happened, t.fallback) }
            else -> turn.finish(heard, problem ?: (out as? Outcome.Done)?.says.orEmpty(), lang)
        }
    }

    /**
     * The second round: what really happened ([happened]: a report, or a problem) goes back to the model, which says it in her own
     * words. When it does not answer in time she says [fallback], so she is never left silent.
     */
    private fun retold(talk: Talk, heard: String, lang: Lang, happened: String, fallback: String) {
        val t = turn.now
        thinking.run({ brain.report(talk.answer, happened) }, stillWanted = { t == turn.now }) { r ->
            val again = r.getOrNull()
            if (again != null) turn.finish(heard, again.text, lang, again.mood) else turn.finish(heard, fallback, lang)
        }
    }
}
