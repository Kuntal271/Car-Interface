package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Settings > Meg is told while the microphone is refused, and how the tries thin out ([WakeStatus], [SilencedMic]). */
class WakeStatusTest {
    private val told = mutableListOf<String>()
    private val s = WakeStatus { told += it }
    private val shown get() = s.check.value

    /** One round with a microphone Android has silenced: opened, two seconds of zeros, the reason. Returns the wait before the next. */
    private fun silentRound(): Long {
        s.opened()
        val mic = SilencedMic()
        var reads = 0
        while (true) {
            if (mic.firstSound(0)) s.heard()
            if (mic.silenced(0, READ)) break
            reads++
        }
        assertEquals(9, reads)
        s.micFailed(SilencedMic.STATUS)
        return s.retryMs()
    }

    @Test fun aSilencedMicrophoneIsSaidSoAndTriedLessAndLess() {
        assertEquals(listOf(2_000L, 5_000L, 15_000L, 60_000L, 60_000L), List(5) {
            silentRound().also {
                assertTrue(shown.state(), shown.state().startsWith("Microphone silenced"))
                assertFalse("Try again shows", shown.listening)
            }
        })
        s.opened()
        assertFalse("opened again proves nothing", shown.listening)
        assertEquals("the reason all through, never Listening in between", 1, told.count { it == "listening" })
    }

    @Test fun theFirstRealSoundEndsIt() {
        silentRound(); silentRound()
        s.opened()
        val mic = SilencedMic()
        assertFalse(mic.firstSound(0))
        assertTrue(mic.firstSound(3))
        assertFalse("told once", mic.firstSound(900))
        s.heard()
        assertTrue(shown.listening)
        assertEquals("the waits start over", 2_000L, s.retryMs())
    }

    @Test fun theMeterRestsWhenSheDoesNotListen() {
        s.opened()
        s.check.value = shown.copy(level = 7)
        s.micFailed("mic busy: the microphone may be in use")
        assertEquals(0, shown.level)
        assertEquals("Another app is using the microphone: trying again", shown.state())
    }

    private companion object { const val READ = 3_200 }
}
