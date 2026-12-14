package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakeCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeCheckTest {
    @Test fun wordsFromVoskResults() {
        assertEquals("hey meg", WakeCheck.textOf("{\n  \"text\" : \"hey meg\"\n}"))
        assertEquals("hey mag", WakeCheck.textOf("{ \"partial\" : \"hey mag\" }"))
        assertEquals("", WakeCheck.textOf("{ \"text\" : \"\" }"))
        assertEquals("", WakeCheck.textOf("not json"))
    }

    @Test fun statusInPlainWords() {
        assertEquals("Listening for “Hey Meg”", WakeCheck("listening").state())
        assertTrue(WakeCheck("listening").listening)
        assertTrue(WakeCheck("downloading").state().startsWith("Downloading the voice model"))
        assertTrue(WakeCheck("mic busy: the microphone may be in use").state().startsWith("Another app is using the microphone"))
        assertTrue(WakeCheck("unavailable: Unable to resolve host").state().contains("Unable to resolve host"))
        assertTrue(WakeCheck("no-mic-permission").state().startsWith("Microphone not allowed"))
    }

    @Test fun whatWasHeard() {
        assertEquals("", WakeCheck("listening").heardLine())
        assertEquals("Last heard: other words", WakeCheck("listening", heard = "[unk]").heardLine())
        assertEquals("Last heard “hey meg”: woke Meg", WakeCheck("listening", heard = "hey meg", woke = true).heardLine())
        assertEquals("Last heard “a make”: not taken as “Hey Meg”", WakeCheck("listening", heard = "a make", woke = false).heardLine())
    }

    @Test fun severalPhrasesAreListedAndTheOneThatWokeHerIsNamed() {
        assertEquals("Listening for “Hey Meg” or “Meg”", WakeCheck("listening", phrases = listOf("Hey Meg", "Meg")).state())
        assertEquals("Listening for “Hey Meg” and 2 more", WakeCheck("listening", phrases = listOf("Hey Meg", "Meg", "Hey girl")).state())
        val two = WakeCheck("listening", heard = "girl open maps", woke = true, by = "Girl", phrases = listOf("Hey Meg", "Girl"))
        assertEquals("Last heard “girl open maps”: “Girl” woke Meg", two.heardLine())
        assertEquals("Last heard “a girl”: not a wake phrase", two.copy(heard = "a girl", woke = false, by = null).heardLine())
        // One phrase: the line reads as it always did.
        assertEquals("Last heard “hey meg”: woke Meg", WakeCheck("listening", heard = "hey meg", woke = true, by = "Hey Meg").heardLine())
    }

    @Test fun everyPhraseOffIsSaidPlainly() =
        assertTrue(WakeCheck("no-phrases", phrases = emptyList()).state().startsWith("Every wake phrase is off"))
}
