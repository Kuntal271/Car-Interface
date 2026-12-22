package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The voice tester's second round (docs/teams/findings/voice.md, findings 31 to 40), written as [VoiceBreakTest] is. */
class VoiceBreakTwoTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val mom = Contact("Mom", listOf(PhoneNumber("+91 90000 00003", NumberType.Mobile)), 3)

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    @Test fun v31_iNeedToIsNotAPlaceToFind() = check(
        listOf("i need to call mom", "i need you to call mom", "i need to go home", "i need a break", "i need help", "find a song", "find my phone"),
    ) { it !is MegCommand.FindNearby }

    @Test fun v32_litresTalkedAboutAreNotAFillUp() = check(listOf("the tank is 45 litres", "i need 20 litres petrol")) { it !is MegCommand.LogFuel }

    @Test fun v33_howToDriveIsNotWhereToDrive() =
        check(listOf("jaldi chalo", "dheere chalo", "aage chalo", "seedha chalo", "wahan chalo", "chalo chalte hain", "go to next song")) {
            it !is MegCommand.Navigate && (it as? MegCommand.OpenApp)?.otherwise !is MegCommand.Navigate
        }

    @Test fun v34_aMessageThatStartsWithThatKeepsIt() {
        val out = Planner.plan(cmd("message mom saying that is fine")!!, PlanContext(Lang.En, contacts = { listOf(mom) })) as Outcome.Done
        assertEquals("That is fine.", out.effects.filterIsInstance<Effect.Message>().single().body)
    }

    @Test fun v35_alarmsAndDrivingAreNotSongs() = check(
        listOf("alarm lagao", "kal subah 6 baje ka alarm lagao", "timer lagao", "gaadi dheere chalao", "gaadi tez chalao", "gear lagao", "brake lagao"),
    ) { it !is MegCommand.PlayMusic }

    @Test fun v36_onSpotifyIsNotPartOfTheSong() =
        check(listOf("play arijit on spotify", "play taylor swift on spotify")) { "spotify" !in ((it as? MegCommand.PlayMusic)?.query.orEmpty()) }

    @Test fun v37_myBirthdayIsNotPriyasBirthday() {
        val note = Memo(1, 0, "priya s birthday is on 5 january")
        val out = Planner.plan(cmd("do you remember my birthday")!!, PlanContext(Lang.En, memos = { listOf(note) }))
        assertTrue("$out", (out as? Outcome.Say)?.says?.contains("priya") != true)
    }

    /** Today it only fails to find "Mat Karo Mom Ko". Once finding 8 is fixed by dropping "karo" and "ko", it would ring her. */
    @Test fun v38_phoneMatKaroIsNotACall() = check(listOf("phone mat karo mom ko", "call mat karo mom ko")) { it !is MegCommand.Call }

    @Test fun v39_iWantToGoHomeIsTheDriveHome() = assertEquals(MegCommand.Navigate("home"), cmd("i want to go home"))

    @Test fun v40_theSongPlayingNowIsNotATitle() =
        check(listOf("play this song again", "play last song", "chalo music lagao", "chalo koi gaana lagao")) { it !is MegCommand.PlayMusic }
}
