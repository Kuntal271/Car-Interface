package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.AudioRing
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.ReplyGate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meg answered talk that was not for her: after a wake by voice she now answers only what she can act on. */
class ReplyGateTest {
    private fun voice(text: String) = ReplyGate.replies(byVoice = true, answering = false, text, LocalGrammar.parse(text)?.command)

    @Test fun commandsAfterAVoiceWakeAreAnswered() {
        for (line in listOf("volume ten", "play some music", "navigate home", "call mom", "next song", "open settings")) {
            assertTrue(line, voice(line))
        }
    }

    @Test fun chatterAfterAVoiceWakeIsIgnored() {
        for (line in listOf("so I told him that was not the plan", "what time did you say", "haha yes exactly", "")) {
            assertFalse(line, voice(line))
        }
    }

    @Test fun aLongStretchOfTalkIsNotACommandEvenIfItContainsOne() {
        val long = "and then he said we should play some music on the way but nobody wanted to because the traffic was terrible today"
        assertFalse(voice(long))
    }

    @Test fun aTapOrAnAnswerAlwaysGetsAReply() {
        assertTrue(ReplyGate.replies(byVoice = false, answering = false, "blah blah", null))
        assertTrue(ReplyGate.replies(byVoice = true, answering = true, "blah blah", null))
        assertTrue(ReplyGate.asksAgain(byVoice = false, answering = false))
        assertTrue(ReplyGate.asksAgain(byVoice = true, answering = true))
        assertFalse(ReplyGate.asksAgain(byVoice = true, answering = false))
    }

    @Test fun audioRingKeepsTheNewestSamplesOldestFirst() {
        val ring = AudioRing(4)
        assertEquals(0, ring.snapshot().size)
        ring.add(shortArrayOf(1, 2, 3), 3)
        assertArrayEquals(shortArrayOf(1, 2, 3), ring.snapshot())
        ring.add(shortArrayOf(4, 5, 6, 9), 3)                     // only the first n count
        assertArrayEquals(shortArrayOf(3, 4, 5, 6), ring.snapshot())
        ring.add(shortArrayOf(7, 8, 9, 10, 11, 12), 6)            // more than fits: the newest
        assertArrayEquals(shortArrayOf(9, 10, 11, 12), ring.snapshot())
        ring.clear()
        assertEquals(0, ring.snapshot().size)
    }
}
