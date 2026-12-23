package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Reminder
import dev.kuntal.cockpit.voice.core.ReminderWhen
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The voice tester's sixth round, on the fourth unseen set at 3ce4d46 (docs/teams/findings/voice.md, 63 to 78), written as
 * [VoiceBreakTest] is. 63 to 69 are wrong actions; 70 to 78 are what the grammar left to the chat, one test per kind of wording.
 * Every phrase goes through [HinglishScript] first, as the recogniser's text does.
 */
class VoiceBreakSixTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))?.command

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "${bad.size} of ${said.size}:\n"), bad.isEmpty())
    }

    /**
     * Two levels of sure (the lead's rule after round 7). [sure]: the act itself, at once. [guess]: [MegCommand.Loose], which the chat
     * reads whole, or which she asks about offline. Each phrase of 71 to 74, 77 and 78 is pinned to one of the two, so a guess that
     * slips back into an act shows up here, and so does an act that starts to ask.
     */
    private fun sure(vararg said: String, ok: (MegCommand) -> Boolean) = check(said.toList()) { it != null && it !is MegCommand.Loose && ok(it) }
    private fun guess(vararg said: String, ok: (MegCommand) -> Boolean) = check(said.toList()) { it is MegCommand.Loose && ok(it.guess) }

    // ---- wrong actions ----

    /** "साढ़े चार" is half past four. She set four o'clock, and kept "lagao sadhe meeting ka" as the text. */
    @Test fun v63_saadheCharIsHalfPastFour() {
        val c = cmd("Reminder लगाओ साढ़े चार बजे meeting का।") as? MegCommand.SetReminder
        val at = c?.time as? ReminderWhen.At
        assertEquals("$c", 4 to 30, at?.hour to at?.minute)
    }

    @Test fun v64_breakMatLagaoSwitchesNothingOff() = check(listOf("abhi break mat lagao")) { it !is MegCommand.SetPref }

    @Test fun v65_aLimitAndARoadAreNotSongs() =
        check(listOf("speed limit saath pe laga do", "दफ्तर का रास्ता लगा दो")) { it !is MegCommand.PlayMusic }

    /** She asks "When?" of a driver who has just said when. */
    @Test fun v66_quarterPastSixIsATime() {
        val c = cmd("remind me at quarter past six to pick up aarohi") as? MegCommand.SetReminder
        val at = c?.time as? ReminderWhen.At
        assertEquals("$c", 6 to 15, at?.hour to at?.minute)
    }

    /** "No reminder called saare": "all of them" was looked up as a name. */
    @Test fun v67_saareRemindersAreAllOfThem() {
        val two = listOf(Reminder(1, 9_000_000L, "medicine", 0L), Reminder(2, 9_900_000L, "call mom", 0L))
        val out = Planner.plan(cmd("saare reminder hata do")!!, PlanContext(Lang.Hinglish, reminders = { two }))
        assertEquals("$out", listOf<Effect>(Effect.Unremind(listOf(1L, 2L))), (out as? Outcome.Done)?.effects)
    }

    @Test fun v68_parRuknaHaiIsNotPartOfTheStopsName() {
        val c = cmd("रास्ते में मिठाई की दुकान पर रुकना है") as? MegCommand.AddStop
        assertTrue("$c", c != null && "रुकना" !in c.query && "rukna" !in c.query)
    }

    /** English words the recogniser wrote in Hindi letters come back as "phorth blok", and the map is asked for that. */
    @Test fun v69_englishWordsInHindiLettersComeBackAsEnglish() {
        assertEquals("fourth block", HinglishScript.toLatin("फोर्थ ब्लॉक"))
        assertEquals("daftar", HinglishScript.toLatin("दफ्तर"))
    }

    // ---- left to the chat ----

    @Test fun v70_remindersAskedForInOtherWords() {
        check(listOf("wake me up to the parking meter at 4 pm", "don't let me forget the cake at five thirty", "das minute mein bata dena chai ka",
            "dedh ghante baad bolna gaadi hatani hai")) { it is MegCommand.SetReminder && it.time != null }
        check(listOf("what reminders do i have")) { it == MegCommand.Reminders }
    }

    /** Adding a stop changes the route: caught by a word or two, it is only a guess. */
    @Test fun v71_stopsAddedInOtherWords() = guess(
        "we need to grab coffee on the route put a cafe in", "add indian oil before the airport", "beech mein ek atm bhi daal do",
        "pehle medical store pe rukna hai",
    ) { it is MegCommand.AddStop }

    /** A removal that is the whole sentence is sure; one at the end of a remark is a guess. */
    @Test fun v72_stopsTakenOutByNameOrAllAtOnce() {
        sure("drop the coffee stop") { it == MegCommand.RemoveStop(name = "coffee") }
        sure("petrol pump wala stop hata do") { it == MegCommand.RemoveStop(name = "petrol pump") }
        sure("remove all the stops") { it == MegCommand.RemoveStop(all = true) }
        guess("i don't want to go via silk board any more take it out") { it == MegCommand.RemoveStop(name = "silk board") }
        guess("ab wahan nahi rukna stop nikaal do") { it is MegCommand.RemoveStop && !it.all }
    }

    /** Saving asks first in any case (its size), so a guess costs the driver nothing. */
    @Test fun v73_savingTheMapHere() = guess(
        "save this area for when there's no signal", "keep the maps of this place offline", "yahan ka map save kar lo",
        "network nahi milega aage map save kar do", "इस area का map offline save कर लो।",
    ) { it == MegCommand.Cockpit(CockpitAct.KeepArea) }

    /** A question with "show me on the map" in it. The three plain ones are pinned as sure in VoiceBreakEightTest (105). */
    @Test fun v74_trafficInOtherWords() = guess("jam kahan hai map pe dikha") { it == MegCommand.Cockpit(CockpitAct.Traffic(true)) }

    @Test fun v75_speedAndBreakRemindersInOtherWords() {
        // The limit has fixed steps: 110 becomes the nearest, and she says so, as long as she knows what was asked.
        fun set(key: String, option: String, vararg said: String) =
            check(said.toList()) { it is MegCommand.SetPref && it.key == key && (it.option == option || it.asked == option.toInt()) }
        set("speedReminder", "110", "tell me off when i go above a hundred and ten")
        set("speedReminder", "90", "make my speed alert ninety")
        set("speedReminder", "100", "sau se upar jaun to bata dena", "Speed alert hundred पे set करो।")
        set("speedReminder", "80", "अस्सी से ऊपर जाऊं तो बोल देना")
        set("breakReminder", "0", "stop nagging me about breaks")
    }

    /** Any command that is not an app to close or a note: none for this exists in the grammar yet. */
    @Test fun v76_forgettingRecentPlaces() = check(listOf("clear my recent places", "delete where i went from the map list", "हाल की जगहें मिटा दो")) {
        it != null && it !is MegCommand.Close && it !is MegCommand.Forget
    }

    @Test fun v77_whereToGoInOtherWords() {
        guess("get me to the domestic terminal", "mujhe majestic pahunchna hai", "gaadi phoenix mall ki taraf le lo") { it is MegCommand.Navigate }
        // "show the way" makes it a request to her, not a plan talked about
        sure("Whitefield जाना है, रास्ता दिखाओ।") { it == MegCommand.Navigate("whitefield") }
        guess("we are done driving there stop the directions") { it == MegCommand.StopNavigation }
        sure("kitni door reh gaya") { it is MegCommand.TripAsk }
    }

    /** A call or a message said loosely is a guess; music, the volume, a note and the fuel log are sure. */
    @Test fun v78_callsMessagesAndMusicInOtherWords() {
        guess("papa ko zara phone laga") { it == MegCommand.Call("papa") }
        guess("let priya know i'm ten minutes out") { it is MegCommand.Message && it.name == "priya" }
        sure("stick on some old lata songs") { it is MegCommand.PlayMusic }
        sure("knock the volume down a touch", "awaaz itni kyun kam hai badhao") { it is MegCommand.Volume }
        sure("i left the car at pillar c nine remember it") { it is MegCommand.Remember }
        sure("put in thirty five litres paid three thousand six hundred") { it == MegCommand.LogFuel(35.0, 3600) }
    }
}
