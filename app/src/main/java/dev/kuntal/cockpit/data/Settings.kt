package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.CloudVoices

/**
 * Which look the app wears, by id. An id rather than a fixed list: the themes themselves live in the UI (ui/theme), more arrive with
 * new versions, and an id this version does not know (written by a newer one, or a theme since removed) is kept as it is and drawn
 * as [DEFAULT] until a version that knows it reads it again. Only the characters an id can have are kept.
 */
@JvmInline
value class ThemeId(val id: String) {
    companion object {
        val Dial = ThemeId("Dial")
        val Ford = ThemeId("Ford")
        val Midnight = ThemeId("Midnight")
        val DEFAULT = Dial
        const val MAX = 32
        private val ID = Regex("^[A-Za-z0-9_-]{1,$MAX}$")

        /** A well-formed id (letters, digits, - and _, at most [MAX]), else [DEFAULT]. */
        fun clean(raw: String?): ThemeId = raw?.trim()?.takeIf { ID.matches(it) }?.let(::ThemeId) ?: DEFAULT
    }
}
enum class ClockFormat(val label: String) { H24("24 h"), H12("12 h") }
enum class MotionMode(val label: String) { Full("Full"), Reduced("Reduced") }
/** Where the car's readings come from. [Gps]: the speed alone, in the build with no car data ([Settings.carData] off). */
enum class SourceKind { Simulator, ObdTcp, ObdBluetooth, Gps }

/**
 * The phrases that wake Meg, by id, as Settings stores them: the ids and on-by-default set of voice/core's WakePhrase table (only
 * "Hey Meg" is on by default; see docs/VOICE.md 3.2 for why the others are opt-in). An id not in [KNOWN] (a phrase removed in an
 * update) is dropped when read.
 */
object WakePhrases {
    const val HEY_MEG = "hey_meg"
    /** The ids of voice/core's WakePhrase.ALL, in its order (data/ cannot import it; WakeOptionsTest keeps the two the same). */
    val KNOWN: List<String> = listOf(HEY_MEG, "meg", "hey_girl", "girl", "hey_ai")
    val DEFAULT: Set<String> = setOf(HEY_MEG)

    /** Only known ids; an empty set is kept (every phrase off: the steering key and the mic button still call her). */
    fun clean(ids: Set<String>): Set<String> = ids.filterTo(LinkedHashSet()) { it in KNOWN }

    fun parse(raw: String?): Set<String> = if (raw == null) DEFAULT else clean(raw.split(',').map { it.trim() }.toSet())
    fun text(ids: Set<String>): String = KNOWN.filter { it in ids }.joinToString(",")
}

/**
 * Everything the owner can change. Pure data, no Android types: the stored form is a string map ([toMap] / [fromMap]), so the
 * parsing, clamping and "what counts as a reconnect" rules are plain JVM tests.
 */
data class Settings(
    val theme: ThemeId = ThemeId.DEFAULT,
    val clock: ClockFormat = ClockFormat.H24,
    val motion: MotionMode = MotionMode.Full,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val pressureUnit: PressureUnit = PressureUnit.BAR,
    val tempUnit: TempUnit = TempUnit.C,
    val source: SourceKind = SourceKind.Simulator,
    val lastObd: SourceKind = SourceKind.ObdTcp,   // the adapter last used, so "Simulator off" (quick panel) goes back to it; kept by [sanitized]
    val tcpHost: String = DEFAULT_HOST,
    val tcpPort: Int = DEFAULT_PORT,
    val btAddress: String = "",
    val btName: String = "",
    val redlineRpm: Int = 6000,
    val tachMaxRpm: Int = 7000,
    val shiftRpm: Int = 5200,
    val speedScaleKmh: Int = 200,
    val perfOverlay: Boolean = false,
    val demoData: Boolean = true,              // Canbox and media come from labelled mocks until the real sources exist
    val bootSplash: Boolean = true,            // the short splash on a cold start (any touch skips it)
    val standbyMin: Int = 0,                   // idle minutes before the clock screen; 0 = never
    val recordSessions: Boolean = false,       // write every live OBD session to sessions/*.csv (for replay on the emulator)
    val musicInWindow: Boolean = false,        // videos and "show YouTube Music" open in a window over the content area, when the system allows it
    val megChat: Boolean = true,               // anything that is not a command goes to Meg's chat (OpenRouter), not "quick commands only"
    val megRoutines: Boolean = true,           // Meg offers the route when the driver usually leaves for a place
    val wakePhrases: Set<String> = WakePhrases.DEFAULT,  // which phrases wake her (Settings > Wake phrases)
    val megVoice: String = CloudVoices.DEFAULT, // her voice: an online voice (needs a key) or "phone"
    val spokenAlerts: Boolean = true,          // Meg says engine hot, battery not charging, fuel low and new fault codes out loud
    val splitLeft: String = SPLIT_LEFT,        // the last "side by side" pair (Apps > Side by side, or "Hey Meg, split screen"): packages
    val splitRight: String = SPLIT_RIGHT,
    val nightLook: NightLook = NightLook.Sunset,  // when the dimmer night colours are used
    val home: HomeLayout = HomeLayout(),       // Home's tiles, shortcuts and readings (Settings > Home)
    val engineStyle: EngineStyle = EngineStyle.Off,        // the synthetic engine note (Sound > Engine sound); off by default
    val engineVolume: Int = EngineSoundLevel.DEFAULT,      // its level, 0..100, on top of the media volume
    // Meg's screen control (ADR-0016, Settings > Screen control): she may read and operate other apps, also while the car moves,
    // never the blocked ones. [screenSeeded]: the first run's ticking of installed money apps is done (so an untick stays).
    val screenControl: Boolean = true,
    val screenWhileMoving: Boolean = true,
    val screenBlocked: Set<String> = ScreenBlocking.DEFAULT_PKGS,
    val screenSeeded: Boolean = false,
    // Settings > Driving (backlog 6), read by backlog 7 (reminders) and 8 (music with speed): a limit in km/h (0 = off), hours of
    // driving before a break is suggested (0 = off), how much the music rises with speed, the volume at a cold start (-1 = leave it).
    val speedReminderKmh: Int = DrivingChoices.OFF,
    val breakReminderH: Int = DrivingChoices.DEFAULT_BREAK,
    val speedVolume: SpeedVolume = SpeedVolume.Off,
    val startVolume: Int = DrivingChoices.LEAVE_IT,
    val hearing: Hearing = Hearing.Best,           // Meg's ears: online by the owner's decision (23 Dec 2026), the phone's own when it cannot
    /**
     * Not a choice and never stored: false in Cockpit Lite, the build that reads nothing from the car (ADR-0017). [sanitized] then
     * keeps the source at the GPS and every made-up reading off, whatever the file or a change says; the screens and Meg read it
     * here to leave out what they could only show with an OBD adapter or a Canbox.
     */
    val carData: Boolean = true,
) {
    /** The adapter "Simulator off" returns to, or null when that is Bluetooth and no adapter has been chosen yet. */
    val realSource: SourceKind?
        get() = lastObd.takeIf { carData && (it != SourceKind.ObdBluetooth || btAddress.isNotBlank()) }

    /** Changes only when the connection itself would have to change: theme and units never reconnect. */
    val sourceKey: String
        get() = when (source) {
            SourceKind.Simulator -> "sim"
            SourceKind.ObdTcp -> "tcp:${tcpHost.trim()}:$tcpPort"
            SourceKind.ObdBluetooth -> if (btAddress.isBlank()) "none" else "bt:$btAddress"
            SourceKind.Gps -> GPS_KEY
        }

    fun sanitized(): Settings {
        val tach = tachMaxRpm.coerceIn(5000, 9000)
        val red = redlineRpm.coerceIn(3000, tach)
        val shift = shiftRpm.coerceIn(2000, red)
        return copy(
            theme = ThemeId.clean(theme.id),
            lastObd = source.takeIf { it.adapter } ?: lastObd.takeIf { it.adapter } ?: SourceKind.ObdTcp,
            tachMaxRpm = tach, redlineRpm = red, shiftRpm = shift,
            speedScaleKmh = speedScaleKmh.coerceIn(120, 300),
            standbyMin = if (standbyMin in Standby.CHOICES) standbyMin else 0,
            home = home.normalised(carData),   // exactly the slots Home draws, whatever was stored or built
            tcpHost = cleanHost(tcpHost),
            tcpPort = if (tcpPort in 1..65535) tcpPort else DEFAULT_PORT,
            btAddress = cleanMac(btAddress),
            btName = cleanName(btName),
            engineVolume = engineVolume.coerceIn(0, EngineSoundLevel.MAX),
            megVoice = megVoice.takeIf { it == CloudVoices.PHONE || CloudVoices.of(it) != null } ?: CloudVoices.DEFAULT,
            wakePhrases = WakePhrases.clean(wakePhrases),
            screenBlocked = ScreenBlocking.clean(screenBlocked),
            speedReminderKmh = DrivingChoices.cleanSpeed(speedReminderKmh), breakReminderH = DrivingChoices.cleanBreak(breakReminderH),
            startVolume = DrivingChoices.cleanStart(startVolume),
            splitLeft = cleanPkg(splitLeft, SPLIT_LEFT), splitRight = cleanPkg(splitRight, SPLIT_RIGHT),
        ).forBuild()
    }

    /** What this build can have: without car data the speed is the GPS's and nothing is simulated or made up; with it, never the GPS. */
    private fun forBuild(): Settings = when {
        !carData -> copy(source = SourceKind.Gps, demoData = false, engineStyle = EngineStyle.Off, recordSessions = false)
        source == SourceKind.Gps -> copy(source = SourceKind.Simulator)
        else -> this
    }

    fun toMap(): Map<String, String> = mapOf(
        "theme" to theme.id, "clock" to clock.name, "motion" to motion.name,
        "speed" to speedUnit.name, "pressure" to pressureUnit.name, "temp" to tempUnit.name,
        "source" to source.name, "lastObd" to lastObd.name, "tcpHost" to tcpHost, "tcpPort" to tcpPort.toString(), "bt" to btAddress, "btName" to btName,
        "redline" to redlineRpm.toString(), "tach" to tachMaxRpm.toString(), "shift" to shiftRpm.toString(), "speedScale" to speedScaleKmh.toString(),
        "perfOverlay" to perfOverlay.toString(),
        "demoData" to demoData.toString(), "bootSplash" to bootSplash.toString(), "standbyMin" to standbyMin.toString(),
        "record" to recordSessions.toString(), "videoWindow" to musicInWindow.toString(), "alerts" to spokenAlerts.toString(),
        "routines" to megRoutines.toString(), "voice" to megVoice, "wake" to WakePhrases.text(wakePhrases), "chat" to megChat.toString(),
        "splitL" to splitLeft, "splitR" to splitRight, "nightLook" to nightLook.name,
        "homeTiles" to home.tilesText(), "homeLinks" to home.linksText(), "homeVitals" to home.vitalsText(),
        "engineStyle" to engineStyle.name, "engineVol" to engineVolume.toString(),
        "screen" to screenControl.toString(), "screenMoving" to screenWhileMoving.toString(),
        "screenBlocked" to ScreenBlocking.text(screenBlocked), "screenSeeded" to screenSeeded.toString(),
        "speedReminder" to speedReminderKmh.toString(), "breakReminder" to breakReminderH.toString(),
        "speedVolume" to speedVolume.name, "startVolume" to startVolume.toString(), "hearing" to hearing.name,
        "schema" to SCHEMA.toString(),
    )

    companion object {
        /**
         * The stored form's version, written with every save. 2: screen control (ADR-0016). 3: Driving and hearing. 4: hearing is online unless
         * chosen ([hearingOf]). Every key still falls back on its own,
         * so an older file reads as before with the new settings at their defaults; the number is there for a change a default
         * cannot cover (a key renamed or a meaning changed).
         */
        const val SCHEMA = 5
        /** From this version on, a stored "Phone" is the driver's own choice. */
        const val HEARING_CHOSEN = 4
        /** From here on a stored "Ford" look was picked; before, every save wrote it as the default of the time. */
        const val LOOK_CHOSEN = 5
        const val GPS_KEY = "gps"             // [sourceKey] of the GPS
        const val SPLIT_LEFT = "com.google.android.apps.maps"            // the first pair, before the owner picks one
        const val SPLIT_RIGHT = "com.google.android.apps.youtube.music"
        const val DEFAULT_HOST = "192.168.0.10"      // what most Wi-Fi ELM327 adapters answer on
        const val DEFAULT_PORT = 35000
        const val MAX_HOST = 253              // longest valid DNS name; a pasted megabyte used to be stored, drawn on every redraw and resolved on every keystroke
        const val MAX_BT_NAME = 64
        const val MAX_BT_ADDRESS = 17         // AA:BB:CC:DD:EE:FF
        const val MAX_PKG = 255               // Android's own limit for a package name

        // Settings come from SharedPreferences and (debug builds) launch extras, names from other devices: nothing in them is trusted.
        private val MAC = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

        /** Hostname / IPv4 / IPv6 characters only, at most 253 (DNS limit); control and look-alike characters are dropped. */
        internal fun cleanHost(raw: String): String =
            raw.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in ".-_:[]%" }.take(253).ifEmpty { DEFAULT_HOST }

        /** A Bluetooth MAC in the canonical upper-case form, else "" (= no adapter chosen, which is Link.Off, never the simulator). */
        internal fun cleanMac(raw: String): String = raw.trim().uppercase().takeIf { MAC.matches(it) } ?: ""

        /** The name a remote device announces: printable, at most 64 characters (no control / bidi / zero-width characters). */
        internal fun cleanName(raw: String): String =
            raw.filter { Character.getType(it).let { t -> t != Character.CONTROL.toInt() && t != Character.FORMAT.toInt() && t != Character.LINE_SEPARATOR.toInt() && t != Character.PARAGRAPH_SEPARATOR.toInt() } }
                .trim().take(64)

        private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

        /**
         * An Android package name (the side-by-side pair), else [default]. The pair is matched against the app list and handed to
         * the system as a package: a stored megabyte or a name with spaces used to be kept and searched for on every Apps visit.
         */
        internal fun cleanPkg(raw: String, default: String): String = raw.trim().takeIf { it.length <= MAX_PKG && PACKAGE.matches(it) } ?: default

        private inline fun <reified E : Enum<E>> Map<String, String>.enum(key: String, default: E): E =
            enumValues<E>().firstOrNull { it.name == this[key] } ?: default

        /** "true" / "false" in any case and with stray spaces (a hand-edited or older file); anything else is the default. */
        private fun Map<String, String>.bool(key: String, default: Boolean): Boolean =
            this[key]?.trim()?.lowercase()?.toBooleanStrictOrNull() ?: default

        private fun Map<String, String>.int(key: String, default: Int): Int = this[key]?.trim()?.toIntOrNull() ?: default

        private fun Map<String, String>.text(key: String, default: String): String = this[key] ?: default

        /**
         * Meg's ears in a stored file. Before version 4 every save wrote "Phone" because it was the default, so there it is nobody's
         * choice and the new default applies; from then on it is. A damaged value, or a file with no readable version number (no
         * build wrote one), is the phone's own: a broken file sends no audio away.
         */
        private fun hearingOf(m: Map<String, String>, default: Hearing): Hearing {
            val stored = m["hearing"] ?: return default
            // only a readable number below 4 is an old install: no number or a broken one is a damaged file, which keeps the phone's ears
            val version = m["schema"]?.trim()?.toIntOrNull() ?: HEARING_CHOSEN
            if (stored == Hearing.Phone.name && version < HEARING_CHOSEN) return default
            return Hearing.entries.firstOrNull { it.name == stored } ?: Hearing.Phone
        }

        private fun lookOf(m: Map<String, String>): ThemeId {
            val stored = ThemeId.clean(m["theme"])
            val version = m["schema"]?.trim()?.toIntOrNull() ?: SCHEMA
            return if (stored == ThemeId.Ford && version < LOOK_CHOSEN) ThemeId.DEFAULT else stored
        }

        /** [carData]: what the build is ([Settings.carData]), not what the file says. */
        fun fromMap(m: Map<String, String>, carData: Boolean = true): Settings {
            val d = Settings()
            return Settings(
                theme = lookOf(m), clock = m.enum("clock", d.clock), motion = m.enum("motion", d.motion),
                speedUnit = m.enum("speed", d.speedUnit), pressureUnit = m.enum("pressure", d.pressureUnit), tempUnit = m.enum("temp", d.tempUnit),
                source = m.enum("source", d.source),
                // a file from before lastObd: a driver with an adapter chosen goes back to Bluetooth, not to the default Wi-Fi
                lastObd = m.enum("lastObd", if (m["bt"].isNullOrBlank()) d.lastObd else SourceKind.ObdBluetooth),
                tcpHost = m["tcpHost"] ?: d.tcpHost, tcpPort = m["tcpPort"]?.toIntOrNull() ?: d.tcpPort,
                btAddress = m.text("bt", d.btAddress), btName = m.text("btName", d.btName),
                redlineRpm = m["redline"]?.toIntOrNull() ?: d.redlineRpm, tachMaxRpm = m["tach"]?.toIntOrNull() ?: d.tachMaxRpm,
                shiftRpm = m["shift"]?.toIntOrNull() ?: d.shiftRpm, speedScaleKmh = m["speedScale"]?.toIntOrNull() ?: d.speedScaleKmh,
                perfOverlay = m.bool("perfOverlay", d.perfOverlay),
                demoData = m.bool("demoData", d.demoData),
                bootSplash = m.bool("bootSplash", d.bootSplash),
                standbyMin = m["standbyMin"]?.toIntOrNull() ?: d.standbyMin,
                recordSessions = m.bool("record", d.recordSessions),
                // the old key "musicWindow" is not read: it was on by default, and hid Cockpit and Meg behind a pop-up on every song
                musicInWindow = m.bool("videoWindow", d.musicInWindow),
                spokenAlerts = m.bool("alerts", d.spokenAlerts),
                megRoutines = m.bool("routines", d.megRoutines),
                megChat = m.bool("chat", d.megChat),
                megVoice = m.text("voice", d.megVoice),
                wakePhrases = WakePhrases.parse(m["wake"]),
                splitLeft = m["splitL"]?.takeIf { it.isNotBlank() } ?: d.splitLeft,
                splitRight = m["splitR"]?.takeIf { it.isNotBlank() } ?: d.splitRight,
                nightLook = NightLook.entries.firstOrNull { it.name == m["nightLook"] } ?: d.nightLook,
                home = HomeLayout.parse(m["homeTiles"], m["homeLinks"], m["homeVitals"], carData),
                engineStyle = m.enum("engineStyle", d.engineStyle),
                engineVolume = m["engineVol"]?.toIntOrNull() ?: d.engineVolume,
                screenControl = m.bool("screen", d.screenControl),
                screenWhileMoving = m.bool("screenMoving", d.screenWhileMoving),
                // missing: the defaults; written empty: the driver unticked every app, which stays so
                screenBlocked = ScreenBlocking.parse(m["screenBlocked"]),
                screenSeeded = m.bool("screenSeeded", d.screenSeeded),
                speedReminderKmh = m.int("speedReminder", d.speedReminderKmh), breakReminderH = m.int("breakReminder", d.breakReminderH),
                speedVolume = m.enum("speedVolume", d.speedVolume),
                startVolume = m.int("startVolume", d.startVolume),
                hearing = hearingOf(m, d.hearing),
                carData = carData,
            ).sanitized()
        }
    }
}

/** An OBD adapter, over Wi-Fi or Bluetooth. */
private val SourceKind.adapter get() = this == SourceKind.ObdTcp || this == SourceKind.ObdBluetooth

/** One step of a +/- control, always landing on a valid, mutually consistent set (shift <= redline <= tach scale). */
object Thresholds {
    fun redline(s: Settings, dir: Int) = s.copy(redlineRpm = s.redlineRpm + dir * 100).sanitized()
    fun tachMax(s: Settings, dir: Int) = s.copy(tachMaxRpm = s.tachMaxRpm + dir * 500).sanitized()
    fun shift(s: Settings, dir: Int) = s.copy(shiftRpm = s.shiftRpm + dir * 100).sanitized()
    /** Steps in the unit on screen: 10 km/h, or to the next multiple of 10 mph (stored as km/h). */
    fun speedScale(s: Settings, dir: Int): Settings {
        if (s.speedUnit == SpeedUnit.KMH) return s.copy(speedScaleKmh = s.speedScaleKmh + dir * 10).sanitized()
        val shown = Math.round(Units.speed(s.speedScaleKmh.toDouble(), SpeedUnit.MPH)).toInt()
        val next = if (dir > 0) (shown / 10 + 1) * 10 else ((shown + 9) / 10 - 1) * 10
        return s.copy(speedScaleKmh = Math.round(next * 1.609344).toInt()).sanitized()
    }
}
