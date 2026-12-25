package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.Unfinished

/** What the recogniser made of the first [audioMs] of a listen: the words, and where in the audio the last of them ended. */
data class Heard(val text: String, val lastWordMs: Int, val audioMs: Int)

/**
 * Decides, answer by answer, whether the driver has finished ([Next.Done]), nothing is being said ([Next.Nothing]), or when to ask
 * again ([Next.At], in ms of audio). Pure: the only clock is the length of the audio, so slow answers cannot end a sentence early.
 *
 * Silence is measured from the last word, not from the loudness: over road noise and music it never gets quiet. How much of it ends
 * the sentence depends on the words ([waitMs]). A recogniser sometimes stretches the last word over the noise after it, so the same
 * words heard again that much later count as well.
 */
class SentenceEnd(private val startMs: Int = 0) {
    sealed interface Next {
        /** [ifQuiet]: the sentence is complete then if nothing was said since its last word ([Hush]); no need to ask again. */
        data class At(val audioMs: Int, val ifQuiet: Heard? = null) : Next
        data class Done(val text: String) : Next
        data object Nothing : Next
    }

    private var words = ""
    private var sameSinceMs = 0

    fun hear(h: Heard): Next {
        // "Can you", "Please", "Umm" normalise to nothing: as they were said, or a sentence just begun would look like the silence before it
        val now = LocalGrammar.normalize(h.text).ifEmpty { h.text.trim().lowercase() }
        if (now != words) { words = now; sameSinceMs = h.audioMs }
        if (h.text.isBlank()) return if (h.audioMs - startMs >= NOTHING_MS) Next.Nothing else Next.At(h.audioMs + STEP_MS)
        val quietSince = minOf(h.lastWordMs, sameSinceMs)
        val wait = waitMs(h.text)
        return when {
            h.audioMs - quietSince >= wait || h.audioMs - startMs >= LONGEST_MS -> Next.Done(h.text)
            // Once they are quiet the next answer that matters is the one that can end it; until then, often enough for live words, and
            // sooner for a sentence that may end sooner.
            else -> later(h, quietSince, wait)
        }
    }

    private fun later(h: Heard, quietSince: Int, wait: Int): Next.At {
        val end = quietSince + wait
        val settled = h.audioMs - h.lastWordMs >= SETTLED_MS
        val step = if (h.audioMs - quietSince >= PAUSE_MS) LONGEST_STEP_MS else STEP_MS
        val at = end.coerceIn(h.audioMs + SHORTEST_STEP_MS, h.audioMs + step)
        return Next.At(at, h.takeIf { settled && at >= end })
    }

    companion object {
        /**
         * The silence that ends a sentence. "Next song" can only be that, so it does not wait long; a sentence with a name or free
         * words may go on ("navigate to MG Road ... metro station"); one that stops half-way ([Unfinished]) waits for the rest.
         */
        fun waitMs(text: String): Int = when {
            hangs(text) -> UNFINISHED_MS
            isWhole(text) -> WHOLE_MS
            isScrap(text) -> SCRAP_MS
            else -> OPEN_MS
        }

        /** [Unfinished], and the ways a pause was heard in the bench: "set the destination too …", "mujhe jaana hai …". */
        private fun hangs(text: String): Boolean {
            val s = LocalGrammar.normalize(text)
            return Unfinished.isUnfinished(text) || s in NO_PLACE_YET || (s.endsWith(" too") && LocalGrammar.parse(text)?.command is MegCommand.Navigate)
        }

        /** A word or two that mean nothing by themselves are the start of a sentence, often misheard for being so short ("Rahul go …"). */
        private fun isScrap(text: String): Boolean {
            val s = LocalGrammar.normalize(text)
            return s.count { it == ' ' } < SCRAP_WORDS && LocalGrammar.parse(text) == null && LocalGrammar.parseAnswer(text) == null
        }

        private val NO_PLACE_YET = setOf(
            "mujhe jaana hai", "mujhe jana hai", "jaana hai", "jana hai", "le chalo", "mujhe le chalo", "play song", "play a song by",
        )

        /**
         * A sure command: the grammar has all of it, and it carries no name or free words that could go on ("navigate to MG Road" ...
         * "metro station"). Never one word alone: "stop", "play" and "next" are also how longer ones begin, and "Navigation" was what the
         * first second of "Navigate to Marathahalli" came out as.
         */
        private fun isWhole(text: String): Boolean {
            if (' ' !in LocalGrammar.normalize(text)) return false
            return LocalGrammar.parse(text)?.command?.let(::isSure) == true
        }

        private fun isSure(c: MegCommand): Boolean = when (c) {
            is MegCommand.Multi -> c.parts.all(::isSure)
            is MegCommand.Navigate -> c.query == "home"
            is MegCommand.Close -> c.what !is CloseWhat.App
            is MegCommand.ShowApp -> c.pkg != TaskSpecs.YOUTUBE            // "open YouTube" ... "Music"
            is MegCommand.Media -> c.op != MediaOp.Play
            is MegCommand.Volume, is MegCommand.Mute, is MegCommand.Control, is MegCommand.OpenScreen, is MegCommand.OpenSettings,
            is MegCommand.CarQuery, is MegCommand.Clock, is MegCommand.TripAsk, is MegCommand.MediaQuery,
            is MegCommand.Cockpit, is MegCommand.SetPref, is MegCommand.ResetTrip,
            MegCommand.StopNavigation, MegCommand.FuelReport, MegCommand.CarHealth, MegCommand.ServiceReport, MegCommand.DriveReport,
            MegCommand.Identity, MegCommand.ReadScreen -> true
            else -> false
        }

        /** Whether [h] can stand as the whole sentence when no further answer will come: words that say something, and a pause after them. */
        fun usable(h: Heard): Boolean = h.text.isNotBlank() && !hangs(h.text) && h.audioMs - h.lastWordMs >= PAUSE_MS

        const val STEP_MS = 600                     // new audio between two answers while the driver talks
        const val FIRST_MS = 800                    // audio before the first: shorter bits are guessed at ("Navigate" came as "Nothing")
        const val NOTHING_MS = 6_000                // no word at all in this long: nobody is talking to her
        const val WHOLE_MS = 500
        const val OPEN_MS = 1_400
        const val SCRAP_MS = 2_200
        const val UNFINISHED_MS = 3_000
        const val LONGEST_MS = 25_000               // under TurnDeadline.LISTEN_CAP_MS, so a long dictation is used, not thrown away
        private const val SCRAP_WORDS = 2
        private const val PAUSE_MS = 300
        private const val SETTLED_MS = 250          // sound after the last word: enough that the word was heard whole
        private const val SHORTEST_STEP_MS = 200
        private const val LONGEST_STEP_MS = 1_200   // still watching during a long wait: the words after it show without a delay
    }
}
