package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertEquals
import org.junit.Test

/** "Music carries on": its switch set by voice, in English and Hinglish. */
class CarryOnVoiceTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun `carry on with the music at the start turns it on`() =
        assertEquals(MegCommand.SetPref("carryOn", "on"), cmd("meg carry on with the music at the start"))

    @Test fun `music apne aap mat chalana turns it off`() =
        assertEquals(MegCommand.SetPref("carryOn", "off"), cmd("music apne aap mat chalana"))

    @Test fun `play music is still a song, not the switch`() =
        assertEquals(true, cmd("play music") !is MegCommand.SetPref)
}
