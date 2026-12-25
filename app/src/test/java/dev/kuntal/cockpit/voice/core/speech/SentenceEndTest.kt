package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.speech.SentenceEnd.Next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a sentence is over, from answers as they came in the bench: (words, end of the last word, length of the audio), in ms. */
class SentenceEndTest {
    private fun hear(vararg h: Heard, startMs: Int = 0): List<Next> = SentenceEnd(startMs).let { e -> h.map(e::hear) }

    @Test fun aNamedPlaceWaitsForMoreAndThenEnds() {
        val said = "Navigate to Indiranagar."
        val r = hear(Heard("Navigate", 760, 800), Heard("Navigate to", 1_280, 1_400), Heard(said, 1_820, 2_000), Heard(said, 1_820, 2_600), Heard(said, 1_820, 3_400))
        assertEquals(Next.At(1_400), r[0])
        assertEquals(Next.At(2_600), r[2])
        assertEquals("it can end 1.4 s after the last word, without asking if it stays quiet", Next.At(3_220, Heard(said, 1_820, 2_600)), r[3])
        assertEquals("the last word may still be cut off: asked again", null, (r[2] as Next.At).ifQuiet)
        assertEquals(Next.Done(said), r[4])
    }

    @Test fun aWholeCommandDoesNotWaitLong() {
        assertEquals(Next.Done("Next song."), hear(Heard("Next song.", 900, 1_000), Heard("Next song.", 900, 1_420)).last())
        assertTrue(SentenceEnd.waitMs("volume 12") < SentenceEnd.waitMs("navigate to MG Road"))
    }

    /** Nothing can follow these; a name, or the first word of a longer command, may go on. */
    @Test fun onlySureCommandsEndSoon() {
        listOf("volume up", "go back", "navigate home", "ghar chalo", "gaana badlo", "stop navigation", "next song and volume up", "kitna petrol bacha hai").forEach {
            assertEquals(it, SentenceEnd.WHOLE_MS, SentenceEnd.waitMs(it))
        }
        listOf("navigate to MG Road", "call Rahul", "play Kesariya", "remember I parked on level 3", "play", "stop", "next song and call Rahul").forEach {
            assertTrue(it, SentenceEnd.waitMs(it) >= SentenceEnd.OPEN_MS)
        }
    }

    @Test fun halfASentenceWaitsForTheRest() {
        listOf("Set the destination to", "Set the destination too.", "Call", "mujhe jaana hai", "Rahul ko", "Tell Priyanka", "play song").forEach {
            assertEquals(it, SentenceEnd.UNFINISHED_MS, SentenceEnd.waitMs(it))
        }
        assertEquals("two words that mean nothing yet", SentenceEnd.SCRAP_MS, SentenceEnd.waitMs("Rahul go"))
        assertEquals("a yes is an answer", SentenceEnd.OPEN_MS, SentenceEnd.waitMs("haan"))
    }

    /** Noise made the recogniser stretch the last word on and on: the same words, heard again long enough later, are the sentence. */
    @Test fun aStretchedLastWordDoesNotKeepHerWaiting() {
        val s = "Go back 10 seconds."
        assertEquals(Next.Done(s), hear(Heard(s, 1_900, 2_000), Heard(s, 2_500, 2_600), Heard(s, 3_100, 3_200)).last())
    }

    @Test fun newWordsStartTheWaitAgain() {
        val r = hear(Heard("Navigate to the airport", 1_500, 1_600), Heard("Navigate to the airport and call Rahul", 2_700, 2_800))
        assertEquals(Next.At(3_400), r[1])
    }

    @Test fun nobodyTalkingEndsWithoutWords() {
        assertEquals(Next.Nothing, hear(Heard("", 0, 6_000)).last())
        assertEquals("counted from when she was called", Next.At(7_000), hear(Heard("", 0, 6_400), startMs = 1_600).last())
    }

    @Test fun aSentenceThatNeverEndsIsUsedAtTheLimit() {
        assertEquals(Next.Done("and then and"), hear(Heard("and then and", 24_990, 25_000)).last())
    }

    @Test fun onlyAFinishedSentenceIsUsedWhenTheServiceIsLost() {
        assertTrue(SentenceEnd.usable(Heard("Next song", 900, 1_400)))
        assertTrue(!SentenceEnd.usable(Heard("Next song", 900, 1_000)))            // she may still be talking
        assertTrue(!SentenceEnd.usable(Heard("Navigate to", 900, 2_000)))
        assertTrue(!SentenceEnd.usable(Heard("", 0, 2_000)))
    }

    /** Whatever comes, the next question is about more audio than the last, so the asking always ends. */
    @Test fun alwaysMovesForward() {
        val rnd = java.util.Random(3)
        val words = listOf("", "call", "next song", "navigate to the", "गाना", "play kesariya", "haan")
        repeat(2_000) {
            val e = SentenceEnd()
            var at = SentenceEnd.FIRST_MS
            var rounds = 0
            while (true) {
                val n = e.hear(Heard(words[rnd.nextInt(words.size)], rnd.nextInt(at + 500), at))
                if (n !is Next.At) break
                assertTrue(n.audioMs > at)
                at = n.audioMs
                assertTrue(++rounds < 200)
            }
        }
    }

    /** "Hey Meg, can you ... play Arijit Singh": the grammar drops "can you", which left the same nothing as the silence before it. */
    @Test fun aPoliteOpeningIsNotTheWholeSentence() {
        for (s in listOf("Can you", "Please", "Umm", "So", "I want to")) {
            assertTrue(s, hear(Heard(s, 2_250, 2_300), startMs = 1_500).last() is Next.At)
            assertTrue("$s, after a silence", hear(Heard("", 0, 2_400), Heard(s, 2_950, 3_000), startMs = 1_600).last() is Next.At)
            assertEquals("$s and nothing more", Next.Done(s), hear(Heard(s, 2_250, 2_300), Heard(s, 2_250, 4_500), startMs = 1_500).last())
        }
        val all = "Can you play Arijit Singh"
        val r = hear(Heard("Can you", 2_250, 2_300), Heard(all, 3_600, 3_700), Heard(all, 3_600, 5_100), startMs = 1_500)
        assertTrue(r[1] is Next.At)
        assertEquals(Next.Done(all), r[2])
    }

    @Test fun aSwitchSaidWithOnLastIsWhole() = assertEquals(SentenceEnd.WHOLE_MS, SentenceEnd.waitMs("wifi on"))
}
