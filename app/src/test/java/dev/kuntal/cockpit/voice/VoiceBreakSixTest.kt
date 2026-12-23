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

    private fun act(said: List<String>, want: CockpitAct) = check(said) { meant(it) == MegCommand.Cockpit(want) }

    /**
     * Two levels of sure (the lead's rule after round 7): these kinds are caught by a word or two, so they come back as a guess
     * ([MegCommand.Loose]) that the chat reads whole, or that she asks about offline. Changed openly by team meg: v71 to v74, v77, v78's
     * call, and v72's two sentences with words around the removal now expect the guess, no longer the act.
     */
    private fun meant(c: MegCommand?): MegCommand? = (c as? MegCommand.Loose)?.guess ?: c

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

    @Test fun v71_stopsAddedInOtherWords() = check(
        listOf("we need to grab coffee on the route put a cafe in", "add indian oil before the airport", "beech mein ek atm bhi daal do",
            "pehle medical store pe rukna hai", "Route में एक stop add करो, Nandini milk parlour."),
    ) { meant(it) is MegCommand.AddStop }

    @Test fun v72_stopsTakenOutByNameOrAllAtOnce() = check(
        listOf("drop the coffee stop", "i don't want to go via silk board any more take it out", "petrol pump wala stop hata do",
            "ab wahan nahi rukna stop nikaal do", "remove all the stops"),
    ) { meant(it) is MegCommand.RemoveStop }

    @Test fun v73_savingTheMapHere() = act(
        listOf("save this area for when there's no signal", "keep the maps of this place offline", "yahan ka map save kar lo",
            "network nahi milega aage map save kar do", "इस area का map offline save कर लो।"),
        CockpitAct.KeepArea,
    )

    @Test fun v74_trafficInOtherWords() {
        act(listOf("turn the traffic layer on", "jam kahan hai map pe dikha"), CockpitAct.Traffic(true))
        act(listOf("hide the traffic colours", "traffic wali lines hata do"), CockpitAct.Traffic(false))
    }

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
        check(listOf("get me to the domestic terminal", "mujhe majestic pahunchna hai", "gaadi phoenix mall ki taraf le lo",
            "Whitefield जाना है, रास्ता दिखाओ।")) { meant(it) is MegCommand.Navigate }
        check(listOf("we are done driving there stop the directions")) { meant(it) == MegCommand.StopNavigation }
        check(listOf("kitni door reh gaya")) { it is MegCommand.TripAsk }
    }

    @Test fun v78_callsMessagesAndMusicInOtherWords() {
        check(listOf("papa ko zara phone laga")) { meant(it) is MegCommand.Call }
        check(listOf("let priya know i'm ten minutes out")) { meant(it) is MegCommand.Message }
        check(listOf("stick on some old lata songs")) { it is MegCommand.PlayMusic }
        check(listOf("knock the volume down a touch", "awaaz itni kyun kam hai badhao")) { it is MegCommand.Volume }
        check(listOf("i left the car at pillar c nine remember it")) { it is MegCommand.Remember }
        check(listOf("put in thirty five litres paid three thousand six hundred")) { it == MegCommand.LogFuel(35.0, 3600) }
    }
}
