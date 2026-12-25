package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.Voice
import dev.kuntal.cockpit.source.CockpitAudio
import dev.kuntal.cockpit.testing.FakeTts
import dev.kuntal.cockpit.voice.core.CloudVoice
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.time.Duration

/** Her real speaker with the real arbiter: a line asked for while another sounds is spoken after it, and every line ends exactly once. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [FakeTts::class])
class MegSpeakerTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var audio: AudioArbiter
    private val ended = mutableListOf<String>()
    private val engine get() = FakeTts.built.last()

    @Before fun setUp() {
        CockpitAudio.reset()
        FakeTts.built.clear()
        audio = CockpitAudio.of(ctx)
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun MegSpeaker.say(text: String) = speak(text, Lang.En, Mood.Warm) { ended += text }
    private fun ready() = MegSpeaker(ctx).also { it.prepare(); engine.starts(); idle() }

    @Test fun theAnswerWaitsForTheHoldingLineAndIsSpoken() {
        val s = ready()
        s.say("Looking up Airport.")
        s.say("Starting navigation to Airport")
        assertEquals("not cut off", listOf("Looking up Airport."), engine.said)
        engine.ends(); idle()
        assertEquals("only the line that ended is over", listOf("Looking up Airport."), ended)
        assertEquals(listOf("Looking up Airport.", "Starting navigation to Airport"), engine.said)
        engine.ends(0); idle()
        assertEquals("a late second end of the first is not the second's", 1, ended.size)
        engine.ends(); idle()
        assertEquals(listOf("Looking up Airport.", "Starting navigation to Airport"), ended)
        assertNull(audio.playing)
    }

    @Test fun stopEndsTheLineThatSoundsAndTheOneThatWaitsOnce() {
        val s = ready()
        s.say("one"); s.say("two")
        s.stop()
        engine.ends(); idle()
        s.stop()
        assertEquals(listOf("one", "two"), ended)
        assertNull(audio.playing)
        s.say("three")
        assertEquals("the next turn speaks", listOf("one", "three"), engine.said)
    }

    @Test fun aPromptThatCutsInIsFollowedByHerSentenceAgain() {
        val s = ready()
        s.say("a long story")
        val now = AudioArbiter.Part(Voice.Nav, urgent = true, play = {})
        audio.say(now)
        engine.ends(); idle()                                  // the engine's end of the cut sentence comes late
        assertEquals(emptyList<String>(), ended)
        audio.done(now)
        assertEquals(listOf("a long story", "a long story"), engine.said)
        engine.ends(); idle()
        assertEquals(listOf("a long story"), ended)
    }

    @Test fun anEngineThatDiedIsReplacedAndTheLineIsSaidOnce() {
        val s = ready()
        val dead = engine.apply { refuses = true }
        s.say("Coolant is hot, stop now")
        assertEquals(2, FakeTts.built.size)
        assertTrue(dead.isShutdown)
        assertEquals(emptyList<String>(), ended)
        engine.starts(); idle()
        assertEquals(listOf("Coolant is hot, stop now"), engine.said)
        engine.ends(); idle()
        assertEquals(listOf("Coolant is hot, stop now"), ended)
        assertNull(audio.playing)
    }

    @Test fun aLineTheNewEngineRefusesTooEndsOnce() {
        val s = ready()
        engine.refuses = true
        s.say("Hello")
        engine.refuses = true
        engine.starts(); idle(20_000)
        assertEquals("no third try", 2, FakeTts.built.size)
        assertEquals(listOf("Hello"), ended)
        assertNull(audio.playing)
    }

    /** The cloud voice hangs on the holding line, and the answer comes meanwhile: the answer is said, by the phone's voice. */
    @Test fun aCloudVoiceThatFailsOnTheFirstLineStillLeavesTheSecondSpoken() = ServerSocket(0).use { silent ->
        var cloud: Pair<String, CloudVoice>? = "k" to CloudVoices.ALL.first()
        val why = mutableListOf<String?>()
        val s = MegSpeaker(ctx, { cloud }, { why += it; cloud = null }) { CloudSpeech(it, "http://127.0.0.1:${silent.localPort}", firstSoundMs = 300) }
        s.prepare(); engine.starts(); idle()
        s.say("Looking up Airport.")
        s.say("Starting navigation to Airport")
        val until = System.nanoTime() + 10_000_000_000L
        while (engine.said.isEmpty() && System.nanoTime() < until) { Thread.sleep(20); idle(20) }
        assertEquals("asked of the cloud once", listOf<String?>("Timeout"), why)
        assertEquals("the holding line is stale by now", listOf("Starting navigation to Airport"), engine.said)
        assertEquals(listOf("Looking up Airport."), ended)
        engine.ends(); idle()
        assertEquals(listOf("Looking up Airport.", "Starting navigation to Airport"), ended)
        assertNull(audio.playing)
    }
}
