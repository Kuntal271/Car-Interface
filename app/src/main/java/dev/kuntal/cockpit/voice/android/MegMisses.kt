package dev.kuntal.cockpit.voice.android

import android.os.SystemClock
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.speech.HearingTalk

/** A listen that brought no words: whether she says why, asks once more, or closes without a word. One per [MegController]. Main thread. */
internal class MegMisses(private val life: MegTurnLife, private val turn: Turn) {
    interface Turn {
        val lang: Lang
        /** Someone surely spoke to her: a tap or the key, or an answer to her question; not a wake by voice, which may be a mistake. */
        val asked: Boolean
        /** The microphone opens again, for the same question if there is one. */
        fun listenAgain()
        /** Asks for the microphone's permission; what she says about it. */
        fun microphone(): String
    }

    private val talk = HearingTalk()
    private var misses = 0

    /** A new turn, or words were heard. */
    fun none() { misses = 0 }

    fun missed(code: Int) {
        val lang = turn.lang
        val quiet = code in QUIET
        when {
            code == Ears.NO_LANGUAGE -> talk.noLanguage(lang, turn.asked)?.let { life.finishWith("", it, lang, keep = false) } ?: life.ended()
            code == Ears.LOST_WORDS && lostWords() -> Unit
            code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> life.finishWith("", turn.microphone(), lang)
            // A wake by voice that heard nothing usable was most likely not for her: no "I couldn't hear you" out of the blue.
            !turn.asked -> life.ended()
            quiet && misses == 0 -> askAgain(talk.didntCatch(Replies(lang).didntCatch(), lang))
            quiet -> life.ended()
            else -> life.finishWith("", Replies(lang).couldntHear(), lang)       // the recogniser failed: not a grammar miss
        }
    }

    /** Says [says] and listens once more. */
    private fun askAgain(says: String) {
        misses++
        life.show(MegUi.Speaking("", says))
        val t = life.turn                                            // a cancel or barge-in while she says it must not reopen the mic
        life.speaker.speak(says, turn.lang, Mood.Sorry) { life.main.post { if (t == life.turn) turn.listenAgain() } }
    }

    /**
     * The connection went while the driver spoke, "Hey Meg, next song" included: she used to close without a sound. Said once and the
     * microphone opened again; soon after that, a wake by voice only gets it as a caption ([HearingTalk.saysLost]). False: an ordinary
     * miss (the second in this turn, or someone who tapped her and was told already).
     */
    private fun lostWords(): Boolean {
        if (misses > 0) return false
        val says = talk.lostWords(turn.lang)
        if (talk.saysLost(SystemClock.elapsedRealtime())) { askAgain(says); return true }
        if (turn.asked) return false
        life.show(MegUi.Speaking("", says))
        return life.lingerThenClose(life.turn)
    }

    private companion object {
        /** Nothing was heard: no failure of the recogniser's. */
        val QUIET = setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, Ears.LOST_WORDS)
    }
}
