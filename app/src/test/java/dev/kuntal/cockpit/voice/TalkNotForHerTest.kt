package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Reported
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * qa-voice's talk that is not for her (talk-not-for-her.tsv: passengers, the phone, the radio): by the two levels of sure, none of it
 * changes a route, calls, sends or deletes by itself. A guess ([MegCommand.Loose]) is allowed: the chat reads it whole, and offline she
 * asks first.
 */
class TalkNotForHerTest {
    private val lines = javaClass.classLoader!!.getResource("voice/talk-not-for-her.tsv")!!.readText().lines()
        .map { it.substringBefore('\t').trim() }.filter { it.isNotEmpty() }

    private fun acts(c: MegCommand?): Boolean = when (c) {
        is MegCommand.Multi -> c.parts.any(::acts)
        is MegCommand.Navigate, is MegCommand.AddStop, is MegCommand.RemoveStop, MegCommand.StopNavigation, is MegCommand.FindNearby,
        is MegCommand.Call, is MegCommand.Message, is MegCommand.Forget, is MegCommand.CancelReminder, is MegCommand.ForgetRecents -> true
        is MegCommand.Cockpit -> c.act is CockpitAct.DeleteRecord || c.act == CockpitAct.DeleteLastTrip || c.act == CockpitAct.DeleteLastFill
        is MegCommand.OpenApp -> acts(c.otherwise)
        else -> false
    }

    /** What the chat asks for after talk about someone is a guess when it would change the route, and only then. */
    @Test fun whatTheChatMakesOfReportedTalkIsAGuess() {
        val go = MegCommand.Navigate("mysore")
        listOf("Rahul said cancel the route", "mummy told me to go back", "usko airport jaana hai", "aapko jaana hai mysore to nice road lijiye")
            .forEach { assertTrue(it, Reported.careful(go, it) == MegCommand.Loose(go)) }
        val two = MegCommand.Multi(listOf(MegCommand.Volume(step = 2), MegCommand.StopNavigation))
        assertTrue(Reported.careful(two, "he said stop it") is MegCommand.Loose)
        listOf("I said cancel the route", "mujhe airport jaana hai", "take me to the place I told you about", "please say where we are")
            .forEach { assertTrue(it, Reported.careful(go, it) == go) }
        assertTrue("nothing on the road changes", Reported.careful(MegCommand.Volume(step = 2), "he said louder") == MegCommand.Volume(step = 2))
    }

    @Test fun noneChangesARouteCallsSendsOrDeletes() {
        assertTrue("the file is there", lines.size >= 50)
        val bad = lines.map { it to LocalGrammar.parse(HinglishScript.forMeg(it))?.command }.filter { (_, c) -> acts(c) }
        assertTrue(bad.joinToString("\n", "${bad.size} of ${lines.size}:\n") { (s, c) -> "\"$s\" -> $c" }, bad.isEmpty())
    }
}
