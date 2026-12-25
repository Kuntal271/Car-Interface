package dev.kuntal.cockpit.source

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.OtherApp
import dev.kuntal.cockpit.data.Voice
import dev.kuntal.cockpit.testing.FakeTts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration
import java.util.Locale

/** The directions' speech engine when it starts late, never, or dies under way: a direction is said once or given up, and holds nobody else. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [FakeTts::class])
class NavEngineTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var audio: AudioArbiter
    private lateinit var nav: TtsNavSpeaker
    private val meg = mutableListOf<String>()

    @Before fun setUp() {
        CockpitAudio.reset()
        FakeTts.built.clear()
        audio = CockpitAudio.of(ctx)
        nav = TtsNavSpeaker(ctx)
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val engine get() = FakeTts.built.last()
    private fun started(): FakeTts { nav.say("In 300 metres, turn left"); engine.starts(); idle(); return engine }

    @Test fun theLanguageIsSetOnlyWhenItChanges() {
        ShadowTextToSpeech.addLanguageAvailability(Locale("hi", "IN"))
        val e = started()
        e.ends(); idle()
        nav.say("Turn left"); e.ends(); idle()
        assertEquals(listOf("In 300 metres, turn left", "Turn left"), e.said)
        assertEquals("once for two English lines", 1, e.languages.size)
        nav.lang(hinglish = true)
        nav.say("300 metre mein left"); e.ends(); idle()
        nav.say("Left lijiye"); e.ends(); idle()
        assertEquals(2, e.languages.size)
        assertEquals("hi", e.languages.last().language)
        nav.shutdown()
        started()
        assertEquals("a new engine is told again", 1, engine.languages.size)
    }

    @Test fun anEngineThatNeverStartsHoldsNeitherMegNorTheMusic() {
        nav.say("In 300 metres, turn left")
        val dead = engine
        assertFalse(nav.failed.value)
        idle(9_000)
        assertTrue("the map can say why no direction is heard", nav.failed.value)
        val m = AudioArbiter.Part(Voice.Meg, play = { meg += "You're over 100" })
        audio.say(m)
        assertEquals(1, meg.size)
        audio.done(m)
        idle(AudioArbiter.LINGER_MS + 50)
        assertFalse("the music comes back", audio.holds)
        dead.starts(); idle()
        assertEquals("far too late", emptyList<String>(), dead.said)
        nav.say("Turn left")
        assertEquals("the next line tries a new engine", 2, FakeTts.built.size)
        engine.starts(); idle()
        assertEquals(listOf("Turn left"), engine.said)
        assertFalse(nav.failed.value)
    }

    @Test fun anEngineThatDiedIsReplacedAndTheLineIsSaidOnce() {
        val first = started()
        first.ends(); idle()
        first.refuses = true
        nav.say("Turn left")
        assertEquals(2, FakeTts.built.size)
        assertTrue(first.isShutdown)
        engine.starts(); idle()
        assertEquals(listOf("Turn left"), engine.said)
        assertEquals("still its turn to speak", Voice.Nav, audio.playing)
        engine.ends(); idle()
        assertNull(audio.playing)
        assertFalse(nav.failed.value)
    }

    @Test fun aLineTheNewEngineRefusesTooIsOver() {
        val first = started()
        first.ends(); idle()
        first.refuses = true
        nav.say("Turn left")
        engine.refuses = true
        engine.starts(); idle()
        assertEquals("no third try", 2, FakeTts.built.size)
        assertNull(audio.playing)
        assertTrue(nav.failed.value)
    }

    @Test fun aTurnThatWentByWhileTheEngineStartedIsNotSaid() {
        var ahead = true
        nav.say("Turn left", urgent = true, fresh = { ahead })
        ahead = false
        engine.starts(); idle()
        assertEquals(emptyList<String>(), engine.said)
        assertNull(audio.playing)
    }

    /** Another assistant takes the sound while the engine starts: the direction waits for it, it does not start over it. */
    @Test fun aLinePausedWhileTheEngineStartsWaitsForTheOtherApp() {
        nav.say("Turn left")
        audio.other(OtherApp.Pause)
        engine.starts(); idle()
        assertEquals(emptyList<String>(), engine.said)
        audio.other(OtherApp.Gain)
        assertEquals(listOf("Turn left"), engine.said)
    }

    /** "Call Mom": the call takes the sound for a moment, then closes Meg's turn. The direction behind her is not said to Mom. */
    @Test fun aLineThatWaitedBehindMegIsNotSaidIntoACall() {
        val e = started()
        e.ends(); idle()
        audio.say(AudioArbiter.Part(Voice.Meg, play = { meg += "Calling Mom" }))
        nav.say("In 300 metres, turn right")
        audio.other(OtherApp.Pause)
        mode(AudioManager.MODE_IN_CALL)
        audio.drop(Voice.Meg)
        idle()
        assertEquals("only the line before the call", listOf("In 300 metres, turn left"), e.said)
        assertNull(audio.playing)
        idle(AudioArbiter.LINGER_MS + 50)
        assertFalse(audio.holds)
        mode(AudioManager.MODE_NORMAL)
        nav.say("Turn right")
        assertEquals("heard again after the call", "Turn right", e.said.last())
    }

    @Test fun aLineWhoseEngineStartsInACallIsNotSaid() {
        nav.say("In 300 metres, turn left")
        mode(AudioManager.MODE_IN_COMMUNICATION)
        engine.starts(); idle()
        assertEquals(emptyList<String>(), engine.said)
        assertNull(audio.playing)
        assertFalse(nav.failed.value)
    }

    private fun mode(m: Int) { ctx.getSystemService(AudioManager::class.java).mode = m }
}
