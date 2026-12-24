package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The voice tester's third round, on the new controls (docs/teams/findings/voice.md, findings 41 to 47), written as [VoiceBreakTest] is. */
class VoiceBreakThreeTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val apps = listOf("YouTube", "Disney+ Hotstar", "ChatGPT").map { AppEntry(it, "app." + it.filter(Char::isLetter), "") }
    private fun closed(s: String): List<String> = ((cmd(s)?.let { Planner.plan(it, PlanContext(Lang.En, apps = { apps })) }) as? Outcome.Done)
        ?.effects.orEmpty().filterIsInstance<Effect.Close>().mapNotNull { it.label }

    /** "Is app ko band karo" (close this app): "is" was looked up as an app's name, and is inside "D-is-ney+". */
    @Test fun v41_isAppKoBandKaroClosesThisAppNotDisney() {
        assertEquals(emptyList<String>(), closed("is app ko band karo"))
        assertEquals(MegCommand.Close(CloseWhat.This), cmd("is app ko band karo"))
    }

    @Test fun v42_chatBandKaroDoesNotCloseChatGpt() = assertEquals(emptyList<String>(), closed("chat band karo"))

    @Test fun v43_killTheScreenIsTheScreenOff() = assertEquals(MegCommand.Cockpit(CockpitAct.Standby(true)), cmd("kill the screen"))

    @Test fun v44_aQuestionAboutClosingClosesNothing() = assertTrue("${cmd("can you close apps")}", cmd("can you close apps") !is MegCommand.Close)

    /** Every setting and every Home tile by voice: the lines ControlPhrasesTest leaves out. A search, a song or an app of that name is no answer. */
    @Test fun v45_everySettingAndHomeLineIsUnderstood() {
        val lines = checkNotNull(javaClass.getResourceAsStream("/voice/control-phrases.tsv")).bufferedReader().readLines().map { it.split('\t') }
            .filter { it.size >= COLUMNS && it.last() in setOf("setting", "home") }
        val missed = lines.filter { l ->
            when (val c = cmd(l[0])) {
                null, is MegCommand.PlayMusic, is MegCommand.OpenApp, is MegCommand.CarQuery -> true
                is MegCommand.Close -> c.what is CloseWhat.App
                else -> false
            }
        }
        assertTrue("${missed.size} of ${lines.size} not understood:\n" + missed.joinToString("\n") { it[0] }, missed.isEmpty())
    }

    /** The real model answered a Hindi command with Devanagari words: read out as Hinglish since night M7; a lone full stop is no reply. */
    @Test fun v46_aLoneHindiFullStopIsNotAReply() {
        assertNull(MegBrain.reply("।"))
        assertTrue(MegBrain.reply("मैं पीछे जा रही हूँ।")!!.text.all { it.code < 0x0900 })
    }

    @Test fun v47_wapasGharIsHomeNotAPlaceCalledThat() {
        assertEquals(MegCommand.Navigate("home"), cmd("wapas ghar chalo"))
        assertEquals(MegCommand.Navigate("office"), cmd("wapas office chalo"))
    }

    private companion object { const val COLUMNS = 4 }
}
