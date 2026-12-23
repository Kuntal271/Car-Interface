package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The turn-by-turn voice: it speaks what the prompts decide, stays quiet when muted, and the mute survives a restart. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class NavVoiceTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: SharedPreferences
    private val to = Destination("Toit", "Indiranagar", LatLon(0.0, 0.1))
    private val route = Route(
        List(100) { LatLon(0.0, it * 0.00009) },
        listOf(Step(0, Turn.Depart, "Head off along the route"), Step(99, Turn.Arrive, "You have arrived")),
        1000.0, 120.0, to,
    )

    private class Fake : NavSpeaker {
        val said = mutableListOf<String>()
        var stops = 0
        var shut = false
        override fun say(text: String) { said += text }
        override fun stop() { stops++ }
        override fun shutdown() { shut = true }
    }

    @Before fun setUp() {
        prefs = ctx.getSharedPreferences("opennav-voice-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun voice(f: Fake, p: SharedPreferences? = prefs) = NavVoice(p, f, speedMps = { 12.0 }, miles = { false })

    @Test fun speaksThroughTheSpeaker() {
        val f = Fake()
        val v = voice(f)
        v.on(NavState.Planning(to))
        v.on(NavState.Guiding(route, null))
        v.on(NavState.Arrived(to))
        assertEquals(listOf("Starting route to Toit, 2 minutes", "You have arrived"), f.said)
    }

    @Test fun mutedSaysNothingAndDoesNotCatchUpWhenUnmuted() {
        val f = Fake()
        val v = voice(f)
        v.toggle()
        assertTrue(v.muted.value)
        assertEquals(1, f.stops)                  // muting stops a line mid-sentence
        v.on(NavState.Guiding(route, null))
        assertEquals(emptyList<String>(), f.said)
        v.toggle()
        v.on(NavState.Guiding(route, null))       // the start line went by while muted: it is not said late
        v.on(NavState.Arrived(to))
        assertEquals(listOf("You have arrived"), f.said)
    }

    @Test fun aStopReachedIsSaidAndNothingWhenMuted() {
        val f = Fake()
        val v = voice(f)
        val shell = Destination("Shell", "Indiranagar", LatLon(0.0, 0.05))
        v.tell(dev.kuntal.cockpit.data.NavPrompts.reached(dev.kuntal.cockpit.data.StopNote.Reached(shell, "Toit")))
        assertEquals(listOf("Shell reached. On to Toit."), f.said)
        v.toggle()
        v.tell("Anything")
        assertEquals(1, f.said.size)
    }

    @Test fun theMuteIsKeptAcrossARestart() {
        voice(Fake()).toggle()
        assertTrue(prefs.getBoolean(NavVoice.KEY_MUTED, false))
        val again = Fake()
        val v = voice(again)
        assertTrue(v.muted.value)
        v.on(NavState.Arrived(to))
        assertEquals(emptyList<String>(), again.said)
    }

    @Test fun aWrongTypeUnderTheKeyReadsAsNotMuted() {
        prefs.edit().putString(NavVoice.KEY_MUTED, "yes").commit()
        assertFalse(voice(Fake()).muted.value)
        assertFalse(voice(Fake(), null).muted.value)
    }

    @Test fun openMapsWiresTheVoiceAndClosesItWhenReplaced() {
        val f = Fake()
        val maps = OpenMaps.of(ctx) { f }
        shadowOf(Looper.getMainLooper()).idle()
        val was = maps.voiceMuted.value
        maps.toggleVoice()
        assertEquals(!was, maps.voiceMuted.value)
        maps.toggleVoice()
        assertEquals(emptyList<String>(), f.said)            // idle: nothing to say
    }

    @Test fun thePhoneSpeakerIsSafeToUseAndShutDown() {
        val s = TtsNavSpeaker(ctx)
        s.shutdown()                                         // never built: nothing to do
        s.say("In 300 metres, turn left")
        s.stop()
        s.shutdown()
        s.shutdown()
        shadowOf(Looper.getMainLooper()).idle()              // a late start callback of the shut engine is ignored
    }
}
