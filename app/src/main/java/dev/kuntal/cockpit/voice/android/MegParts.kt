package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.GrammarWarm
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.StateFlow

/*
 * The parts a Meg turn is made of, as small interfaces: what hears the driver, what speaks, the wake word, and the chat brain. The
 * Android classes implement them; tests give MegController fakes, so a whole turn (wake, listen, a silent recogniser, a voice that
 * never finishes, a barge-in during a slow answer) runs as a Robolectric test without a microphone, an engine or a network.
 */

/** One utterance from the recogniser ([SpeechInput]). Main thread. Exactly one of onFinal or onError comes per listen, or none. */
interface Ears {
    companion object {
        /** An error of [listen] beside SpeechRecognizer's own: the phone's recogniser has not got its language. */
        const val NO_LANGUAGE = 100
        /** The online recogniser failed while the driver spoke, and the phone's, which began after, heard nothing: words were lost. */
        const val LOST_WORDS = 101
    }
    val available: Boolean
    fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit)
    fun stop()
}

/** Her voice ([MegSpeaker]). Main thread. [speak]'s onDone comes once, whether she spoke, was stopped or could not speak. */
interface Mouth {
    fun prepare()
    /** Whether this voice can read Hinglish in Latin letters so that it is understood; false while that is not known yet. */
    val hinglish: Boolean get() = true
    fun speak(text: String, lang: Lang, mood: Mood? = null, onDone: () -> Unit)
    /** [text] will be spoken next, after what she is saying now: the voice may fetch it already. No promise it is spoken. */
    fun prefetch(text: String, lang: Lang, mood: Mood? = null) = Unit
    fun stop()
    fun shutdown()
}

/** "Hey Meg" ([WakeWord]). Main thread. */
interface WakeEar {
    /** What Settings > Meg shows about the listener. */
    val check: StateFlow<WakeCheck>
    fun start(now: Boolean = false)
    fun pause()
    fun shutdown()
}

/** The chat model ([BrainClient]). [ask] and [report] block: called off the main thread. */
interface Brain {
    val hasKey: Boolean
    fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer
    /**
     * [ask], streamed: each sentence she may say before the reply is complete ([dev.kuntal.cockpit.voice.core.StreamHold]) goes to
     * [early] (on the brain's thread) as soon as it is; the answer's [BrainAnswer.Said.spoken] is what was handed on. A brain that
     * cannot stream answers whole.
     */
    fun ask(facts: BrainFacts, said: String, nowMs: Long, early: (BrainReply) -> Unit): BrainAnswer = ask(facts, said, nowMs)
    fun report(first: BrainAnswer.Said, happened: String): BrainReply?
    /**
     * The first answer claimed an action but sent no command ([dev.kuntal.cockpit.voice.core.MegClaims.claims]): asked again with
     * a note that nothing was done, it may act now. [BrainAnswer.Empty] for a brain that cannot ask again.
     */
    fun again(first: BrainAnswer.Said): BrainAnswer = BrainAnswer.Empty
    fun remember(said: String, meg: String, nowMs: Long)
    fun cancel()
    /** The turn waited as long as it may: a [cancel] that knows nobody chose it, so a line that gave no answer at all can rest. */
    fun gaveUp() = cancel()
}

/** Fakes for tests; null parts are the Android ones. */
class MegParts(
    val ears: Ears? = null,
    val mouth: Mouth? = null,
    val wake: WakeEar? = null,
    val brain: Brain? = null,
    /** Screen control's parts (the accessibility service, its step model); null: the unit's own. */
    val screen: ScreenParts? = null,
    /** Whether the unit has internet (for what she says when the map could not look a place up). Before [inCall], which tests pass last. */
    val online: (() -> Boolean)? = null,
    /** Work done once soon after the start, off the main thread, so the first command does not wait for it. */
    val warm: () -> Unit = GrammarWarm::run,
    val inCall: (() -> Boolean)? = null,
)
