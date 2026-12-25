package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.ui.screens.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "What can you do?" offline (night M34), and every Settings page by its name (M38, M47, M52). */
class HelpTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val song = PlayingFacts(PlayerStatus.Known, "Kesariya", "Arijit Singh", "YouTube Music", playing = true)

    @Test fun askedInBothLanguages() {
        listOf("what can you do?", "Meg, what can I say", "what are the commands", "kya kya kar sakti ho").forEach { assertEquals(it, HelpAsked(false), cmd(it)) }
        listOf("help", "madad", "help me").forEach { assertEquals(it, HelpAsked(true), cmd(it)) }
        listOf("help, call an ambulance", "help me find a hospital", "call for help").forEach { assertFalse(it, cmd(it) is HelpAsked) }
        assertTrue("after a wake by voice too", ReplyGate.replies(byVoice = true, answering = false, "what can you do", cmd("what can you do")))
    }

    /** What she suggests she can do: each phrase, in each build and moment, is a command of its own. */
    @Test fun everySuggestionIsUnderstood() {
        for (lang in listOf(Lang.En, Lang.Hinglish)) for (car in listOf(true, false)) for (f in listOf(null, song)) for (nav in listOf(null, NavSession("x", "X"))) {
            val ctx = PlanContext(lang, nav = nav, carData = car, playing = { f })
            val p = HelpPlan.phrases(ctx)
            assertEquals(3, p.size)
            for (s in p) assertTrue("$s: ${cmd(s)}", cmd(s) != null && cmd(s) !is MegCommand.Loose)
            assertEquals("$p", car, cmd(p[2]) == MegCommand.CarHealth)
            assertEquals("$p", f != null, cmd(p[1]) is PlayLike)
            assertEquals("$p", nav != null, cmd(p[0]) is MegCommand.AddStop)
        }
        assertTrue("call 112".let(::cmd) is MegCommand.Call)
    }

    @Test fun aCardOrAnyCommandAnswers() {
        val ctx = PlanContext(Lang.En)
        val ask = Planner.plan(HelpAsked(true), ctx) as Outcome.Ask
        assertEquals("In an emergency, say: call 112. Try: find a petrol pump, play old Hindi songs, or check the car.", ask.says)
        assertEquals(3, ask.question.options.size)
        val second = Planner.answer(ask.question, "second", ctx) as Outcome.Done
        assertTrue(second.effects.single() is Effect.PlayFromSearch)
        assertTrue(Planner.answer(ask.question, "volume 12", ctx) is Outcome.Done)
        assertTrue("the chat's", Planner.answer(ask.question, "tell me about Mysore", ctx) is Outcome.Pass)
        assertTrue(Planner.answer(ask.question, "no thanks", ctx) is Outcome.Say)
    }

    @Test fun everySettingsPageOpensByVoice() {
        for (page in SettingsPage.entries) {
            val said = SettingsPhrases.PAGES.filterKeys { SettingsPage.byKey(it) == page }.values.flatten()
            assertTrue("no words for ${page.name}", said.isNotEmpty())
            // some are opened ("open wake phrases"), some are sentences of their own ("change the theme")
            for (s in said) assertTrue(s, listOf(s, "open $s").mapNotNull { cmd(it) as? MegCommand.OpenSettings }.any { SettingsPage.byKey(it.page) == page })
        }
        mapOf("open driving settings" to "driving", "open the driving page" to "driving", "permissions" to "ready", "what's left to set up" to "ready",
            "meri photos dikhao" to "pictures", "show my pictures" to "pictures", "open ready to drive" to "ready")
            .forEach { (s, key) -> assertEquals(s, MegCommand.OpenSettings(key), cmd(s)) }
        assertEquals(MegCommand.DriveReport, cmd("how was my driving"))
        assertFalse(cmd("driving") is MegCommand.OpenSettings)
    }
}
