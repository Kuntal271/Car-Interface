package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The voice tester's fifth round, at 11cbb6b (docs/teams/findings/voice.md, 54 to 62), written as [VoiceBreakTest] is. */
class VoiceBreakFiveTest {
    private val apps = listOf("YouTube", "WhatsApp").map { AppEntry(it, "app.$it", "") }
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun plan(s: String): Outcome? = cmd(s)?.let { Planner.plan(it, PlanContext(Lang.En, apps = { apps }, settings = { Settings() })) }

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    /** Worked at f52e47a. */
    @Test fun v54_closeTheSplitScreenLeavesIt() {
        val bad = listOf("close the split screen", "exit split screen").filter { (plan(it) as? Outcome.Done)?.effects.orEmpty().none { e -> e is Effect.Close } }
        assertTrue("looked up as an app: $bad", bad.isEmpty())
    }

    /** "Whats app" and "youtube se bahar niklo" worked at f52e47a. */
    @Test fun v55_anAppsNameSplitByTheRecogniserStillCloses() {
        val said = mapOf("close whats app" to "WhatsApp", "close you tube" to "YouTube", "you tube band karo yaar" to "YouTube", "youtube se bahar niklo" to "YouTube")
        val bad = said.filter { (s, app) -> (plan(s) as? Outcome.Done)?.effects.orEmpty().none { it is Effect.Close && it.label == app } }
        assertTrue("not closed: ${bad.keys}", bad.isEmpty())
    }

    @Test fun v56_sadhePaanchHazaarIs5500Not5000() = assertEquals(MegCommand.SetPref("redline", "5500"), cmd("redline ko sadhe paanch hazaar karo"))

    @Test fun v57_mapsDoesNotChangePlacesWithItself() {
        val says = (plan("make the first tile maps") as? Outcome.Done)?.says.orEmpty()
        assertTrue(says, "Maps and Maps" !in says)
    }

    /** The vowel signs are taken out of the name, and she reads the letters that are left. */
    @Test fun v58_aHindiTileNameKeepsItsVowelSigns() =
        check(listOf("होम पर ड्राइव स्कोर लगाओ")) { it is MegCommand.EditHome && it.what in setOf("drive score", "ड्राइव स्कोर") }

    @Test fun v59_theSimulatorAndTheNightColoursAreNotSongs() =
        check(listOf("simulator chala do", "simulator se bahar aao asli adapter lagao", "raat wale rang laga do")) { it !is MegCommand.PlayMusic }

    @Test fun v60_phoneConnectNahiHoRahaIsNotACall() = check(listOf("phone connect nahi ho raha bluetooth settings kholo")) { it !is MegCommand.Call }

    /** A remark or a small word next to the name: she answers that "radio kaam ka nahi" is not on Home. */
    @Test fun v61_aWordNextToTheTilesNameIsNotPartOfIt() {
        val bad = listOf("radio kaam ka nahi home se hatao", "home pe battery ka reading lagao").filter { plan(it) is Outcome.Say }
        assertTrue("refused: ${bad.map { it to (plan(it) as Outcome.Say).says }}", bad.isEmpty())
    }

    @Test fun v62_fordWaliThemeIsFord() = assertEquals(MegCommand.SetTheme("ford"), cmd("ford wali theme laga do"))
}
