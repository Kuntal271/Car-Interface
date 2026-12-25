package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CloudAnswer
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.OfflineAnswers
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.Reported
import dev.kuntal.cockpit.voice.core.Telling
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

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
        /** A sentence of the reply that may be said before the reply is complete ([dev.kuntal.cockpit.voice.core.StreamHold]). */
        fun early(heard: String, part: BrainReply, lang: Lang) = Unit
        /** Plans [cmd] as if the driver had said it (her own answer when the chat is out of reach). */
        fun planOwn(cmd: MegCommand, heard: String, lang: Lang)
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

    /**
     * Not a command and her chat is on: asks the brain. [guess]: what the grammar made of a word or two of it ([MegCommand.Loose]),
     * asked about as it is offline when the chat turns out not to answer.
     */
    fun talk(text: String, lang: Lang, guess: MegCommand? = null) {
        if (!brain.hasKey) { turn.finish(text, MegBrain.NEEDS_KEY, lang, Mood.Sorry, keep = false); return }
        val t = turn.now
        val spoke = AtomicBoolean(false)
        // The reply streams: each sentence she may say early is said at once, and the rest follows when the answer is complete.
        val early = { part: BrainReply -> spoke.set(true); turn.post { if (t == turn.now) turn.early(text, part, lang) } }
        thinking.run({ brain.ask(aboutThis(facts(), text), text, System.currentTimeMillis(), early) }, stillWanted = { t == turn.now }) { r ->
            replied(r.getOrNull() ?: BrainAnswer.Unreachable, text, lang, guess, spoke.get())
        }
    }

    /**
     * Chat is off ("quick commands only") and [text] is no command: a question about the car's readings is still answered from them
     * ([OfflineAnswers]: "enough petrol to reach Pune?" gets the fuel reading), anything else gets the quick-commands line.
     */
    fun quick(text: String, lang: Lang) {
        OfflineAnswers.carQuestion(text)?.let { turn.planOwn(it, text, lang) } ?: turn.finish(text, Replies(lang).offlineOnly(), lang, keep = false)
    }

    /** What the brain's answer [a] to [text] comes to. [spoke]: she already began saying the reply as it streamed. */
    private fun replied(a: BrainAnswer, text: String, lang: Lang, guess: MegCommand?, spoke: Boolean) {
        when (a) {
            // Cut off after she began: she says she lost the line rather than stopping mid-thought in silence.
            BrainAnswer.Unreachable -> if (spoke) turn.finish(text, MegBrain.lostLine(lang), lang, Mood.Sorry, keep = false)
            else without(text, lang, guess, MegBrain.offline(lang))
            BrainAnswer.KeyRefused -> without(text, lang, guess, MegBrain.keyRefused(lang))
            BrainAnswer.NoCredit -> without(text, lang, guess, CloudAnswer.chatOut(lang))
            BrainAnswer.Empty -> without(text, lang, guess, Replies(lang).notSure(), mood = null)
            is BrainAnswer.Said -> answered(a, text, lang)
        }
    }

    /** No chat for [text]: a question about the car is still answered from its readings ([OfflineAnswers]), a [guess] asked, else [says]. */
    private fun without(text: String, lang: Lang, guess: MegCommand?, says: String, mood: Mood? = Mood.Sorry) {
        val own = OfflineAnswers.carQuestion(text) ?: guess
        if (own != null) turn.planOwn(own, text, lang) else turn.finish(text, says, lang, mood, keep = false)
    }

    /**
     * The brain answered [a]: words alone are spoken and the chat goes on; commands are planned and carried out. [again]: this is
     * already the answer to [unclaimed]'s note, so a claim is not asked about twice.
     */
    private fun answered(a: BrainAnswer.Said, text: String, lang: Lang, again: Boolean = false) {
        // Her joke angle sent as a command ("play filter coffee pun joke") is never carried out: it counts as a phrase not done.
        val leaked = MegClaims.leaked(a.turn.commands, a.sent, text)
        val acts = ActForms.parse(a.turn.commands - leaked.toSet(), text)
        val words = a.turn.reply
        val dropped = a.turn.commands.filter { it in leaked || ActForms.parse(listOf(it)).isEmpty() }
        val talk = Talk(a, words, a.turn.commands.size, dropped)
        when {
            acts.isNotEmpty() -> turn.plan(Reported.careful(acts.singleOrNull() ?: MegCommand.Multi(acts), text), text, lang, talk)
            leaked.isNotEmpty() -> retold(talk, text, lang, MegClaims.jokeNotCommand(leaked), Replies(lang).notSure())
            // It meant to act but sent nothing her grammar knows ("turn on the AC"): she says so in her own words, never pretends.
            a.turn.commands.isNotEmpty() -> retold(talk, text, lang, MegHarness.cannotDo(a.turn.commands), Replies(lang).notSure())
            words == null -> turn.finish(text, Replies(lang).notSure(), lang, keep = false)
            // "Done, destination set to the airport!" with no command: nothing happened, so those words are never spoken.
            MegClaims.claims(words.text) -> if (again) turn.finish(text, MegBrain.didNotDo(lang), lang, Mood.Sorry, keep = false)
                else unclaimed(a, text, lang)
            else -> turn.chatted(text, words)
        }
    }

    /**
     * Her words claimed an action no command did: the brain is asked once more, told that nothing was done. It may act now (the
     * commands then run as any others) or answer without the claim; when it cannot be reached she says plainly that she did not do it.
     */
    private fun unclaimed(a: BrainAnswer.Said, text: String, lang: Lang) {
        val t = turn.now
        thinking.run({ brain.again(a) }, stillWanted = { t == turn.now }) { r ->
            when (val b = r.getOrNull()) {
                is BrainAnswer.Said -> answered(b, text, lang, again = true)
                else -> turn.finish(text, MegBrain.didNotDo(lang), lang, Mood.Sorry, keep = false)
            }
        }
    }

    /**
     * After the brain's commands were planned and carried out ([problem]: what went wrong): she tells it. [own]: what was done has its
     * own words ("Night colours on."), which the model is told, as its guess may say something else.
     */
    fun tell(talk: Talk, out: Outcome, problem: String?, heard: String, lang: Lang, own: Boolean = false) {
        when (val t = MegHarness.telling(talk.words.takeUnless { own }, out, problem, talk.sent, talk.dropped)) {
            // "Turned it down. Better now?": a question waits for the answer, as her chat's questions do.
            is Telling.Words -> if (t.reply.asks) turn.chatted(heard, t.reply) else turn.finish(heard, t.reply.text, lang, t.reply.mood)
            is Telling.Retell -> { afterEffects = t.fallback; retold(talk, heard, lang, t.happened, t.fallback) }
            else -> turn.finish(heard, problem ?: (out as? Outcome.Done)?.says.orEmpty(), lang)
        }
    }

    /** A second round for a result that came from elsewhere (screen control): [happened] goes to the model, else [fallback]. */
    fun retell(talk: Talk, happened: String, fallback: String, heard: String, lang: Lang) = retold(talk, heard, lang, happened, fallback)

    /**
     * The second round: what really happened ([happened]: a report, or a problem) goes back to the model, which says it in her own
     * words. When it does not answer in time she says [fallback], so she is never left silent.
     */
    private fun retold(talk: Talk, heard: String, lang: Lang, happened: String, fallback: String) {
        val t = turn.now
        thinking.run({ brain.report(talk.answer, happened) }, stillWanted = { t == turn.now }) { r ->
            val again = r.getOrNull()
            when {
                again == null -> turn.finish(heard, fallback, lang)
                // "Turning the volume down now. Is this better?": she listens for the answer instead of closing on her question.
                again.asks -> { afterEffects = null; turn.chatted(heard, again) }
                else -> turn.finish(heard, again.text, lang, again.mood)
            }
        }
    }
}

/**
 * Only the notes the question is about go to the online chat (night round M14): "tell me a joke" carried the last 8 notes, a saved
 * locker code among them. A note asked about directly is answered by the grammar on the unit; one the question touches still goes.
 */
internal fun aboutThis(f: BrainFacts, text: String): BrainFacts = f.copy(memos = Memory.find(f.memos, text))
