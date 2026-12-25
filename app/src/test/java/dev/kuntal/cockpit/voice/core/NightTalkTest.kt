package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The night round of 24 December (docs/teams/findings/night/meg-core.md): what was seen, and what must stay as it was. */
class NightTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun book(vararg names: String) = names.map { Contact(it, listOf(PhoneNumber("98" + it.hashCode(), NumberType.Mobile))) }
    private fun find(said: String, vararg names: String) = ContactMatch.match(said, book(*names)).map { it.name }
    private val next = MegCommand.Media(MediaOp.Next)

    @Test fun m2_anotherOneIsNotASongsName() {
        listOf("dusra gaana lagao", "koi aur gaana lagao", "kuch aur lagao", "agla gaana chala do", "next gaana lagao", "ye gaana hatao dusra lagao",
            "gaana change karo", "ye gaana skip karo", "ek aur gaana sunao").forEach { assertEquals(it, next, cmd(it)) }
        listOf("ek aur sunao", "aur sunao", "aur kuch sunao").forEach { assertNull(it, cmd(it)) }
        assertEquals(MegCommand.SayAgain, cmd("phir se sunao"))
        listOf("dusra aadmi ke gaane lagao", "aur is pyaar bajao").forEach { assertTrue(it, cmd(it) is MegCommand.PlayMusic) }
        assertEquals(MegCommand.Control(MediaCtl.Restart), cmd("phir se chalao"))
    }

    @Test fun m11_anAppsNameAloneOpensTheApp() {
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE), cmd("YouTube chalao"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE), cmd("youtube open karo"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC), cmd("youtube music laga do"))
        mapOf("spotify lagao" to "spotify", "netflix chala do" to "netflix", "whatsapp chalao" to "whatsapp", "spotify open karo" to "spotify",
            "gaana app chalao" to "gaana").forEach { (s, app) -> assertEquals(s, MegCommand.OpenApp(app), cmd(s)) }
        assertEquals("the app itself (M15)", MegCommand.ShowApp(TaskSpecs.GOOGLE_MAPS), cmd("google maps chalao"))
        listOf("arijit ke gaane chalao", "tum hi ho lagao").forEach { assertTrue(it, cmd(it) is MegCommand.PlayMusic) }
        assertEquals(MegCommand.PlayOnYouTube("arijit"), cmd("youtube pe arijit lagao"))
        assertTrue("${cmd("gaana chalao")}", cmd("gaana chalao") !is MegCommand.OpenApp)
    }

    @Test fun m3_aChangeOfMindAfterARoadsName() {
        assertEquals(MegCommand.Navigate("brigade road"), cmd("navigate to mg road sorry brigade road"))
        assertEquals(MegCommand.Navigate("hosur road"), cmd("navigate to outer ring road no hosur road"))
        listOf("house no 5 mg road", "flat no five prestige towers", "block no c manyata").forEach { assertEquals(MegCommand.Navigate(it), cmd("navigate to $it")) }
    }

    @Test fun m3_theAnswerToWhereToIsCorrectedToo() {
        val ctx = PlanContext(Lang.En)
        fun to(s: String) = (Planner.answer(Question.Destination, s, ctx) as? Outcome.Done)?.nav?.destination
        assertEquals("railway station", to("airport no the railway station"))
        assertEquals("indiranagar", to("Indiranagar"))
        assertEquals("hebbal", to("mujhe hebbal jaana hai"))
        listOf("wait let me think", "ek minute sochne do", "umm").forEach { assertTrue(it, Planner.answer(Question.Destination, it, ctx) is Outcome.Ask) }
    }

    @Test fun m4_someoneSavedAsJustBhai() {
        assertEquals(listOf("Bhai"), find("bhai", "Bhai", "Bhai Jio", "Rahul"))
        assertEquals(listOf("Bhai"), find("भाई", "Bhai"))
        assertEquals(listOf("Uncle"), find("uncle", "Uncle", "Sharma Uncle"))
        assertEquals("two with it in the name are asked about", 2, find("uncle", "Sharma Uncle", "Verma Uncle").size)
        assertTrue(ContactMatch.sure("bhai", book("Bhai").single()))
        assertEquals(listOf("Ravi"), find("ravi bhai", "Ravi", "Bhai"))
        assertEquals(listOf("Sharma ji"), find("sharma", "Sharma ji"))
        assertEquals(listOf("Aarav Shah"), find("shah wala", "Aarav Shah", "Aarav Mehta"))
    }

    @Test fun m5_aHeartIsNotAName() {
        assertEquals(listOf("❤️ Mummy"), find("mummy", "❤️ Mummy", "Mummy Office"))
        assertEquals(listOf("Papa ❤️"), find("papa", "Papa ❤️", "Papa Office"))
        assertEquals("Calling Mummy.", SpokenForm.of("Calling ❤️ Mummy."))
        assertEquals("Fault P 0 3 0 0", SpokenForm.of("Fault P0300"))
    }

    @Test fun m7_aHindiNoIsNotLost() {
        val rain = MegBrain.reply("Aaj baarish नहीं hogi, chinta mat karo.")!!.text
        assertTrue(rain, "nahi" in rain)
        assertTrue(MegBrain.reply("Haan, tum left मत karo.")!!.text.contains("mat"))
        assertEquals("a word said twice on purpose stays", "Jaldi jaldi chalo.", MegBrain.reply("Jaldi jaldi chalo.")!!.text)
    }

    @Test fun m9_troubleIsNotAServiceDone() {
        listOf("brake fail ho gaya", "tyre phat gaya", "tyre burst ho gaya", "oil leak ho gaya", "engine oil khatam ho gaya", "insurance expire ho gaya",
            "insurance khatam ho gaya", "puc expire ho gaya", "insurance expired last month").forEach { s ->
            val c = cmd(s)
            assertFalse("$s -> $c", c is MegCommand.MarkServiced || c is MarkServicedOn)
        }
        listOf("oil change ho gaya", "insurance renew ho gaya", "got the tyres rotated").forEach { assertTrue(it, cmd(it) is MegCommand.MarkServiced) }
    }
}
