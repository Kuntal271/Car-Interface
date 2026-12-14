package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wake word's mic loop decides off the main thread from Vosk's raw JSON; only a hit reaches the main thread. */
class WakePhraseTest {
    @Test fun hitsInPartialAndFinalJson() {
        assertTrue(WakePhrase.inResult("{\n  \"partial\" : \"hey meg\"\n}"))
        assertTrue(WakePhrase.inResult("{\n  \"text\" : \"[unk] hey mag\"\n}"))
        assertTrue(WakePhrase.inResult("{\"text\" : \"OK Meghan\"}"))
    }

    @Test fun silenceAndOtherSpeechAreNoHit() {
        assertFalse(WakePhrase.inResult("{\n  \"partial\" : \"\"\n}"))
        assertFalse(WakePhrase.inResult("{\n  \"text\" : \"[unk]\"\n}"))
        assertFalse(WakePhrase.inResult("{\"text\" : \"mag [unk]\"}"))           // a name alone does not wake her
        assertFalse(WakePhrase.inResult("{\"text\" : \"they megan\"}"))
    }

    @Test fun everyGrammarPhraseIsAcceptedAndUnkIsIn() {
        val phrases = Regex("\"([^\"]+)\"").findAll(WakePhrase.GRAMMAR).map { it.groupValues[1] }.toList()
        assertTrue("[unk]" in phrases)
        assertTrue("hey meg" in phrases)
        phrases.filter { it != "[unk]" }.forEach { assertTrue(it, WakePhrase.heard(it)) }
        assertTrue(WakePhrase.GRAMMAR.startsWith("[") && WakePhrase.GRAMMAR.endsWith("]"))
    }

    @Test fun theConfirmingPassForgivesIndianEnglishSoundAlikes() {
        listOf("hey meg", "hey make", "a meg", "hi mac open maps", "hey there make", "hai mug").forEach { assertTrue(it, WakePhrase.heardLoosely(it)) }
        listOf("phoenix", "make a call", "meg", "the mileage is half", "hey there how are you").forEach { assertFalse(it, WakePhrase.heardLoosely(it)) }
    }
}
