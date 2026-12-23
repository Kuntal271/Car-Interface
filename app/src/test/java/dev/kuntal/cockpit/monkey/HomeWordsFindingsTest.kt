package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.HomeOp
import dev.kuntal.cockpit.voice.core.HomePlan
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's layout and the wake phrases by voice (docs/teams/findings/monkey.md, round 3). Red until fixed. */
class HomeWordsFindingsTest {
    private val apps = listOf(AppEntry("Spotify", "com.spotify.music", "Main"))
    private fun plan(cmd: MegCommand.EditHome, now: HomeLayout, car: Boolean) = HomePlan.plan(cmd, now, car, apps, Lang.En) as Outcome.Done
    private fun after(o: Outcome.Done) = (o.effects.single() as Effect.SetHome).layout

    /** Cockpit Lite on a unit without YouTube Music: the freed slot got that app, and she read its package name aloud. */
    @Test fun removingAShortcutNeverPutsAnAppThatIsNotInstalled() {
        val now = HomeLayout.defaultFor(false).copy(links = listOf(HomeLink.Settings, HomeLink.Diagnose, HomeLink.Media, HomeLink.Apps, HomeLink.Trips).map { it.name })
        val o = plan(MegCommand.EditHome(HomeOp.Remove, "Apps"), now, car = false)
        val put = after(o).links - now.links.toSet()
        assertTrue("$put is not on this unit; she said \"${o.says}\"", put.none { it.startsWith(HomeLayout.APP) && it != HomeLayout.APP + "com.spotify.music" })
        assertFalse("a package name aloud: ${o.says}", "com." in o.says)
    }

    /** Both are on Home already: the two change places, but she says one took the other's. */
    @Test fun replacingWithSomethingAlreadyOnHomeDoesNotClaimTheOldOneIsGone() {
        val now = HomeLayout(tiles = listOf(HomeTile.Maps, HomeTile.Radio, HomeTile.Climate))
        val o = HomePlan.plan(MegCommand.EditHome(HomeOp.Replace, "Radio", "Maps"), now, true, apps, Lang.En)
        val left = (o as? Outcome.Done)?.let(::after) ?: now
        val says = (o as? Outcome.Done)?.says ?: (o as Outcome.Say).says
        assertFalse("Radio is still on Home (${left.tiles}), she said \"$says\"", HomeTile.Radio in left.tiles && "in place of Radio" in says)
    }

    /** The way home is a route, not a tile. */
    @Test fun askingForTheWayHomeIsNotAnEditOfHomesLayout() {
        val said = listOf("show me the way to home", "show traffic to home", "add a stop to home")
        assertEquals(emptyList<String>(), said.filter { LocalGrammar.parse(it)?.command is MegCommand.EditHome })
    }

    /** The table's own example (PrefTalk.kt): "Hey girl wake word off". */
    @Test fun theWakePhrasesAreSwitchedByTheirOwnName() {
        val said = mapOf("hey girl wake word off" to MegCommand.SetPref("wake:hey_girl", "off"), "hey ai wake word on" to MegCommand.SetPref("wake:hey_ai", "on"))
        assertEquals(said, said.mapValues { LocalGrammar.parse(it.key)?.command })
    }
}
