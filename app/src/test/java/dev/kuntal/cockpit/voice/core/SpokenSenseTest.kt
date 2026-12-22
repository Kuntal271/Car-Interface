package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stands around a command ([Negation], [Correction], [Answers], [SpokenNames]): what it must catch, and what it must leave alone. */
class SpokenSenseTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val mom = Contact("Mom", listOf(PhoneNumber("+91 90000 00003", NumberType.Mobile)), 3)
    private val rahul = Contact("Rahul", listOf(PhoneNumber("+91 90000 00001", NumberType.Mobile), PhoneNumber("+91 90000 00009", NumberType.Work)), 1)
    private val ctx = PlanContext(Lang.En, contacts = { listOf(mom, rahul) })

    @Test fun `whatever is refused is not done, in every kind of command`() {
        val said = listOf(
            "don't call mom", "do not navigate to the airport", "never play that song", "please don't open settings", "i don't want to go to the airport",
            "you don't need to call rahul", "don't turn up the volume", "don't stop the navigation", "don't delete the last trip", "don't close youtube",
            "mom ko call mat karo", "call mat karo mom ko", "phone mat lagao mom ko", "airport mat chalo", "airport nahi jaana hai", "volume mat badhao",
            "gaana mat bajao", "gaana band mat karo", "navigation band mat karo", "youtube mat kholo", "settings mat kholo", "petrol pump nahi chahiye",
            "youtube band nahi karna", "यूट्यूब बंद मत करो", "गाना मत बजाओ", "मम्मी को फोन मत करो", "trip reset mat karo", "brightness kam mat karo",
        )
        assertEquals("done all the same", emptyList<String>(), said.filter { cmd(it) != null }.map { "$it -> ${cmd(it)}" })
    }

    @Test fun `a refused part of a longer request is not done`() {
        val c = cmd("open settings and mom ko call mat karo")
        assertTrue("$c", c !is MegCommand.Multi || c.parts.none { it is MegCommand.Call })
    }

    @Test fun `a no that is part of the command stays in it`() {
        assertEquals(MegCommand.Control(MediaCtl.Like(false)), cmd("don't play this again"))
        assertEquals(MegCommand.ScreenSwitch(whileMoving = false), cmd("don't use apps while driving"))
        assertEquals(MegCommand.PlayMusic("don t stop believin"), cmd("play don't stop believin"))
        assertEquals(MegCommand.PlayMusic("dil nahi lagta"), cmd("play dil nahi lagta"))
        assertTrue(cmd("tell mom don't wait for me") is MegCommand.Message)
        assertTrue(cmd("mom ko bolo ki khana mat banao") is MegCommand.Message)
        assertTrue(cmd("remember not to call mom") is MegCommand.Remember)
        assertEquals(MegCommand.Cancel, cmd("kuch nahi"))
        for (s in listOf("standby never", "night colours never", "night colours kabhi nahi")) assertTrue("$s -> ${cmd(s)}", cmd(s) is MegCommand.SetPref)
    }

    @Test fun `a correction leaves names and titles alone`() {
        assertEquals(MegCommand.PlayMusic("sorry not sorry"), cmd("play sorry not sorry"))
        assertEquals(MegCommand.PlayMusic("say no more"), cmd("play say no more"))
        assertEquals(MegCommand.PlayMusic("love me like you do"), cmd("play love me like you do"))
        assertEquals(MegCommand.Navigate("house no 5 mg road"), cmd("navigate to house no 5 mg road"))
        assertEquals(MegCommand.Navigate("no 5 church street"), cmd("navigate to no 5 church street"))
        assertTrue((cmd("tell mom sorry i am late") as MegCommand.Message).text.contains("sorry"))
        assertEquals(MegCommand.Control(MediaCtl.Repeat(Loop.Off)), cmd("no repeat"))
    }

    @Test fun `the last thing said is what is done`() {
        assertEquals(MegCommand.Navigate("railway station"), cmd("navigate to the airport no wait the railway station"))
        assertEquals(MegCommand.Navigate("railway station"), cmd("navigate to the airport no the railway station"))
        assertEquals(MegCommand.Call("rahul"), cmd("call mom sorry call rahul"))
        assertEquals(MegCommand.Navigate("airport"), cmd("no wait navigate to the airport"))
        assertNull("changed their mind, not clear to what", cmd("navigate to the airport no wait don't call mom"))
    }

    @Test fun `a yes taken back or put off is not a yes, and a no is never one`() {
        for (s in listOf("yes stop", "okay wait", "haan ruko", "yes later", "yes but change it", "no do it", "no yes")) {
            assertTrue(s, LocalGrammar.parseAnswer(s) != MegCommand.Yes)
        }
    }

    @Test fun `what people write in a message is not a refusal of it`() {
        for (s in listOf("no thanks", "sorry", "not now", "later")) {
            val out = Planner.answer(Question.WriteMessage(mom), s, ctx)
            assertTrue("$s -> $out", out is Outcome.Done)
        }
    }

    @Test fun `the rest of a request waits through which number too`() {
        val rest = listOf<MegCommand>(MegCommand.PlayMusic("arijit"))
        val first = Planner.answer(Question.PickContact(listOf(rahul, mom)), "rahul", ctx)
        assertEquals(rest, (Compound.then(first, rest, ctx) as Outcome.Ask).after)
    }

    @Test fun `half of the scale is said in percent too`() {
        val out = Planner.plan(cmd("volume 50 percent")!!, ctx.copy(volumeMax = 30)) as Outcome.Done
        assertEquals(listOf(Effect.SetVolume(15)), out.effects)
    }

    @Test fun `places, people and songs that only look odd still work`() {
        assertEquals(MegCommand.Call("mom"), cmd("call mom again"))
        assertEquals(MegCommand.FindNearby("pharmacy"), cmd("i need a pharmacy"))
        assertEquals(MegCommand.AddStop("starbucks"), cmd("add a stop at starbucks"))
        assertEquals(MegCommand.AddStop("petrol pump"), cmd("raste mein petrol pump"))
        assertEquals(MegCommand.LogFuel(30.0, 3200, null), cmd("filled 30 litres for 3200"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change done"))
        assertEquals(MegCommand.OpenScreen("home"), cmd("go home"))
    }

    @Test fun `a service done some vague time ago is not done today`() {
        for (s in listOf("oil change done ages ago", "oil change done nahi hua", "oil change not done")) assertTrue("$s -> ${cmd(s)}", cmd(s) !is MegCommand.MarkServiced)
        assertTrue(cmd("oil change done last month") is MarkServicedOn)
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change ho gaya"))
    }

    /** v46: the model answered in Devanagari, which is taken out; the full stop left behind is not an answer. */
    @Test fun `v46 punctuation alone is no reply`() {
        for (s in listOf("।", "मैं पीछे जा रही हूँ।", "...", "[warmly] ।", "?!")) assertNull(s, MegBrain.reply(s))
        assertEquals("Theek hai.", MegBrain.reply("Theek hai.")?.text)
        assertEquals("42", MegBrain.reply("42")?.text)
    }

    /** v47: "back" in front of a place is not the place's name, and alone it still goes back. */
    @Test fun `v47 wapas ghar is the way home`() {
        assertEquals(MegCommand.Navigate("home"), cmd("wapas ghar chalo"))
        assertEquals(MegCommand.Navigate("office"), cmd("wapas office chalo"))
        assertEquals(MegCommand.Navigate("home"), cmd("वापस घर चलो"))
        assertEquals(MegCommand.Close(CloseWhat.Back), cmd("wapas chalo"))
        assertEquals(MegCommand.Close(CloseWhat.Back), cmd("wapas jao"))
    }
}
