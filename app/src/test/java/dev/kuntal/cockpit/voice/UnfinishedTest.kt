package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Unfinished
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner's report: a pause of a second or two in the middle of a sentence ended it, and Meg acted on half. */
class UnfinishedTest {
    /** A price said last ends a fill-up; without one the "ka" still waits for the rest. */
    @Test fun aFillUpEndingInItsPriceIsFinished() {
        listOf("umm 30 litre petrol dalwaya 3200 ka", "30 litre petrol dalwaya 3200 ka").forEach { assertFalse(it, Unfinished.isUnfinished(it)) }
        assertTrue(Unfinished.isUnfinished("petrol dalwaya 30 litre ka"))
    }

    @Test fun aSentenceStoppedToThinkIsUnfinished() {
        listOf(
            "set the destination", "Hey Meg, set the destination to", "navigate to", "take me to the", "call", "call Mom and",
            "play some", "remind me to", "message Rahul that the", "send a message", "find a petrol pump near", "Phoenix tak",
            "Rahul ko", "set destination", "start navigation", "remember that",
            "tell Rahul", "tell the doctor",
        ).forEach { assertTrue(it, Unfinished.isUnfinished(it)) }
    }

    @Test fun aCompleteCommandOrQuestionDoesNotWait() {
        listOf(
            "volume up", "navigate to Indiranagar", "set destination Indiranagar", "play", "pause", "next song", "what's the time",
            "forget that", "call Mom", "tell me a joke", "how's the car", "take me home", "stop navigation", "tell the doctor I am late", "", "   ", "Phoenix chalo",
        ).forEach { assertFalse(it, Unfinished.isUnfinished(it)) }
    }

    /** The "on" and "aur" that end a command, not a sentence that goes on. */
    @Test fun aSwitchSaidWithOnLastIsFinished() {
        listOf("turn bluetooth on", "wifi on", "turn the sound on", "night mode on", "shuffle on", "screen control on", "turn traffic on",
            "turn the music on", "kitna time aur").forEach { assertFalse(it, Unfinished.isUnfinished(it)) }
        listOf("play music on", "navigate to indiranagar on", "call mom on", "gaana aur").forEach { assertTrue(it, Unfinished.isUnfinished(it)) }
    }
}
