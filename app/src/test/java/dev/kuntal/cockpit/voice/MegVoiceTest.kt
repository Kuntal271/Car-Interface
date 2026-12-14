package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.IdentityPhrases
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.VoiceStatus
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MegVoiceTest {
    @Test fun eachReplyGetsAMood() {
        assertEquals(Mood.Sorry, Mood.of("Sorry, I couldn't find anyone called Rahul."))
        assertEquals(Mood.Sorry, Mood.of("I couldn't find an app called Netflix."))
        assertEquals(Mood.Concerned, Mood.of("The PUC certificate is overdue."))
        assertEquals(Mood.Concerned, Mood.of("Heads up: the engine is running hot."))
        assertEquals(Mood.Cheerful, Mood.of("Navigating to the airport."))
        assertEquals(Mood.Cheerful, Mood.of("Calling Mom on mobile."))
        assertEquals(Mood.Cheerful, Mood.of("A smooth 92 today!"))
        assertEquals(Mood.Warm, Mood.of("You told me 2 hours ago: you parked on level 3."))
        assertEquals(Mood.Warm, Mood.of("Which Rahul? Rahul Sharma or Rahul Mehta?"))
    }

    @Test fun theMoodIsATagTheCloudVoiceActsOut() {
        assertEquals("[concerned] Pull over.", Mood.Concerned.tagged("Pull over."))
    }

    @Test fun voicesAndKeys() {
        assertEquals("Meg", CloudVoices.of(CloudVoices.DEFAULT)?.name)
        assertNull(CloudVoices.of(CloudVoices.PHONE))
        assertEquals("sk_0123456789abcdef0123", CloudVoices.cleanKey("  sk_0123456789abcdef0123\n"))
        assertNull(CloudVoices.cleanKey("hello world this is not a key"))
        assertNull(CloudVoices.cleanKey("short"))
        assertNull(CloudVoices.cleanKey(null))
    }

    @Test fun sheSaysSheIsMeg() {
        listOf("What's your name?", "Hey Meg, who are you", "tumhara naam kya hai").forEach {
            assertEquals(it, MegCommand.Identity, LocalGrammar.parse(it)?.command)
        }
        assertTrue(IdentityPhrases.reply(Lang.En).startsWith("I'm Meg"))
        assertTrue(IdentityPhrases.reply(Lang.Hinglish).startsWith("Main Meg"))
    }

    @Test fun theVoiceRowSaysWhatSheReallySpeaksWith() {
        assertEquals("Speaking with the phone's own voice", VoiceStatus(CloudVoices.PHONE, hasKey = true).line())
        VoiceStatus("saavi", hasKey = false).let { assertTrue(it.warn); assertEquals("Phone voice for now: copy your ElevenLabs key, then tap Meg", it.line()) }
        VoiceStatus("saavi", hasKey = true).let { assertFalse(it.warn); assertEquals("Speaking as Meg (ElevenLabs)", it.line()) }
        assertEquals("Last reply used the phone voice: no internet", VoiceStatus("saavi", true, "UnknownHostException").line())
        assertEquals("Last reply used the phone voice: ElevenLabs was too slow to answer", VoiceStatus("avani", true, "SocketTimeoutException").line())
        assertTrue("refused" in VoiceStatus("saavi", hasKey = false, failure = "http 401").line())
        assertTrue(VoiceStatus.keyRefused("http 401"))
        assertFalse(VoiceStatus.keyRefused("http 429"))
    }
}
