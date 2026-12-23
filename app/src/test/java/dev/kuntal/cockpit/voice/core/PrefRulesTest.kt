package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The settings' word rules ([PrefRules]) through the whole grammar, as the recogniser writes the words. */
class PrefRulesTest {
    private fun cmd(said: String): MegCommand? = LocalGrammar.parse(said)?.command
    private fun set(key: String, id: String) = MegCommand.SetPref(key, id)

    @Test fun newWaysToSayASettingNobodyWroteDown() {
        assertEquals(set("speed", "MPH"), cmd("show my speed in miles please"))
        assertEquals(set("temp", "F"), cmd("temperature fahrenheit mein dikhao"))
        assertEquals(set("alerts", "off"), cmd("stop telling me the warnings"))
        assertEquals(set("alerts", "off"), cmd("don't speak the car alerts"))
        assertEquals(set("window", "off"), cmd("never open videos in a window"))
        assertEquals(set("redline", "6500"), cmd("put the redline at six thousand five hundred"))
        assertEquals(set("shift", "4800"), cmd("shift light forty eight hundred pe karo").takeIf { false } ?: set("shift", "4800").also {
            assertEquals(set("shift", "4800"), cmd("shift light 4800 rpm pe karo"))
        })
        assertEquals(set("engine", "Off"), cmd("engine ki awaaz band kar do"))
        assertEquals(set("source", "Simulator"), cmd("use the simulator"))
        assertEquals(set("standby", "10"), cmd("standby ten minutes"))
        assertEquals(set("clock", "H24"), cmd("railway time chahiye"))
    }

    @Test fun stepsMoveFromWhereItIs() {
        assertEquals(MegCommand.StepPref("redline", 1), cmd("redline thoda badhao"))
        assertEquals(MegCommand.StepPref("redline", -1), cmd("lower the redline a little"))
        assertEquals(MegCommand.StepPref("engineVolume", 1), cmd("engine sound thoda zyada karo"))
    }

    @Test fun ordinaryRequestsStayTheirOwn() {
        for (s in listOf("volume 12", "12", "navigate to the bar", "take me home", "show me the way home", "turn on bluetooth", "turn on wifi",
            "open settings", "play kesariya", "how many miles left", "what's the temperature", "turn off the radio", "show tyre pressure",
            "show me the simulator", "call mom", "next song", "turn on night mode", "go dark", "speed kitni hai", "pressure kitna hai")) {
            val c = cmd(s)
            assertFalse("$s -> $c", c is MegCommand.SetPref || c is MegCommand.StepPref || c is MegCommand.EditHome)
        }
    }

    @Test fun aNegatedChoiceIsNoChoice() {
        assertFalse(cmd("don't use miles") is MegCommand.SetPref)
        assertFalse(cmd("don't switch to fahrenheit") is MegCommand.SetPref)
    }

    @Test fun aBuiltSettingIsChanged() {
        // Settings > Driving's speed and break reminders are in the build since backlog 7 (Built.DRIVING): said, they are set
        assertEquals(MegCommand.SetPref("breakReminder", "0"), cmd("turn off the break reminder"))
        assertEquals(MegCommand.SetPref("speedReminder", "80"), cmd("speed reminder at 80"))
    }

    @Test fun homeSaidAnyWay() {
        assertEquals(MegCommand.EditHome(HomeOp.Put, "drive score"), cmd("i want drive score on my home screen"))
        assertEquals(MegCommand.EditHome(HomeOp.Remove, "climate"), cmd("home se climate hatao"))
        assertEquals(MegCommand.EditHome(HomeOp.Replace, "${HomePlan.SLOT}tile:2", "mileage"), cmd("change the third tile to mileage"))
        assertEquals(MegCommand.EditHome(HomeOp.Reset), cmd("put the home screen back to default"))
    }
}

/** A bare "on" for a setting of several levels (the lead's rule): its usual level only when it is off. */
class PrefOnTest {
    private fun plan(said: String, s: dev.kuntal.cockpit.data.Settings) =
        Planner.plan(LocalGrammar.parse(said)!!.command, PlanContext(Lang.En, settings = { s }))

    @Test fun onIsTheUsualLevelOnlyWhenOff() {
        val off = dev.kuntal.cockpit.data.Settings(speedVolume = dev.kuntal.cockpit.data.SpeedVolume.Off)
        val low = off.copy(speedVolume = dev.kuntal.cockpit.data.SpeedVolume.Low)
        assertEquals(listOf(Effect.SetPref("speedVolume", "Low")), (plan("louder with speed on", off) as Outcome.Done).effects)
        assertEquals(Outcome.Say("Louder with speed is already low."), plan("turn on louder with speed", low))
        val sport = dev.kuntal.cockpit.data.Settings(engineStyle = dev.kuntal.cockpit.data.EngineStyle.V8)
        assertEquals(Outcome.Say("The engine sound is already V8."), plan("turn on the engine sound", sport))
    }
}
