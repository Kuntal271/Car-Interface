package dev.kuntal.cockpit.voice.android.speech

import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.MegTurnTest
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

/** Whole turns in which her ears are the phone's: what the driver is told, and when she keeps quiet. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
@LooperMode(LooperMode.Mode.PAUSED)
class HearingTurnTest {
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val meg = MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, MegTurnTest.FakeWake(), MegTurnTest.FakeBrain()) { false })

    @After fun end() { meg.shutdown(); HearingStatus.set(HearingNow.Online) }

    private fun fail(code: Int, byVoice: Boolean): Int {
        val before = mouth.said.size
        meg.begin(byVoice = byVoice)
        ears.fail(code)
        shadowOf(Looper.getMainLooper()).idle()
        return mouth.said.size - before
    }
    private fun done() { mouth.finish(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)) }

    @Test fun noOfflineLanguageIsSaidInWordsTheFirstTimeSheIsCalled() {
        HearingStatus.set(HearingNow.NoInternet)
        assertEquals("she says it even after Hey Meg", 1, fail(Ears.NO_LANGUAGE, byVoice = true))
        assertTrue(mouth.said.last(), "offline speech language" in mouth.said.last() && "didn't catch" !in mouth.said.last())
        done()
        assertEquals("not again out of the blue", 0, fail(Ears.NO_LANGUAGE, byVoice = true))
        assertEquals(MegUi.Idle, meg.ui.value)
        assertEquals("but whoever taps her is told", 1, fail(Ears.NO_LANGUAGE, byVoice = false))
        done()
        assertEquals("and the turn is over: no microphone that cannot hear", MegUi.Idle, meg.ui.value)
        assertFalse(ears.open)
    }

    @Test fun wordsLostAfterHeyMegAreAskedForAgainOnce() {
        assertEquals(1, fail(Ears.LOST_WORDS, byVoice = true))
        assertEquals("I lost the connection there. Say it again?", mouth.said.last())
        mouth.finish(); shadowOf(Looper.getMainLooper()).idle()
        assertTrue("she listens again", ears.open)
        ears.fail(Ears.LOST_WORDS); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a second loss ends it", MegUi.Idle, meg.ui.value)
        assertEquals("soon after, shown and not said", 0, fail(Ears.LOST_WORDS, byVoice = true))
        assertEquals("I lost the connection there. Say it again?", (meg.ui.value as MegUi.Speaking).says)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertEquals(MegUi.Idle, meg.ui.value)
    }

    /** The answer to her question is lost with the connection: the same question still waits (with team meg's M13). */
    @Test fun anAnswerLostWithTheConnectionKeepsTheQuestion() {
        fun until(what: () -> Boolean) {
            val end = System.currentTimeMillis() + 5_000
            while (!what() && System.currentTimeMillis() < end) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() }
            assertTrue("${mouth.said} ${meg.ui.value}", what())
        }
        meg.begin(byVoice = true)
        ears.hear("remind me to call Rahul")
        until { mouth.said.lastOrNull() == "When?" }
        mouth.finish(); shadowOf(Looper.getMainLooper()).idle()
        ears.fail(Ears.LOST_WORDS); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("I lost the connection there. Say it again?", mouth.said.last())
        mouth.finish(); shadowOf(Looper.getMainLooper()).idle()
        assertTrue("listening for the answer", (meg.ui.value as MegUi.Listening).answering && ears.open)
        ears.hear("in 20 minutes")
        until { mouth.said.last().startsWith("In 20 minutes, at ") }
    }

    @Test fun aMissOnThePhonesEarsCarriesOneHint() {
        HearingStatus.set(HearingNow.NoInternet)
        fail(SpeechRecognizer.ERROR_NO_MATCH, byVoice = false)
        assertTrue(mouth.said.last(), "without internet" in mouth.said.last())
        meg.cancel()
        fail(SpeechRecognizer.ERROR_NO_MATCH, byVoice = false)
        assertFalse(mouth.said.last(), "internet" in mouth.said.last())
        meg.cancel()
        assertEquals("silence after Hey Meg stays silence", 0, fail(SpeechRecognizer.ERROR_NO_MATCH, byVoice = true))
    }
}
