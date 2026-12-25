package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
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

    /** "Start" is also a word that turns a setting on, and "the" and "at" count for nothing in a setting's name. */
    @Test fun `start the music plays it and changes no setting`() {
        for (s in listOf("start the music", "start music", "start playing music", "can you start the music", "music start karo", "play the music",
            "turn on the music", "turn the music on", "music on", "music chalu karo")) assertEquals(s, MegCommand.Media(MediaOp.Play), cmd(s))
        assertEquals("nothing is switched off either", false, cmd("don't start the music") is MegCommand.SetPref)
        for (s in listOf("play music at the start", "music at the start on")) assertEquals(s, MegCommand.SetPref("carryOn", "on"), cmd(s))
        assertEquals(MegCommand.SetPref("carryOn", "off"), cmd("music at the start off"))
    }

    /** "On start" and "start pe" say when, as "at the start" does: a song called "start pe music" was looked for. */
    @Test fun `music on start and start pe music are the setting`() {
        for (s in listOf("start pe music chalao", "music start mein chalao", "music start par chalao", "play music on start", "play music on the start"))
            assertEquals(s, MegCommand.SetPref("carryOn", "on"), cmd(s))
        for (s in listOf("start pe music mat chalana", "turn off music on start", "don't play music on start"))
            assertEquals(s, MegCommand.SetPref("carryOn", "off"), cmd(s))
    }
}
