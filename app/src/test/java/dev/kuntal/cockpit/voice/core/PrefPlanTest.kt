package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a setting asked for by voice comes to: the change and her words, "already", or why not, in a car and in Cockpit Lite. */
class PrefPlanTest {
    private val car = Settings()
    private val lite = Settings(carData = false)

    private fun plan(key: String, id: String, s: Settings = car, lang: Lang = Lang.En) = PrefPlan.plan(key, id, s, lang)

    @Test fun aChangeIsDoneAndSaidAsItReadsBack() {
        assertEquals(Outcome.Done(listOf(Effect.SetPref("clock", "H12")), "The clock is now 12-hour."), plan("clock", "H12"))
        val miles = PrefTable.of("speed")!!.option("MPH")!!.label
        assertEquals(Outcome.Done(listOf(Effect.SetPref("speed", "MPH")), "Speed is now $miles."), plan("speed", "MPH"))
        assertEquals(Outcome.Done(listOf(Effect.SetPref("chat", "off")), "Chat is now off."), plan("chat", "off"))
        assertEquals(Outcome.Done(listOf(Effect.SetPref("voice", "phone")), "My voice is now the phone's voice."), plan("voice", "phone"))
        assertEquals(Outcome.Done(listOf(Effect.SetPref("standby", "10")), "Standby is now 10 minutes."), plan("standby", "10"))
        assertEquals("The engine sound volume is now 40 percent.", (plan("engineVolume", "40") as Outcome.Done).says)
        // the same in Cockpit Lite for what does not need the car
        // unit labels are read from the table ("Fahrenheit" or "in Fahrenheit": the wording is the table's to choose)
        val f = PrefTable.of("temp")!!.option("F")!!.label
        assertTrue(f, "Fahrenheit" in f)
        assertEquals(Outcome.Done(listOf(Effect.SetPref("temp", "F")), "Temperature is now $f."), plan("temp", "F", lite))
    }

    @Test fun everyChoiceOfEverySettingPlansWithItsOwnEffect() {
        // a Bluetooth adapter chosen, so nothing is refused for want of one
        val s = car.copy(btAddress = "00:11:22:33:44:55").sanitized()
        for (spec in PrefTable.ALL.filter { it.shown() }) for (o in spec.options) {
            val out = plan(spec.key, o.id, s)
            if (spec.read(s) == o.id) {
                assertTrue("${spec.key}/${o.id}: $out", out is Outcome.Say && "already" in out.says)
            } else {
                assertTrue("${spec.key}/${o.id}: $out", out is Outcome.Done)
                assertEquals(listOf(Effect.SetPref(spec.key, o.id)), (out as Outcome.Done).effects)
                assertTrue(out.says, " is now " in out.says || " are now " in out.says)
            }
        }
    }

    @Test fun nothingToChangeIsAlready() {
        assertEquals(Outcome.Say("The clock is already 24-hour."), plan("clock", "H24"))
        assertEquals(Outcome.Say("Chat is already on."), plan("chat", "on"))
        assertEquals(Outcome.Say("Night colours are already at sunset."), plan("night", "Sunset"))
    }

    @Test fun carSettingsInCockpitLiteAreRefused() {
        PrefTable.ALL.filter { it.carOnly }.forEach { spec ->
            val o = spec.options.first { it.id != spec.read(lite) }
            val out = plan(spec.key, o.id, lite)
            assertTrue("${spec.key}: $out", out is Outcome.Say && "Cockpit Lite" in out.says)
            val asked = PrefPlan.ask(spec.key, lite, Lang.En)
            assertTrue("${spec.key}: $asked", asked is Outcome.Say && "Cockpit Lite" in asked.says)
        }
        assertEquals(Outcome.Say("Cockpit Lite doesn't read the car, so redline stays as it is; units, the clock and my voice are yours to change."), plan("redline", "6500", lite))
    }

    @Test fun bluetoothSourceNeedsAnAdapterChosen() {
        assertEquals(Outcome.Say("No Bluetooth adapter has been chosen yet. Pick one in Settings, under Connections."),
            plan("source", SourceKind.ObdBluetooth.name))
        val chosen = car.copy(btAddress = "00:11:22:33:44:55")
        assertEquals(Outcome.Done(listOf(Effect.SetPref("source", "ObdBluetooth")), "The data source is now the Bluetooth adapter."),
            plan("source", SourceKind.ObdBluetooth.name, chosen))
        // the Wi-Fi adapter needs nothing chosen
        assertTrue(plan("source", SourceKind.ObdTcp.name) is Outcome.Done)
    }

    @Test fun turningOffTheOnlyWakePhraseSaysWhatStillCallsHer() {
        assertEquals(setOf("hey_meg"), car.wakePhrases)
        val out = plan("wake:hey_meg", "off")
        assertEquals(Outcome.Done(listOf(Effect.SetPref("wake:hey_meg", "off")),
            "\"Hey Meg\" as a wake phrase is now off. No wake phrase is on now: the steering key and the mic button still call me."), out)
        // with another phrase still on, no note
        val two = car.copy(wakePhrases = setOf("hey_meg", "hey_girl"))
        assertEquals("\"Hey Meg\" as a wake phrase is now off.", (plan("wake:hey_meg", "off", two) as Outcome.Done).says)
        assertEquals("\"Hey girl\" as a wake phrase is now on.", (plan("wake:hey_girl", "on") as Outcome.Done).says)
    }

    @Test fun aRedlineAboveTheTachIsClampedAndSheSaysTheClampedValue() {
        val spec = PrefTable.of("redline")!!
        assertEquals(7000, car.tachMaxRpm)
        val after = spec.write(car, "8000").sanitized()
        assertEquals("7000", spec.read(after))
        assertEquals(Outcome.Done(listOf(Effect.SetPref("redline", "8000")), "The redline is now 7000 rpm."), plan("redline", "8000"))
        // shift light above the redline: the same
        assertEquals("The shift light is now 6000 rpm.", (plan("shift", "7000") as Outcome.Done).says)
    }

    @Test fun aClampedRedlineThatDoesNotMove() {
        // Fixed (QA's report): at the tach's top already, nothing changes, and she says so.
        val atTop = car.copy(redlineRpm = 7000)
        assertEquals(Outcome.Say("The redline is already 7000 rpm."), plan("redline", "8000", atTop))
    }

    @Test fun askAnswersTheValueNow() {
        assertEquals(Outcome.Say("The clock is 24-hour."), PrefPlan.ask("clock", car, Lang.En))
        assertEquals(Outcome.Say("Chat is on."), PrefPlan.ask("chat", car, Lang.En))
        assertEquals(Outcome.Say("My voice is Meg."), PrefPlan.ask("voice", car, Lang.En))
        assertEquals(Outcome.Say("The redline is 6000 rpm."), PrefPlan.ask("redline", car, Lang.En))
        assertEquals(Outcome.Say("Standby is off."), PrefPlan.ask("standby", lite, Lang.En))
        assertEquals(Outcome.Say("The clock 24-hour hai."), PrefPlan.ask("clock", car, Lang.Hinglish))
    }

    @Test fun unknownsAreSaidPlainly() {
        assertEquals(Outcome.Say("That one isn't a setting of mine; ask \"open settings\" and it's on the screen."), plan("nope", "on"))
        assertEquals(Outcome.Say("That one isn't a setting of mine; ask \"open settings\" and it's on the screen."), plan("clock", "H36"))
        assertEquals(Outcome.Say("That one isn't a setting of mine; ask \"open settings\" and it's on the screen."), PrefPlan.plan("clock", "H12", null, Lang.En))
        assertEquals(Outcome.Say("That one isn't a setting of mine; ask \"open settings\" and it's on the screen."), PrefPlan.ask("clock", null, Lang.En))
    }

    @Test fun theChatIsToldEverySettingAndOnlyTheCarsWhenThereIsACar() {
        val all = PrefPlan.facts(car).split("; ")
        assertEquals(PrefTable.ALL.filter { it.shown() }.map { "${it.say} ${it.label(car)}" }, all)
        val liteFacts = PrefPlan.facts(lite).split("; ")
        assertEquals(PrefTable.ALL.filter { it.shown() && !it.carOnly }.map { "${it.say} ${it.label(lite)}" }, liteFacts)
        PrefTable.ALL.filter { it.carOnly }.forEach { spec -> assertFalse(spec.say, liteFacts.any { it.startsWith(spec.say + " ") }) }
        assertTrue("the clock 24-hour" in all)
        assertTrue("the redline 6000 rpm" in all)
    }

    @Test fun hinglishWords() {
        val h = Lang.Hinglish
        assertEquals("The clock ab 12-hour hai.", (plan("clock", "H12", lang = h) as Outcome.Done).says)
        assertEquals(Outcome.Say("The clock pehle se 24-hour hai."), plan("clock", "H24", lang = h))
        assertTrue((plan("redline", "6500", lite, h) as Outcome.Say).says.startsWith("Cockpit Lite gaadi ka data nahi padhta"))
        assertEquals(Outcome.Say("Abhi koi Bluetooth adapter chuna nahi gaya. Settings mein Connections mein chuniye."),
            plan("source", "ObdBluetooth", lang = h))
        val noWake = (plan("wake:hey_meg", "off", lang = h) as Outcome.Done).says
        assertTrue(noWake, noWake.endsWith("Ab koi wake phrase on nahi hai: steering ka button aur mic button ab bhi mujhe bulate hain."))
        assertEquals(Outcome.Say("Chat on hai."), PrefPlan.ask("chat", car, h))
        assertEquals(Outcome.Say("Woh setting mere paas nahi hai; \"settings kholo\" boliye, screen pe mil jayegi."), plan("nope", "on", lang = h))
    }
}
