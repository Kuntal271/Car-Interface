package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.Built
import dev.kuntal.cockpit.data.ClockFormat
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.DrivingRow
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.SpeedVolume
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
 *
 * For the word rules ([PrefRules]): [also], more words that may stand beside it ("telling" for the alerts); [onId] and [offId], the
 * choice a bare "turn it on" / "don't ..." means; [step], how many choices "a bit more" moves (0: it has no order); [loose], single
 * choice words that name it without its name ("simulator"); [shown], false while the build hides it (Built), so she does not change
 * what no screen shows.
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
    val also: String = "",
    val onId: String? = null,
    val offId: String? = null,
    val step: Int = 0,
    val loose: Set<String>? = null,
    val shown: () -> Boolean = { true },
    /** More names for the word rules only, which the whole-phrase parser would misread ("wake hey girl": a wake word first). */
    val ruleNames: List<String> = emptyList(),
) {
    fun option(id: String): PrefOption? = options.firstOrNull { it.id == id }
    fun label(s: Settings): String = option(read(s))?.label ?: read(s)
}

private fun opt(id: String, label: String, vararg words: String) = PrefOption(id, (words.toList() + label).map { PrefWords.norm(it) }.distinct(), label)
private val ON = opt("on", "on", "on", "chalu", "chaalu", "enabled", "enable", "start", "shuru", "activate")
private val OFF = opt("off", "off", "off", "band", "bandh", "disabled", "disable", "stop", "hatao", "hata", "remove", "deactivate", "hide")
private fun onOff(get: (Settings) -> Boolean, set: (Settings, Boolean) -> Settings): Triple<List<PrefOption>, (Settings) -> String, (Settings,
    String) -> Settings> =
    Triple(listOf(ON, OFF), { s -> if (get(s)) "on" else "off" }, { s, id -> set(s, id == "on") })

private fun switch(key: String, say: String, names: List<String>, carOnly: Boolean = false, also: String = "", ruleNames: List<String> = emptyList(),
    get: (Settings) -> Boolean, set: (Settings, Boolean) -> Settings): PrefSpec {
    val (o, r, w) = onOff(get, set)
    return PrefSpec(key, names, say, o, r, w, carOnly, also = also, onId = "on", offId = "off", ruleNames = ruleNames)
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
private const val VOLUME_STEP = 10
/** The source option "back to the adapter last used" ([Settings.lastObd]). */
const val ADAPTER = "Adapter"
/** "Turn on <setting>" said of a setting with levels: its [PrefSpec.onId] when it is off, else it is already on. */
const val ANY_ON = "*on"

private fun numbers(range: IntProgression, unit: String) = range.map { opt(it.toString(), "$it $unit".trim(), "$it", "$it $unit") }

/** The table. */
object PrefTable {
    val ALL: List<PrefSpec> by lazy { basics() + voice() + car() + wake() + driving() }

    fun of(key: String): PrefSpec? = ALL.firstOrNull { it.key == key }

    private fun basics() = listOf(
        PrefSpec("clock", listOf("clock", "clock format", "time format", "ghadi"), "the clock",
            listOf(opt("H24", "24-hour", "24 hour", "24 hours", "24 hr", "24", "twenty four hour", "24 ghante", "railway time", "railway",
                "military time"), opt("H12", "12-hour", "12 hour", "12 hours", "12 hr", "12", "am pm", "twelve hour", "12 ghante", "ampm")),
            { it.clock.name }, { s, id -> s.copy(clock = ClockFormat.valueOf(id)) }, also = "time format ghadi ghanta", loose = setOf("railway", "ampm")),
        PrefSpec("motion", listOf("motion", "animations", "animation", "reduce motion"), "motion",
            listOf(opt("Full", "full", "on", "normal", "chalu"), opt("Reduced", "reduced", "off", "less", "minimal", "reduce", "band",
                "stop", "hide", "hatao", "disable", "kam")),
            { it.motion.name }, { s, id -> s.copy(motion = MotionMode.valueOf(id)) }, onId = "Full", offId = "Reduced"),
        PrefSpec("speed", listOf("speed unit", "speed units", "distance unit", "distance units", "units", "unit"), "speed",
            listOf(opt("KMH", "in km/h", "km/h", "kmh", "km h", "kilometres", "kilometers", "km", "metric", "kilometre", "kilometer",
                "kilometres per hour", "kilometers per hour", "km per hour", "kmph"), opt("MPH",
                "in miles", "miles", "mph", "miles per hour", "mile", "imperial")),
            { it.speedUnit.name }, { s, id -> s.copy(speedUnit = SpeedUnit.valueOf(id)) }, alone = true, also = "speed speedometer distance",
            ruleNames = listOf("speed", "distance")),
        PrefSpec("pressure", listOf("pressure unit", "pressure units", "tyre pressure unit", "pressure"), "pressure",
            listOf(opt("BAR", "in bar", "bar"), opt("PSI", "in psi", "psi"), opt("KPA", "in kPa", "kpa", "kilopascal", "kilopascals")),
            { it.pressureUnit.name }, { s, id -> s.copy(pressureUnit = PressureUnit.valueOf(id)) }, alone = true, also = "tyre tire tyres tires pressure",
            ruleNames = listOf("tyre pressure", "tire pressure", "pressure")),
        PrefSpec("temp", listOf("temperature unit", "temperature units", "temp unit", "temperature"), "temperature",
            listOf(opt("C", "in Celsius", "celsius", "centigrade", "degrees celsius"), opt("F", "in Fahrenheit", "fahrenheit", "degrees fahrenheit")),
            { it.tempUnit.name }, { s, id -> s.copy(tempUnit = TempUnit.valueOf(id)) }, alone = true, also = "temperature temp degrees",
            ruleNames = listOf("temperature")),
        switch("splash", "the start-up splash", listOf("start up splash", "startup splash", "splash", "splash screen", "boot splash", "start up screen",
            "start splash", "logo", "start logo"), also = "screen boot at", ruleNames = listOf("shuru wala logo", "shuru logo"),
                get = { it.bootSplash }, set = { s, v -> s.copy(bootSplash = v) }),
        PrefSpec("standby", listOf("standby", "standby time", "screen standby", "standby timer", "clock screen", "clock after", "ghadi wali screen"), "standby",
            Standby.CHOICES.map { m -> if (m == 0) opt("0", "off", "off", "never", "band") else opt("$m", "$m minutes", "$m minutes", "$m minute",
                "$m min", "$m") },
            { it.standbyMin.toString() }, { s, id -> s.copy(standbyMin = id.toInt()) }, also = "after idle minutes minute baad", offId = "0"),
        switch("window", "videos in a window", listOf("videos in a window", "video in a window", "music in a window", "window mode", "video window",
            "videos window"), also = "chhoti small", get = { it.musicInWindow }, set = { s, v -> s.copy(musicInWindow = v) }),
        switch("dailyTheme", "a new theme each day", listOf("a new theme every day", "new theme every day", "a new theme each day",
            "new theme each day", "daily theme", "theme of the day", "roz naya theme", "har din naya theme", "har din nayi theme"),
            also = "roz har din daily", get = { it.themePlan.daily }, set = { s, v -> s.copy(themePlan = s.themePlan.copy(daily = v)) }),
        PrefSpec("night", listOf("night colours", "night colors", "night look", "night theme", "night mode", "go dark"), "night colours",
            listOf(opt("Sunset", "at sunset", "sunset", "auto", "automatic", "after sunset", "suraj dhalne",
                "suraj dhalne pe"), opt("Headlights", "with the headlights", "headlights",
                "lights", "with headlights", "with lights",
                "when the headlights are on", "when headlights are on", "when the lights are on", "when i turn the lights on"),
                opt("Always", "always", "always on", "hamesha"), opt("Never", "never", "kabhi nahi")),
            { it.nightLook.name }, { s, id -> s.copy(nightLook = NightLook.valueOf(id)) }, offId = "Never"),
        switch("perf", "the performance overlay", listOf("performance overlay", "perf overlay", "fps overlay", "fps counter", "fps"),
            get = { it.perfOverlay }, set = { s, v -> s.copy(perfOverlay = v) }),
        switch("record", "session recording", listOf("session recording", "recording sessions", "record sessions", "sessions", "obd sessions",
            "drive record", "drive recording"),
            carOnly = true, also = "recording record", get = { it.recordSessions }, set = { s, v -> s.copy(recordSessions = v) }),
    )

    private fun voice() = listOf(
        switch("chat", "chat", listOf("chat", "meg chat", "your chat", "meg s chat"), also = "only quick commands sirf suno",
            ruleNames = listOf("bakbak"), get = { it.megChat }, set = { s,
            v -> s.copy(megChat = v) }),
        switch("alerts", "spoken alerts", listOf("spoken alerts", "car alerts", "voice alerts", "alerts", "alert", "warnings", "car warnings",
            "spoken warnings", "warning"), also = "telling tell bolna bolo bola bol batao speak saying car spoken gaadi", get = { it.spokenAlerts }, set = { s,
            v -> s.copy(spokenAlerts = v) }),
        switch("routines", "usual trips", listOf("usual trips", "usual trip", "trip suggestions", "routines", "routine trips", "route suggestions",
            "suggesting where i am going", "suggestions"), also = "suggesting suggest offers where going", ruleNames = listOf("raasta suggest",
                "suggest", "suggest routes",
                "suggest route", "suggest trips"), get = { it.megRoutines },
            set = { s, v -> s.copy(megRoutines = v) }),
        // round four: the last drive's music plays again at the start (data/CarryOn.kt)
        switch("carryOn", "carrying on with the music at the start", listOf("carry on with the music at the start",
            "carry on with music at the start", "music at the start", "music at start", "music apne aap", "gaana apne aap",
            "music on its own at the start"), also = "chalana chalao chala bajana bajao play playing start", get = { it.carryOnMusic },
            set = { s, v -> s.copy(carryOnMusic = v) }),
        PrefSpec("voice", listOf("voice", "your voice", "meg s voice", "meg voice", "awaaz", "aawaz", "awaz"), "my voice",
            CloudVoices.ALL.map { opt(it.key, it.name, it.name, it.key) } + opt(CloudVoices.PHONE, "the phone's voice", "phone", "phone voice",
                "phone s voice", "offline voice", "phone wali"),
            { it.megVoice }, { s, id -> s.copy(megVoice = id) }),
    )

    private fun car() = listOf(
        PrefSpec("engine", listOf("engine sound", "engine note", "engine sound style", "engine ki awaaz", "engine awaaz"), "the engine sound",
            EngineStyle.entries.map { e -> PrefOption(e.name, (listOf(e.label) + extraEngineWords(e)).map { PrefWords.norm(it) }.distinct(), e.label) },
            { it.engineStyle.name }, { s, id -> s.copy(engineStyle = EngineStyle.valueOf(id)) }, carOnly = true, also = "fake synthetic nakli",
            onId = EngineStyle.entries.first { it != EngineStyle.Off }.name, offId = EngineStyle.Off.name),
        PrefSpec("engineVolume", listOf("engine sound volume", "engine volume", "engine note volume", "engine sound", "engine ki awaaz"),
            "the engine sound volume", numbers(0..EngineSoundLevel.MAX, "percent"), { it.engineVolume.toString() }, { s, id ->
                s.copy(engineVolume = id.toInt().coerceIn(0, EngineSoundLevel.MAX)) }, carOnly = true, also = "fake synthetic volume", step = VOLUME_STEP),
        PrefSpec("source", listOf("data source", "car data source", "source", "obd source"), "the data source",
            listOf(opt(SourceKind.Simulator.name, "the simulator", "simulator", "sim", "demo"), opt(SourceKind.ObdTcp.name, "the Wi-Fi adapter",
                "wifi adapter", "wi fi adapter", "wifi obd", "tcp adapter", "wifi"),
                opt(SourceKind.ObdBluetooth.name, "the Bluetooth adapter", "bluetooth adapter", "bluetooth obd", "bluetooth", "obd over bluetooth"),
                // "simulator off" (the quick panel's Simulator tile): back to the adapter last used
                opt(ADAPTER, "the adapter", "simulator off", "simulator band", "stop simulator", "simulator hatao", "real car",
                    "real data", "simulator bahar")),
            { it.source.name }, { s, id -> s.copy(source = if (id == ADAPTER) s.lastObd else SourceKind.valueOf(id)) }, carOnly = true,
            also = "connect adapter obd use over se aao asli bahar", loose = setOf("simulator")),
        switch("demo", "demo data", listOf("demo data", "demo mode", "mock data"), carOnly = true, get = { it.demoData }, set = { s,
            v -> s.copy(demoData = v) }),
        PrefSpec("redline", listOf("redline", "red line", "redline rpm"), "the redline", numbers(REDLINE_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.redlineRpm.toString() }, { s, id -> s.copy(redlineRpm = id.toInt()) }, carOnly = true, also = "rpm maximum max top", step = 1),
        PrefSpec("tach", listOf("tach max", "tachometer max", "tachometer", "rev counter max", "tach", "tacho", "tacho max", "tacho maximum",
            "tachometer maximum"), "the tachometer's top",
            numbers(TACH_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.tachMaxRpm.toString() }, { s, id -> s.copy(tachMaxRpm = id.toInt()) }, carOnly = true, also = "rpm maximum max top", step = 1),
        PrefSpec("shift", listOf("shift light", "shift point", "shift rpm", "shift light rpm"), "the shift light",
            numbers(SHIFT_MIN..RPM_MAX step RPM_STEP, "rpm"),
            { it.shiftRpm.toString() }, { s, id -> s.copy(shiftRpm = id.toInt()) }, carOnly = true, also = "rpm maximum max top", step = 1),
        PrefSpec("speedScale", listOf("speed scale", "speedometer scale", "speedometer max", "speedo max"), "the speedometer's top",
            numbers(SCALE_MIN..SCALE_MAX step SCALE_STEP, "km/h"),
            { it.speedScaleKmh.toString() }, { s, id -> s.copy(speedScaleKmh = id.toInt()) }, carOnly = true, also = "rpm maximum max top", step = 1,
            ruleNames = listOf("speedometer")),
    )

    /**
     * Answering when called, one switch whichever phrase is named ("Hey girl wake word off", "wake word off"). Off is allowed: the key
     * and the mic still call her.
     */
    private fun wake(): List<PrefSpec> {
        val names = WakePhrase.ALL.map { PrefWords.norm(it.label) }
        val said = names.flatMap { n -> listOf("$n wake word", "$n wake phrase", "$n wake up word") } + WAKE_NAMES
        return listOf(PrefSpec("wake", said, "answering when you call me", listOf(ON, OFF), { s -> if (s.wakeByVoice) "on" else "off" },
            { s, id -> s.copy(wakeByVoice = id == "on") }, also = "up when just say bolun bolu jab word phrase", onId = "on", offId = "off",
            ruleNames = names.map { "wake $it" }))
    }
    private val WAKE_NAMES = listOf("wake word", "wake words", "wake phrase", "wake phrases", "answer when called", "answering when called")

    /** Off and every limit the driver may say (team car's one list, [DrivingChoices.speedLimits]), as stored km/h. */
    private val SPEED_CHOICES = listOf(DrivingChoices.OFF) + DrivingChoices.speedLimits(dev.kuntal.cockpit.data.SpeedUnit.KMH)

    /** Settings > Driving (team settings): each row only while the build has its feature ([Built]). */
    private fun driving() = listOf(
        PrefSpec("speedReminder", listOf("speed reminder", "speed warning", "speed limit reminder", "overspeed warning", "speed alert"),
            "the speed reminder", SPEED_CHOICES.map { if (it == DrivingChoices.OFF) opt("0", "off", "off", "band", "never") else
                opt("$it", "$it km/h", "$it", "$it km h", "$it kmh") },
            { it.speedReminderKmh.toString() }, { s, id -> s.copy(speedReminderKmh = id.toInt()) }, also = "over above at remind me", offId = "0",
            step = 1, shown = { DrivingRow.SpeedReminder in Built.DRIVING }),
        PrefSpec("breakReminder", listOf("break reminder", "rest reminder", "break", "take a break reminder"), "the break reminder",
            DrivingChoices.BREAK_HOURS.map { if (it == DrivingChoices.OFF) opt("0", "off", "off", "band", "never") else
                opt("$it", "every $it hours", "$it hours", "$it hour", "$it", "$it ghante") },
            { it.breakReminderH.toString() }, { s, id -> s.copy(breakReminderH = id.toInt()) }, also = "every after remind me", offId = "0",
            shown = { DrivingRow.BreakReminder in Built.DRIVING }),
        PrefSpec("speedVolume", listOf("louder with speed", "volume with speed", "speed volume", "speed sensitive volume"), "louder with speed",
            SpeedVolume.entries.map { opt(it.name, it.label.lowercase(), it.label, if (it == SpeedVolume.Off) "band" else it.label) },
            { it.speedVolume.name }, { s, id -> s.copy(speedVolume = SpeedVolume.valueOf(id)) }, also = "music", onId = SpeedVolume.Low.name,
            offId = SpeedVolume.Off.name, step = 1, shown = { DrivingRow.LouderWithSpeed in Built.DRIVING }),
        PrefSpec("startVolume", listOf("start volume", "startup volume", "start up volume", "volume at start", "starting volume"),
            "the start-up volume", DrivingChoices.START_LEVELS.map { if (it == DrivingChoices.LEAVE_IT) opt("$it", "as it was", "leave it", "off",
                "as it was", "same", "band") else opt("$it", "$it", "$it", "volume $it") },
            { it.startVolume.toString() }, { s, id -> s.copy(startVolume = id.toInt()) }, also = "level at", offId = "${DrivingChoices.LEAVE_IT}",
            step = 1, shown = { DrivingRow.StartVolume in Built.DRIVING }),
        PrefSpec("hearing", listOf("hearing", "speech recognition", "your ears", "recogniser", "recognizer"), "my hearing",
            Hearing.entries.map { opt(it.name, it.label.lowercase(), it.name.lowercase(), if (it == Hearing.Best) "online" else "phone",
                if (it == Hearing.Best) "best online" else "phone s own") },
            { it.hearing.name }, { s, id -> s.copy(hearing = Hearing.valueOf(id)) }, shown = { Built.HEARING }),
    )
}

/** Spoken forms of an engine sound beyond its label ("sport four", "band" for off). */
private fun extraEngineWords(e: EngineStyle): List<String> = when (e) {
    EngineStyle.Sport4 -> listOf("sport", "sport four")
    EngineStyle.Off -> listOf("off", "band", "bandh")
    else -> emptyList()
}

/** Word handling shared by the table and the parser: lower case, letters and digits only, single spaces. */
object PrefWords {
    private val NOT_WORD = Regex("[^\\p{L}\\p{M}\\p{N}]+")           // p{M}: Devanagari vowel signs are part of a word (qa-voice v58)
    fun norm(s: String): String = if (clean(s)) s else s.lowercase().replace(NOT_WORD, " ").trim()

    /** Most sentences come normalised already: small letters and digits, one space between words. */
    private fun clean(s: String): Boolean = s.isNotEmpty() && s.first() != ' ' && s.last() != ' ' &&
        s.indices.all { i -> s[i] in 'a'..'z' || s[i] in '0'..'9' || (s[i] == ' ' && s[i - 1] != ' ') }
}
