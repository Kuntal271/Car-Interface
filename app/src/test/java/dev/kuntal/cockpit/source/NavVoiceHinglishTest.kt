package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.DirectionsLang
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavHinglish
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.voice.core.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The language of the spoken directions: as the driver last spoke to Meg by default, English or Hinglish by choice, English with no
 * Hindi voice on the unit; the voice is told which, and the choice is kept in Settings.
 */
class NavVoiceHinglishTest {
    private val to = Destination("Toit", "Indiranagar", LatLon(0.0, 0.1))
    private val route = Route(List(100) { LatLon(0.0, it * 0.00009) }, listOf(Step(0, Turn.Depart, "Head along MG Road", road = "MG Road"),
        Step(99, Turn.Arrive, "Your destination is ahead")), 1000.0, 120.0, to)

    private class Fake(override val hindi: Boolean) : NavSpeaker {
        val said = mutableListOf<Pair<String, Boolean>>()
        private var inHindi = false
        override fun lang(hinglish: Boolean) { inHindi = hinglish }
        override fun say(text: String) { said += text to inHindi }
        override fun stop() = Unit
        override fun shutdown() = Unit
    }

    @After fun forget() { DriverLang.last = null }

    private fun drive(hindi: Boolean, choice: DirectionsLang): List<Pair<String, Boolean>> {
        val f = Fake(hindi)
        val v = NavVoice(null, f, speedMps = { 10.0 }, miles = { false }, directions = { choice })
        v.on(NavState.Guiding(route, null))
        v.on(NavState.Arrived(to))
        return f.said
    }

    @Test fun asISpeakFollowsTheDriversHinglishWithAHindiVoice() {
        DriverLang.last = Lang.Hinglish
        assertEquals(listOf("Toit ka route shuru, 2 minute" to true, "Aap pahunch gaye" to true), drive(hindi = true, DirectionsLang.AsISpeak))
    }

    @Test fun withNoHindiVoiceOrInEnglishItIsEnglishToTheLetter() {
        DriverLang.last = Lang.Hinglish
        val english = listOf("Starting route to Toit, 2 minutes" to false, "You have arrived" to false)
        assertEquals(english, drive(hindi = false, DirectionsLang.Hinglish))
        assertEquals(english, drive(hindi = true, DirectionsLang.English))
        DriverLang.last = Lang.En
        assertEquals(english, drive(hindi = true, DirectionsLang.AsISpeak))
    }

    @Test fun theChoiceIsDecidedAndKept() {
        assertTrue(NavHinglish.wanted(DirectionsLang.Hinglish, Lang.En, hindiVoice = true))
        assertFalse(NavHinglish.wanted(DirectionsLang.AsISpeak, null, hindiVoice = true))
        assertEquals(DirectionsLang.AsISpeak, Settings().directions)
        val kept = Settings(directions = DirectionsLang.Hinglish)
        assertEquals(DirectionsLang.Hinglish, Settings.fromMap(kept.toMap()).directions)
    }
}
