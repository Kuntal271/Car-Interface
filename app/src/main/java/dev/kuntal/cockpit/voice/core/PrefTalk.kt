package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.ClockFormat
import dev.kuntal.cockpit.data.EngineSoundLevel
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.WakePhrases

/*
 * Every setting by voice (the owner: "she can do anything on the cockpit"): one table entry per setting, what it is called, its
 * choices and the words for each, and how it is read from and written to [Settings]. The parser ([PrefPhrases]), the planner
 * ([PrefPlan]), the chat's facts and the tests all read this one table, so a setting is never said one way and changed another.
 * Theme, Settings pages and screen control stay in SettingsTalk.kt.
 */

/** One choice of a setting: its stored [id], the [words] that name it, and the [label] she says. */
data class PrefOption(val id: String, val words: List<String>, val label: String)

/**
 * One setting. [names]: what people call it. [say]: how she names it ("the clock"). [read]/[write]: its value as an option id.
 * [carOnly]: it does nothing without car data (Cockpit Lite refuses it). [alone]: its option words are unique enough to be said
 * without the setting's name ("switch to miles").
 */
class PrefSpec(
    val key: String,
    val names: List<String>,
    val say: String,
    val options: List<PrefOption>,
    val read: (Settings) -> String,
    val write: (Settings, String) -> Settings,
    val carOnly: Boolean = false,
    val alone: Boolean = false,
) {
    fun option(id: String): PrefOption? = options.firstOrNull { it.id == id }
    fun label(s: Settings): String = option(read(s))?.label ?: read(s)
}

private fun opt(id: String, label: String, vararg words: String) = PrefOption(id, (words.toList() + label).map { PrefWords.norm(it) }.distinct(), label)
private val ON = opt("on", "on", "on", "chalu", "chaalu", "enabled", "enable")
private val OFF = opt("off", "off", "off", "band", "bandh", "disabled", "disable")
private fun onOff(get: (Settings) -> Boolean, set: (Settings, Boolean) -> Settings): Triple<List<PrefOption>, (Settings) -> String, (Settings,
    String) -> Settings> =
    Triple(listOf(ON, OFF), { s -> if (get(s)) "on" else "off" }, { s, id -> set(s, id == "on") })

private fun switch(key: String, say: String, names: List<String>, carOnly: Boolean = false, get: (Settings) -> Boolean, set: (Settings,
    Boolean) -> Settings): PrefSpec {
    val (o, r, w) = onOff(get, set)
    return PrefSpec(key, names, say, o, r, w, carOnly)
}

// The ranges Settings > Vehicle allows (Settings.sanitized clamps to the same), in its steps.
private const val RPM_MAX = 9000
private const val RPM_STEP = 100
private const val REDLINE_MIN = 3000
private const val TACH_MIN = 5000
private const val SHIFT_MIN = 2000
private const val SCALE_MIN = 120
private const val SCALE_MAX = 300
private const val SCALE_STEP = 10

private fun numbers(range: IntProgression, unit: String) = range.map { opt(it.toString(), "$it $unit".trim(), "$it", "$it $unit") }

/** The table. */
object PrefTable {
    val ALL: List<PrefSpec> by lazy { basics() + voice() + car() + wake() }

    fun of(key: String): PrefSpec? = ALL.firstOrNull { it.key == key }

    private fun basics() = listOf(
        PrefSpec("clock", listOf("clock", "clock format", "time format", "ghadi"), "the clock",
            listOf(opt("H24", "24-hour", "24 hour", "24 hours", "24 hr", "24", "twenty four hour"), opt("H12", "12-hour", "12 hour", "12 hours",
                "12 hr", "12", "am pm", "twelve hour")),
            { it.clock.name }, { s, id -> s.copy(clock = ClockFormat.valueOf(id)) }),
        PrefSpec("motion", listOf("motion", "animations", "animation", "reduce motion"), "motion",
            listOf(opt("Full", "full", "on", "normal", "chalu"), opt("Reduced", "reduced", "off", "less", "minimal", "reduce", "band")),
            { it.motion.name }, { s, id -> s.copy(motion = MotionMode.valueOf(id)) }),
        PrefSpec("speed", listOf("speed unit", "speed units", "distance unit", "distance units", "units", "unit"), "speed",
            listOf(opt("KMH", "in km/h", "km/h", "kmh", "km h", "kilometres", "kilometers", "km", "metric", "kilometre", "kilometer"), opt("MPH",
                "in miles", "miles", "mph", "miles per hour", "mile", "imperial")),
            { it.speedUnit.name }, { s, id -> s.copy(speedUnit = SpeedUnit.valueOf(id)) }, alone = true),
        PrefSpec("pressure", listOf("pressure unit", "pressure units", "tyre pressure unit", "pressure"), "pressure",
            listOf(opt("BAR", "in bar", "bar"), opt("PSI", "in psi", "psi"), opt("KPA", "in kPa", "kpa", "kilopascal", "kilopascals")),
            { it.pressureUnit.name }, { s, id -> s.copy(pressureUnit = PressureUnit.valueOf(id)) }, alone = true),
        PrefSpec("temp", listOf("temperature unit", "temperature units", "temp unit", "temperature"), "temperature",
            listOf(opt("C", "in Celsius", "celsius", "centigrade", "degrees celsius"), opt("F", "in Fahrenheit", "fahrenheit", "degrees fahrenheit")),
            { it.tempUnit.name }, { s, id -> s.copy(tempUnit = TempUnit.valueOf(id)) }, alone = true),
        switch("splash", "the start-up splash", listOf("start up splash", "startup splash", "splash", "splash screen", "boot splash", "start up screen"),
            get = { it.bootSplash }, set = { s, v -> s.copy(bootSplash = v) }),
        PrefSpec("standby", listOf("standby", "standby time", "screen standby", "standby timer", "clock screen"), "standby",
            Standby.CHOICES.map { m -> if (m == 0) opt("0", "off", "off", "never", "band") else opt("$m", "$m minutes", "$m minutes", "$m minute",
                "$m min", "$m") },
            { it.standbyMin.toString() }, { s, id -> s.copy(standbyMin = id.toInt()) }),
        switch("window", "videos in a window", listOf("videos in a window", "video in a window", "music in a window", "window mode", "video window"),
            get = { it.musicInWindow }, set = { s, v -> s.copy(musicInWindow = v) }),
        PrefSpec("night", listOf("night colours", "night colors", "night look", "night theme", "night mode", "go dark"), "night colours",
            listOf(opt("Sunset", "at sunset", "sunset", "auto", "automatic", "after sunset"), opt("Headlights", "with the headlights", "headlights",
                "lights", "with headlights", "with lights",
                "when the headlights are on", "when headlights are on", "when the lights are on", "when i turn the lights on"),
                opt("Always", "always", "always on", "hamesha"), opt("Never", "never", "kabhi nahi")),
            { it.nightLook.name }, { s, id -> s.copy(nightLook = NightLook.valueOf(id)) }),
        switch("perf", "the performance overlay", listOf("performance overlay", "perf overlay", "fps overlay", "fps counter"),
            get = { it.perfOverlay }, set = { s, v -> s.copy(perfOverlay = v) }),
    )

    private fun voice() = listOf(
        switch("chat", "chat", listOf("chat", "meg chat", "your chat", "meg s chat"), get = { it.megChat }, set = { s, v -> s.copy(megChat = v) }),
        switch("alerts", "spoken alerts", listOf("spoken alerts", "car alerts", "voice alerts", "alerts"), get = { it.spokenAlerts }, set = { s,
            v -> s.copy(spokenAlerts = v) }),
        switch("routines", "usual trips", listOf("usual trips", "usual trip", "trip suggestions", "routines", "routine trips"),
            get = { it.megRoutines }, set = { s, v -> s.copy(megRoutines = v) }),
        PrefSpec("voice", listOf("voice", "your voice", "meg s voice", "meg voice"), "my voice",
            CloudVoices.ALL.map { opt(it.key, it.name, it.name, it.key) } + opt(CloudVoices.PHONE, "the phone's voice", "phone", "phone voice",
                "phone s voice", "offline voice", "phone wali"),
            { it.megVoice }, { s, id -> s.copy(megVoice = id) }),
    )

    private fun car() = listOf(
        PrefSpec("engine", listOf("engine sound", "engine note", "engine sound style"), "the engine sound",
            EngineStyle.entries.map { e -> PrefOption(e.name, (listOf(e.label) + extraEngineWords(e)).map { PrefWords.norm(it) }.distinct(), e.label) },
            { it.engineStyle.name }, { s, id -> s.copy(engineStyle = EngineStyle.valueOf(id)) }, carOnly = true),
        PrefSpec("engineVolume", listOf("engine sound volume", "engine volume", "engine note volume"), "the engine sound volume",
            numbers(0..EngineSoundLevel.MAX, "percent"), { it.engineVolume.toString() }, { s, id -> s.copy(engineVolume = id.toInt().coerceIn(0,
                EngineSoundLevel.MAX)) }, carOnly = true),
        PrefSpec("source", listOf("data source", "car data source", "source", "obd source"), "the data source",
            listOf(opt(SourceKind.Simulator.name, "the simulator", "simulator", "sim", "demo"), opt(SourceKind.ObdTcp.name, "the Wi-Fi adapter",
                "wifi adapter", "wi fi adapter", "wifi obd", "tcp adapter", "wifi"),
                opt(SourceKind.ObdBluetooth.name, "the Bluetooth adapter", "bluetooth adapter", "bluetooth obd", "bluetooth")),
            { it.source.name }, { s, id -> s.copy(source = SourceKind.valueOf(id)) }, carOnly = true),
        switch("demo", "demo data", listOf("demo data", "demo mode", "mock data"), carOnly = true, get = { it.demoData }, set = { s,
            v -> s.copy(demoData = v) }),
        PrefSpec("redline", listOf("redline", "red line", "redline rpm"), "the redline", numbers(REDLINE_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.redlineRpm.toString() }, { s, id -> s.copy(redlineRpm = id.toInt()) }, carOnly = true),
        PrefSpec("tach", listOf("tach max", "tachometer max", "tachometer", "rev counter max", "tach"), "the tachometer's top",
            numbers(TACH_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.tachMaxRpm.toString() }, { s, id -> s.copy(tachMaxRpm = id.toInt()) }, carOnly = true),
        PrefSpec("shift", listOf("shift light", "shift point", "shift rpm", "shift light rpm"), "the shift light",
            numbers(SHIFT_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.shiftRpm.toString() }, { s, id -> s.copy(shiftRpm = id.toInt()) }, carOnly = true),
        PrefSpec("speedScale", listOf("speed scale", "speedometer scale", "speedometer max", "speedo max"), "the speedometer's top",
            numbers(SCALE_MIN..SCALE_MAX step SCALE_STEP, "km/h"),
            { it.speedScaleKmh.toString() }, { s, id -> s.copy(speedScaleKmh = id.toInt()) }, carOnly = true),
    )

    /** Each wake phrase on its own ("Hey girl wake word off"). Turning the last one off is allowed: the key and the mic still call her. */
    private fun wake() = WakePhrase.ALL.map { w ->
        val n = PrefWords.norm(w.label)
        PrefSpec("wake:${w.id}", listOf("$n wake word", "$n wake phrase", "$n wake up word"), "\"${w.label}\" as a wake phrase", listOf(ON, OFF),
            { s -> if (w.id in s.wakePhrases) "on" else "off" },
            { s, id -> s.copy(wakePhrases = WakePhrases.clean(if (id == "on") s.wakePhrases + w.id else s.wakePhrases - w.id)) })
    }
}

/** Spoken forms of an engine sound beyond its label ("sport four", "band" for off). */
private fun extraEngineWords(e: EngineStyle): List<String> = when (e) {
    EngineStyle.Sport4 -> listOf("sport", "sport four")
    EngineStyle.Off -> listOf("off", "band", "bandh")
    else -> emptyList()
}

/** Word handling shared by the table and the parser: lower case, letters and digits only, single spaces. */
object PrefWords {
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    fun norm(s: String): String = s.lowercase().replace(NOT_WORD, " ").trim().replace(Regex(" +"), " ")
}
