package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Test

/** The wake phrases the owner turned on are stored with the other settings, and a fresh install starts with the default set. */
class WakePhraseSettingTest {
    @Test fun defaultsAndRoundTrip() {
        assertEquals(WakePhrase.DEFAULT_IDS, Settings().megWakePhrases)
        assertEquals(WakePhrase.DEFAULT_IDS, Settings.fromMap(emptyMap()).megWakePhrases)
        val chosen = setOf("hey_meg", "girl", "hey_ai")
        assertEquals(chosen, Settings.fromMap(Settings(megWakePhrases = chosen).toMap()).megWakePhrases)
        assertEquals(WakePhrase.DEFAULT_IDS, Settings.fromMap(mapOf("wake" to "junk")).megWakePhrases)
    }
}
