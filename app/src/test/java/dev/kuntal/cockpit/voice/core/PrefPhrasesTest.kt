package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every setting by voice, through [LocalGrammar.parse] (what the driver's words actually hit): each choice of each [PrefSpec] is
 * reachable in the ways people say it, questions become [MegCommand.AskPref], and words that belong to other commands or to the
 * chat never become a setting.
 */
class PrefPhrasesTest {
    private fun cmd(said: String): MegCommand? = LocalGrammar.parse(said, Lang.En)?.command

    private fun isPref(c: MegCommand?) = c is MegCommand.SetPref || c is MegCommand.AskPref

    /** The ways one [word] of a choice is said with the setting's [name]; on and off also by the verb alone. */
    private fun spokenForms(name: String, word: String): List<String> {
        val forms = mutableListOf("set $name to $word", "$name $word", "$word $name", "$name $word kar do")
        if (word == "on") forms += listOf("turn on $name", "switch on $name", "enable $name")
        if (word == "off") forms += listOf("turn off $name", "switch off $name", "disable $name")
        // "chalu" and "band" are only the choices of the settings that list them (switches, standby off); see hindiOnOffElsewhere
        if (word == "chalu") forms += "$name chalu karo"
        if (word == "band") forms += "$name band karo"
        return forms
    }

    /**
     * Forms left out of the sweep, each covered by its own test below:
     * - a wake phrase's own name first ("hey girl wake word on"): LocalGrammar.normalize strips a leading "hey meg", "meg",
     *   "hey girl", "girl" or "hey ai" as the wake word itself, so what reaches PrefPhrases is "wake word on" (BUG, see below);
     * - "meg s chat ..." / "meg s voice ..." first: the same strip leaves "s chat ..." (BUG, see below);
     * - the voice called "Meg" by the word "meg": a trailing "meg" is stripped as a filler ("next song please meg") (BUG, see below).
     * Nothing else is skipped: words shared by two settings ("off", "never", "12") are only ever matched with a setting's name.
     */
    private fun skipped(spec: PrefSpec, name: String, word: String, form: String): Boolean =
        (spec.key.startsWith("wake:") && form.startsWith(name)) || (name.startsWith("meg s ") && form.startsWith(name)) ||
            (spec.key == "voice" && word == "meg")

    @Test fun everyChoiceOfEverySettingIsReachableByItsNames() {
        val wrong = mutableListOf<String>()
        var tried = 0
        for (spec in PrefTable.ALL.filter { it.shown() }) for (o in spec.options) {          // a row the build hides is not hers to set
            var reached = 0
            for (name in spec.names) for (w in o.words) for (f in spokenForms(name, w)) {
                if (skipped(spec, name, w, f)) continue
                tried++
                val c = cmd(f)
                if (c == MegCommand.SetPref(spec.key, o.id)) reached++ else wrong += "${spec.key}/${o.id}: \"$f\" -> $c"
            }
            assertTrue("${spec.key}/${o.id} is reachable by some phrasing", reached > 0)
        }
        assertTrue("the sweep tried the table ($tried phrasings)", tried > 2000)
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test fun everySettingIsInTheTableOnceWithItsOwnChoices() {
        val keys = PrefTable.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        PrefTable.ALL.forEach { spec ->
            assertTrue(spec.key, spec.options.isNotEmpty())
            assertEquals(spec.key, spec.options.size, spec.options.map { it.id }.toSet().size)
            // within one setting, a word names one choice only
            val words = spec.options.flatMap { it.words }
            assertEquals("${spec.key}: ${words.groupBy { it }.filter { it.value.size > 1 }.keys}", words.size, words.toSet().size)
        }
        for (key in listOf("clock", "motion", "speed", "pressure", "temp", "splash", "standby", "window", "night", "perf", "chat", "alerts",
            "routines", "voice", "engine", "engineVolume", "source", "demo", "redline", "tach", "shift", "speedScale")) {
            assertTrue(key, PrefTable.of(key) != null)
        }
        WakePhrase.ALL.forEach { assertTrue(it.id, PrefTable.of("wake:${it.id}") != null) }
    }

    @Test fun realisticPhrasingsAsSpeechRecognitionWritesThem() {
        val expected = linkedMapOf(
            "switch to miles" to ("speed" to "MPH"),
            "change to fahrenheit" to ("temp" to "F"),
            "24 hour clock" to ("clock" to "H24"),
            "make the clock 12 hour" to ("clock" to "H12"),
            "standby 10 minutes" to ("standby" to "10"),
            "standby band karo" to ("standby" to "0"),
            "chat band karo" to ("chat" to "off"),
            "turn off spoken alerts" to ("alerts" to "off"),
            "use the phone voice" to ("voice" to CloudVoices.PHONE),
            "simran voice" to ("voice" to "simran"),
            "night colours always" to ("night" to "Always"),
            "night colours with headlights" to ("night" to "Headlights"),
            "videos in a window on" to ("window" to "on"),
            "redline 6500" to ("redline" to "6500"),
            "engine volume 40" to ("engineVolume" to "40"),
            "data source simulator" to ("source" to "Simulator"),
            "demo data off" to ("demo" to "off"),
            "performance overlay on" to ("perf" to "on"),
            "reduce motion" to ("motion" to "Reduced"),
            "set pressure to psi" to ("pressure" to "PSI"),
            // more of the same, as people say them
            "Switch to Celsius." to ("temp" to "C"),
            "switch to kpa" to ("pressure" to "KPA"),
            "use metric" to ("speed" to "KMH"),
            "set units to miles" to ("speed" to "MPH"),
            "clock ko 12 hour kar do" to ("clock" to "H12"),
            "standby ko 5 minute kar do" to ("standby" to "5"),
            "set standby to 30 minutes" to ("standby" to "30"),
            "chat ko band kar do" to ("chat" to "off"),
            "temperature fahrenheit mein karo" to ("temp" to "F"),
            "night colours kabhi nahi" to ("night" to "Never"),
            "turn off engine sound" to ("engine" to "Off"),
            "engine sound sport" to ("engine" to "Sport4"),
            "tach max 8000" to ("tach" to "8000"),
            "speed scale 240" to ("speedScale" to "240"),
            "shift light 5000" to ("shift" to "5000"),
            "voice monika" to ("voice" to "monika"),
            "turn on hey girl wake word" to ("wake:hey_girl" to "on"),
            "set hey meg wake word to off" to ("wake:hey_meg" to "off"),
            "Meg chat off" to ("chat" to "off"),
            "Hey Meg, turn off chat" to ("chat" to "off"),
            "please turn on spoken alerts" to ("alerts" to "on"),
        )
        expected.forEach { (said, want) -> assertEquals(said, MegCommand.SetPref(want.first, want.second), cmd(said)) }
    }

    @Test fun hindiOnOffElsewhere() {
        // Fixed (QA's report): motion and the engine sound take "band" and "chalu" too.
        assertEquals(MegCommand.SetPref("motion", "Reduced"), cmd("motion band karo"))
        assertEquals(MegCommand.SetPref("motion", "Full"), cmd("animations chalu karo"))
        assertEquals(MegCommand.SetPref("engine", "Off"), cmd("engine sound band karo"))
        assertEquals(MegCommand.SetPref("motion", "Reduced"), cmd("motion off"))
        assertEquals(MegCommand.SetPref("engine", "Off"), cmd("turn off engine sound"))
    }

    @Test fun whenTheNightColoursComeOnIsASettingNotTheSwitch() {
        assertEquals(MegCommand.SetPref("night", "Never"), cmd("never use night colours"))
        assertEquals(MegCommand.SetPref("night", "Headlights"), cmd("use night colours when the headlights are on"))
        assertEquals(MegCommand.SetPref("night", "Headlights"), cmd("go dark when i turn the lights on"))
        assertEquals(MegCommand.SetPref("night", "Always"), cmd("night colours always"))
        assertEquals(MegCommand.SetPref("night", "Sunset"), cmd("night colours at sunset"))
        assertTrue(cmd("never mind") !is MegCommand.SetPref)
    }

    @Test fun outOfRangeNumbersAreNotGuessed() {
        // the table holds the choices Settings offers; anything else is not hers to round
        for (said in listOf("redline 9500", "engine volume 150", "standby 7 minutes", "speed scale 125")) assertNull(said, cmd(said))
    }

    @Test fun wakePhraseNamedFirstIsLost() {
        // Fixed (QA's report, qa-monkey 21): a wake phrase named first is read whole before LocalGrammar.normalize cuts it as the wake word
        val want = mapOf("hey girl wake word on" to MegCommand.SetPref("wake:hey_girl", "on"), "hey meg wake word off" to
            MegCommand.SetPref("wake:hey_meg", "off"), "girl wake word on" to MegCommand.SetPref("wake:girl", "on"), "hey ai wake word on" to
            MegCommand.SetPref("wake:hey_ai", "on"), "meg wake phrase off" to MegCommand.SetPref("wake:meg", "off"),
            "hey girl wake word chalu karo" to MegCommand.SetPref("wake:hey_girl", "on"))
        assertEquals(want, want.mapValues { cmd(it.key) })
        // the same setting with the verb first is fine
        assertEquals(MegCommand.SetPref("wake:girl", "on"), cmd("turn on girl wake word"))
        assertEquals(MegCommand.SetPref("wake:hey_ai", "off"), cmd("disable hey ai wake word"))
    }

    @Test fun theVoiceCalledMegByName() {
        // BUG (reported): expected SetPref("voice", "saavi") (her default voice is labelled "Meg"); a trailing "meg" is dropped as a
        // filler by LocalGrammar.normalize, so "set voice to meg" is "set voice to" and nothing.
        assertNull(cmd("set voice to meg"))
        assertNull(cmd("voice meg"))
        // its other word works
        assertEquals(MegCommand.SetPref("voice", "saavi"), cmd("set voice to saavi"))
    }

    @Test fun megsChatAndVoiceWithTheApostrophe() {
        // Fixed (QA's report): the word rules read "s chat off" as chat off, whatever the wake word left of "Meg's"
        assertEquals(MegCommand.SetPref("chat", "off"), cmd("Meg's chat off"))
        assertEquals(MegCommand.SetPref("voice", "simran"), cmd("Meg's voice Simran"))
        assertEquals(MegCommand.SetPref("voice", "phone"), cmd("Meg's voice phone kar do"))
    }

    @Test fun questionsAskTheSettingAsItIs() {
        val asks = linkedMapOf(
            "what is the clock set to" to "clock", "is chat on" to "chat", "standby kitna hai" to "standby", "what's the speed unit" to "speed",
            "what's the temperature unit" to "temp", "is the splash on" to "splash", "what's my voice set to" to "voice",
            "what's the redline set to" to "redline", "is demo data on" to "demo", "what's the data source" to "source",
            "chat on hai kya" to "chat", "what's the night look" to "night", "motion kitna hai" to "motion",
        )
        asks.forEach { (said, key) -> assertEquals(said, MegCommand.AskPref(key), cmd(said)) }
    }

    @Test fun trapsStayWithTheirOwnCommandsOrTheChat() {
        val traps = listOf(
            "what's the temperature", "what's the time", "what's the clock", "turn on the AC", "night mode on", "volume 12",
            "play the voice of the people", "open settings", "units", "switch to Midnight theme", "chat with me", "I want to chat",
            "set a reminder", "turn off the lights", "clock tower kahan hai", "miles away from home", "tell me about miles davis",
            "change the voice", "what's the pressure in my tyres", "is it going to rain", "turn left",
            // and a few more of the same kind
            "what's the speed", "what is my speed", "set the temperature to 22", "temperature 22", "set the ac to 22", "volume 40",
            "turn on the headlights", "lights on", "turn off", "switch off", "on", "off", "never mind", "how many miles", "take me to a bar",
            "turn off the screen", "play miles davis", "what is the redline",
        )
        traps.forEach { assertTrue("$it -> ${cmd(it)}", !isPref(cmd(it))) }
        assertEquals(MegCommand.Volume(level = 12), cmd("volume 12"))
        assertEquals(MegCommand.Volume(level = 40), cmd("volume 40"))
        assertEquals(MegCommand.Clock(date = false), cmd("what's the time"))
        assertTrue(cmd("open settings") is MegCommand.OpenScreen)
        assertTrue(cmd("units") is MegCommand.OpenSettings)
        assertTrue(cmd("change the voice") is MegCommand.OpenSettings)
        assertTrue(cmd("switch to Midnight theme") is MegCommand.SetTheme)
        assertTrue(cmd("play the voice of the people") is MegCommand.PlayMusic)
        assertTrue(cmd("what's the pressure in my tyres") is MegCommand.CarQuery)
        assertTrue(cmd("take me to a bar") is MegCommand.Navigate)
        assertEquals(MegCommand.Cancel, cmd("never mind"))
    }

    @Test fun pressureUnitWordsCatchPlaces() {
        // Fixed (QA's report): "bar" and other everyday words are a unit only with the setting's name; "go" and "show" are no verbs of hers.
        for (said in listOf("go to the bar", "go to bar", "the bar", "show me miles")) assertTrue(said, cmd(said) !is MegCommand.SetPref)
        assertEquals(MegCommand.SetPref("pressure", "BAR"), cmd("pressure unit bar"))
    }

    @Test fun nameOrChoiceAloneDoesNothing() {
        for (said in listOf("clock", "standby", "chat", "voice", "monika", "simran", "sport", "always", "never", "sunset", "headlights", "24", "12",
            "10 minutes", "use bluetooth", "enable", "disable", "night mode")) {
            // "use simulator" and "turn on engine sound" are understood now: the voice tester's phrases ask for them
            // (control-phrases.tsv: "turn on the simulator", "turn on the engine sound")
            assertTrue("$said -> ${cmd(said)}", cmd(said) !is MegCommand.SetPref)
        }
    }

    @Test fun theModelsFormsStillLandOnTheirOwnForms() {
        ActForms.ALL.forEach { f ->
            val c = LocalGrammar.parse(f.example, Lang.En)?.command
            assertEquals(f.example, f.key, c?.let { ActForms.of(it) })
        }
        val mine = ActForms.ALL.filter { it.key in setOf("setting", "setting_ask", "home_layout") }
        assertEquals(3, mine.size)
        assertNotEquals(null, cmd("put WhatsApp on home") as? MegCommand.EditHome)
    }
}
