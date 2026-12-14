package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.Screens
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.SplitOutcome
import dev.kuntal.cockpit.voice.core.SplitReplies
import dev.kuntal.cockpit.voice.core.SplitResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** "split screen", "Maps and Spotify side by side", and what she says back. */
class SplitTalkTest {
    private fun cmd(text: String) = LocalGrammar.parse(text)?.command

    @Test fun barePhrasesMeanTheLastPair() {
        for (s in listOf("Split screen", "split view", "side by side", "split screen karo", "Hey Meg, split screen please")) {
            assertEquals(s, MegCommand.Split(), cmd(s))
        }
    }

    @Test fun namedPairs() {
        assertEquals(MegCommand.Split("maps", "spotify"), cmd("Open Maps and Spotify side by side"))
        assertEquals(MegCommand.Split("youtube music", "maps"), cmd("split YouTube Music and Maps"))
        assertEquals(MegCommand.Split("maps", "youtube music"), cmd("maps aur youtube music saath mein kholo"))
        assertEquals(MegCommand.Split("waze", "spotify"), cmd("put the Waze app and Spotify in split screen"))
    }

    @Test fun ordinaryRequestsAreNotSplits() {
        for (s in listOf("play rock and roll", "open maps", "navigate to MG road and brigade road", "call mom and dad")) {
            assertNotEquals(s, true, cmd(s) is MegCommand.Split)
        }
    }

    @Test fun replies() {
        val r = SplitReplies(Lang.En)
        assertEquals("Maps on the left, Spotify on the right.", r.said(SplitResult(SplitOutcome.Windows, "Maps", "Spotify")))
        assertEquals("I couldn't find an app called netflix.", r.said(SplitResult(SplitOutcome.Unknown, unknown = "netflix")))
        assertEquals("Pick two different apps to open side by side.", r.said(SplitResult(SplitOutcome.SameApp)))
    }

    @Test fun mapsAndMusicIsTheCockpitsOwnScreen() {
        val c = PlanContext(Lang.En)
        for (said in listOf("split screen", "split YouTube Music and Maps", "maps aur youtube music saath mein kholo", "open maps and music side by side")) {
            val out = Planner.plan(cmd(said)!!, c) as Outcome.Done
            assertEquals(said, listOf(Effect.OpenScreen("split")), out.effects)
        }
        val other = Planner.plan(cmd("Open Maps and Spotify side by side")!!, c) as Outcome.Done
        assertEquals(listOf(Effect.Split("maps", "spotify")), other.effects)
        assertEquals("split", Screens.find("maps and music"))
    }
}
