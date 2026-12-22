package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertTrue
import org.junit.Test

/** The voice tester's fourth round, on settings and Home by voice (docs/teams/findings/voice.md, 51 to 53), written as [VoiceBreakTest] is. */
class VoiceBreakFourTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    @Test fun v51_somethingPutOnHomeOrALookIsNotASong() =
        check(listOf("midnight look laga do", "home pe service wala tile lagao", "home pe phone ka shortcut lagao")) { it !is MegCommand.PlayMusic }

    /** The act tool's own words: "<setting> on | <setting> off", with the engine sound among the settings. */
    @Test fun v52_theEngineSoundGoesOnInTheFormTheModelIsTold() = assertTrue(ActForms.parse(listOf("engine sound on")).isNotEmpty())

    @Test fun v53_aUnitOrAHomeChangeIsNotAQuestionAboutTheCar() =
        check(listOf("change tyre pressure to kpa", "home pe coolant ki jagah oil temperature dikhao")) { it !is MegCommand.CarQuery }
}
