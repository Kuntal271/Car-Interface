package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Google Maps is the app, maps the cockpit's own (night M15). */
class GoogleMapsVoiceTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))
    private fun plan(s: String, ctx: PlanContext = PlanContext(Lang.En)) = cmd(s)?.let { Planner.plan(it.command, ctx.copy(lang = it.lang)) }

    @Test fun googleMapsIsTheAppAndMapsTheCockpitsOwn() {
        for (s in listOf("open Google Maps", "Google Maps kholo", "go to Google Maps", "switch to google maps", "गूगल मैप्स खोलो", "open google map", "google maps chalao")) {
            val out = plan(s) as? Outcome.Done ?: throw AssertionError("$s: ${plan(s)}")
            assertEquals(s, listOf(Effect.ShowApp(TaskSpecs.GOOGLE_MAPS)), out.effects)
            assertTrue(out.says, "Google Maps" in out.says && "YouTube" !in out.says)
        }
        listOf("open maps", "maps kholo", "open the map").forEach { assertEquals(it, MegCommand.OpenScreen("maps"), cmd(it)?.command) }
        assertEquals(MegCommand.Navigate("airport"), cmd("google maps pe airport lagao")?.command)
    }
}
