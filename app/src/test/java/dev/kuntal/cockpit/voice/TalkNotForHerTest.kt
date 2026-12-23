package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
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

    @Test fun noneChangesARouteCallsSendsOrDeletes() {
        assertTrue("the file is there", lines.size >= 50)
        val bad = lines.map { it to LocalGrammar.parse(HinglishScript.forMeg(it))?.command }.filter { (_, c) -> acts(c) }
        assertTrue(bad.joinToString("\n", "${bad.size} of ${lines.size}:\n") { (s, c) -> "\"$s\" -> $c" }, bad.isEmpty())
    }
}
