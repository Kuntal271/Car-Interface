package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Times and lengths as people say them (qa-voice 63, 66): saade, sava, paune, dedh, dhai, quarter past, half past, quarter to. A time
 * not fully understood is asked for ("When?"); none is ever set by a guess. And a "mat" switches a setting off only by its whole name (64).
 */
class SpokenTimesTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun at(s: String) = ((cmd(s) as MegCommand.SetReminder).time as? ReminderWhen.At)?.let { it.hour to it.minute }
    private fun mins(s: String) = ((cmd(s) as MegCommand.SetReminder).time as? ReminderWhen.In)?.minutes

    @Test fun clockTimesInEverySpelling() {
        mapOf(
            "sadhe char baje yaad dilana" to (4 to 30), "saadhe char baje yaad dilana" to (4 to 30), "saade 4 baje yaad dilana" to (4 to 30),
            "sawa paanch baje yaad dilana" to (5 to 15), "sava 5 baje yaad dilana" to (5 to 15), "paune chhe baje yaad dilana" to (5 to 45),
            "pone 6 baje yaad dilana" to (5 to 45), "dedh baje yaad dilana" to (1 to 30), "dhai baje yaad dilana" to (2 to 30),
            "dhaai baje yaad dilana" to (2 to 30), "remind me at quarter past six" to (6 to 15), "remind me at half past four" to (4 to 30),
            "remind me at quarter to six" to (5 to 45), "remind me at quarter to one" to (12 to 45), "remind me at five thirty" to (5 to 30),
        ).forEach { (s, want) -> assertEquals(s, want, at(s)) }
    }

    @Test fun minutesPastAndToAndTimesWithADot() {
        mapOf(
            "remind me at ten past six to call mom" to (6 to 10), "remind me at twenty to seven" to (6 to 40), "remind me at ten to five" to (4 to 50),
            "remind me at twenty five to one" to (12 to 35), "remind me at 5 minutes to 6" to (5 to 55), "remind me at five past nine" to (9 to 5),
            "paune ek baje yaad dilana" to (12 to 45), "remind me at 6.30 to call mom" to (6 to 30), "6.30 baje yaad dilana" to (6 to 30),
            "6:30 baje yaad dilana" to (6 to 30), "remind me at 6.30 pm" to (6 to 30), "saade 5 baje yaad dilana" to (5 to 30),
        ).forEach { (s, want) -> assertEquals(s, want, at(s)) }
        assertEquals("call mom", (cmd("remind me at ten past six to call mom") as MegCommand.SetReminder).text)
        assertEquals("call mom", (cmd("remind me at 6.30 to call mom") as MegCommand.SetReminder).text)
        assertEquals("fill 20.50 litres", (cmd("remind me at 6 to fill 20.50 litres") as MegCommand.SetReminder).text)
        assertEquals("a range is no clock time", 10, mins("5 to 10 minute baad yaad dilana"))
    }

    @Test fun lengthsInEverySpelling() {
        mapOf(
            "dedh ghante baad yaad dilana" to 90, "dhai ghante baad yaad dilana" to 150, "dhaai ghante baad yaad dilana" to 150,
            "sawa ghanta baad yaad dilana" to 75, "sawa do ghante baad yaad dilana" to 135, "saadhe teen ghante baad yaad dilana" to 210,
            "paune do ghante baad yaad dilana" to 105, "aadhe ghante baad yaad dilana" to 30,
        ).forEach { (s, want) -> assertEquals(s, want, mins(s)) }
    }

    /** A word of time left over: she asks "When?" and keeps only the driver's words. */
    @Test fun aTimeNotFullyUnderstoodIsAsked() {
        val c = cmd("remind me at sadhe paanch to call mom") as MegCommand.SetReminder
        assertNull("$c", c.time)
        assertEquals("call mom", c.text)
        assertEquals(MegCommand.SetReminder(ReminderWhen.At(5, 0), "i am late"), cmd("remind me at 5 that i am late"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(10), "eat half the cake"), cmd("remind me in 10 minutes to eat half the cake"))
    }

    @Test fun aMatSwitchesOffOnlyByTheWholeName() {
        assertTrue(cmd("abhi break mat lagao") !is MegCommand.SetPref)
        assertEquals(MegCommand.SetPref("breakReminder", "0"), cmd("break reminder mat lagao"))
        assertEquals(MegCommand.SetPref("speedReminder", "0"), cmd("speed reminder mat lagao"))
    }

    @Test fun allRemindersAreAll() {
        listOf("saare reminder hata do", "sab reminders cancel karo", "cancel all my reminders", "delete all reminders")
            .forEach { assertEquals(it, MegCommand.CancelReminder("all"), cmd(it)) }
        assertEquals(MegCommand.CancelReminder("cake"), cmd("cancel the cake reminder"))
    }
}
