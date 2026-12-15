package dev.kuntal.cockpit.voice.android

import android.os.Bundle
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration

/**
 * The owner's report: a pause of a second or two ended what Meg heard. The recogniser waits longer for the end now, and a sentence
 * stopped in the middle ("set the destination to … Indiranagar") keeps the microphone open for the rest, read as one sentence.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class SpeechInputTest {
    private val ears = SpeechInput(ApplicationProvider.getApplicationContext())
    private val partials = mutableListOf<String>()
    private val finals = mutableListOf<String>()
    private val errors = mutableListOf<Int>()

    @Before fun setUp() { ShadowSpeechRecognizer.reset() }
    @After fun tearDown() { ears.stop() }

    private fun listen() = ears.listen({ partials += it }, { finals += it }, { errors += it })
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun rec(): ShadowSpeechRecognizer = Shadow.extract(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    private fun said(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    @Test fun aCompleteCommandEndsAtOnce() {
        listen(); idle()
        rec().triggerOnResults(said("volume up")); idle()
        assertEquals(listOf("volume up"), finals)
    }

    @Test fun theRecogniserWaitsOneAndAHalfSecondsOfSilence() {
        listen(); idle()
        val i = rec().lastRecognizerIntent
        assertEquals(1_500L, i.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 0))
        assertEquals(1_500L, i.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 0))
    }

    @Test fun aSentenceStoppedInTheMiddleIsHeardToTheEnd() {
        listen(); idle()
        val first = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        rec().triggerOnResults(said("set the destination to")); idle()
        assertTrue("not acted on half a sentence", finals.isEmpty() && errors.isEmpty())
        assertNotSame("listening again for the rest", first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        rec().triggerOnPartialResults(said("Indira")); idle()
        assertEquals("set the destination to Indira", partials.last())
        rec().triggerOnResults(said("Indiranagar")); idle()
        assertEquals(listOf("set the destination to Indiranagar"), finals)
    }

    @Test fun whenTheRestNeverComesWhatWasSaidIsTheSentence() {
        listen(); idle()
        rec().triggerOnResults(said("set the destination")); idle()
        assertTrue(finals.isEmpty())
        idle(3_100)
        assertEquals(listOf("set the destination"), finals)
        assertTrue(errors.isEmpty())
    }

    @Test fun silenceInTheRestKeepsWhatWasSaid() {
        listen(); idle()
        rec().triggerOnResults(said("call")); idle()
        rec().triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertEquals(listOf("call"), finals)
        assertTrue(errors.isEmpty())
    }

    @Test fun atMostTwoPausesAreWaitedFor() {
        listen(); idle()
        rec().triggerOnResults(said("take me to the")); idle()
        rec().triggerOnResults(said("mall on")); idle()
        rec().triggerOnResults(said("the")); idle()
        assertEquals(listOf("take me to the mall on the"), finals)
    }

    @Test fun nothingHeardAtAllIsStillAnError() {
        listen(); idle()
        rec().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH); idle()
        assertEquals(listOf(SpeechRecognizer.ERROR_NO_MATCH), errors)
        assertTrue(finals.isEmpty())
    }
}
