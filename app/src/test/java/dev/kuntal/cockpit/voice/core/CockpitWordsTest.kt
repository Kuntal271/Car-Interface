package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The back, brightness and close phrasings qa-voice's second unseen set left to the chat (round 4), and its one trap. */
class CockpitWordsTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val back = MegCommand.Close(CloseWhat.Back)

    @Test fun backSaidAnyWay() {
        for (s in listOf("return", "get me back to where i was", "undo that screen take me back", "jahan the wahin wapas jao", "ek screen peeche",
            "pehle wali screen lao", "पिछला पेज खोलो")) assertEquals(s, back, cmd(s))
        assertFalse(cmd("take me back to the airport") == back)
    }

    @Test fun brightnessSaidAnyWay() {
        assertEquals(MegCommand.Cockpit(CockpitAct.Brightness(5)), cmd("turn the brightness right down"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Brightness(5)), cmd("brightness ek dum kam"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Brightness(step = 20)), cmd("bump up the brightness"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Brightness(100)), cmd("brightness ko sau pe le jao"))
        assertEquals(MegCommand.Cockpit(CockpitAct.BrightnessAuto), cmd("let the brightness be automatic"))
    }

    @Test fun closeSaidAnyWay() {
        assertEquals(MegCommand.Close(CloseWhat.App("youtube")), cmd("youtube bas karo ab"))
        assertEquals(MegCommand.Close(CloseWhat.App("youtube")), cmd("i'm finished with youtube"))
        assertEquals(MegCommand.Multi(listOf(MegCommand.Close(CloseWhat.App("youtube")), MegCommand.Close(CloseWhat.App("spotify")))),
            cmd("youtube aur spotify dono band karo"))
        assertEquals(MegCommand.Close(CloseWhat.This), cmd("could you shut the app that's open"))
        // a song called "Bandh Aankhein" plays or goes to the chat, never closes anything
        assertFalse(cmd("bandh aankhein sunao") is MegCommand.Close)
    }

    /** Things people say to each other, or to call her off: Google Maps went off the screen for them. */
    @Test fun leaveItClosesNothing() {
        for (s in listOf("leave it", "just leave it", "leave it yaar", "leave that", "that's it bas", "leave everything"))
            assertEquals(s, MegCommand.Cancel, cmd(s))
        for (s in listOf("it's finished", "it's close", "is it close", "that's close", "that is close", "is that close",
            "that was close", "it's very close", "that's too close", "this is the end", "all finished", "everything is finished"))
            assertFalse("$s: ${cmd(s)}", cmd(s) is MegCommand.Close || cmd(s) == MegCommand.Cancel)
        for (s in listOf("leave this app", "end this app", "close it", "close that", "close this", "yeh band karo", "leave this screen", "bas yeh band karo"))
            assertEquals(s, MegCommand.Close(CloseWhat.This), cmd(s))
        assertEquals(MegCommand.Close(CloseWhat.Everything), cmd("close everything"))
    }
}
