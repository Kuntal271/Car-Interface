package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The voice tester's phrases (test resources, voice/control-phrases*.tsv): what a driver says to close things and to work the cockpit,
 * as the recogniser writes it, and the songs, places, contacts and questions that only look like a control. A control must land on
 * its own kind of command; a trap must never become one.
 */
class ControlPhrasesTest {
    private class Line(val said: String, val does: String, val tag: String)

    private val lines = listOf("control-phrases", "control-phrases-unseen")
        .flatMap { checkNotNull(javaClass.getResourceAsStream("/voice/$it.tsv")).bufferedReader().readLines() }
        .map { it.split('\t') }.filter { it.size >= 4 }.map { Line(it[0], it[2], it[3].trim()) }

    private fun parts(said: String): List<MegCommand> =
        LocalGrammar.parse(said)?.command?.let { if (it is MegCommand.Multi) it.parts else listOf(it) }.orEmpty()

    private fun keys(said: String) = parts(said).mapNotNull(ActForms::of).toSet()

    @Test fun everyControlLandsOnItsOwnKindOfCommand() {
        val wrong = lines.filter { it.tag in MINE && it.tag !in GROWING }.filter { l -> keys(l.said).none { it in MINE.getValue(l.tag) } }
        val unknown = wrong.filter { it.said !in LEFT_TO_CHAT }
        assertTrue("${unknown.size} controls not understood:\n" + unknown.joinToString("\n") { "${it.tag}: ${it.said} -> ${parts(it.said)} (${it.does})" }, unknown.isEmpty())
        assertEquals("understood now: take them off the list", emptyList<String>(), LEFT_TO_CHAT.filter { s -> wrong.none { it.said == s } })
    }

    /** Settings and Home's tiles: many more ways to say them than the table of settings knows. The count may only go down. */
    @Test fun moreAndMoreSettingsAreUnderstood() {
        val missed = lines.filter { it.tag in GROWING }.filter { l -> keys(l.said).none { it in MINE.getValue(l.tag) } }
        assertTrue("${missed.size} not understood:\n" + missed.joinToString("\n") { "${it.tag}: ${it.said} -> ${parts(it.said)} (${it.does})" },
            missed.size <= SETTINGS_LEFT_TO_CHAT)
    }

    @Test fun noTrapBecomesAControl() {
        val taken = lines.filter { it.tag == "chat" }.filter { l -> keys(l.said).any { it in CONTROLS } }
        assertTrue("${taken.size} traps taken:\n" + taken.joinToString("\n") { "${it.said} -> ${parts(it.said)} (${it.does})" }, taken.isEmpty())
    }

    private companion object {
        val GROWING = setOf("setting", "home")
        const val SETTINGS_LEFT_TO_CHAT = 69

        val MINE = mapOf(
            "close" to setOf("close", "pause", "panel", "dismiss", "stop_nav"), "back" to setOf("back", "open", "home"), "brightness" to setOf("brightness"),
            "night" to setOf("night", "setting", "settings_page"), "screen" to setOf("standby"), "panel" to setOf("panel"), "drive" to setOf("drive_view", "open"),
            "setting" to setOf("setting", "engine_sound", "settings_page", "theme", "screen_control", "screen_block"), "home" to setOf("home_layout"),
            "map" to setOf("map", "split", "stop_nav"), "trips" to setOf("trips_data", "reset_trip", "open", "log_fuel"), "system" to setOf("radio", "settings_page"),
        )
        val CONTROLS = setOf("close", "back", "brightness", "night", "standby", "panel", "drive_view", "map", "trips_data", "camera", "radio", "dismiss",
            "setting", "home_layout")
        /** Said in a way no fixed phrase covers: her chat makes sense of these, with the same commands. */
        val LEFT_TO_CHAT = setOf(
            // one trip among many, or all of them: she asks which, or shows Trips
            "delete this trip", "delete all my trips", "remove yesterday's trip", "clear the trip history", "saare trips delete kar do",
            "show this week's trips", "is hafte ke trips dikhao", "show the whole route",
            "show me the full route", "poora raasta dikhao", "wipe all trips",
            // when the night colours come on by themselves, said in a way the settings do not know yet
            "use night colours when the headlights are on",
            "go dark when i turn the lights on", "never use night colours",
        )
    }
}
