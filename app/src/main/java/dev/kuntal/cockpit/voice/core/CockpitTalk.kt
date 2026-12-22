package dev.kuntal.cockpit.voice.core

/** What the driver can have the cockpit itself do, by voice: everything the quick panel, Drive, the map and Trips have a control for. */
sealed interface CockpitAct {
    /** An absolute [level] in percent, or a relative [step] when [level] is null. The cockpit's own screen, as the panel's slider. */
    data class Brightness(val level: Int? = null, val step: Int = 0) : CockpitAct
    /** Android's own brightness again (its automatic one, where the unit has it). */
    data object BrightnessAuto : CockpitAct
    /** The night colours on or off now, as the panel's Night tile (when they come on by themselves is a setting). */
    data class Night(val on: Boolean) : CockpitAct
    /** The standby clock on (screen "off") or away. */
    data class Standby(val on: Boolean) : CockpitAct
    data class QuickPanel(val open: Boolean) : CockpitAct
    /** Drive's face: cluster, boost or cruise, or [NEXT] for the one after the face showing. */
    data class DriveView(val view: String) : CockpitAct
    /** Zoom of the cockpit's own map: +1 in, -1 out. */
    data class MapZoom(val by: Int) : CockpitAct
    data object MapRecentre : CockpitAct
    /** The spoken turns of the cockpit's own map. */
    data class MapVoice(val on: Boolean) : CockpitAct
    data class ExportTrips(val all: Boolean) : CockpitAct
    data object DeleteLastTrip : CockpitAct
    data object DeleteLastFill : CockpitAct
    /** The unit's own camera apps: "dashcam", "camera" (the rear view). */
    data class Camera(val what: String) : CockpitAct
    /** Wi-Fi, Bluetooth or the hotspot on or off, or its page of Android's settings when [on] is null. */
    data class Radio(val which: RadioKind, val on: Boolean? = null) : CockpitAct
    /** Android's own settings. */
    data object SystemSettings : CockpitAct
    /** The warning, notice or call card on screen now. */
    data object Dismiss : CockpitAct
    /** One step back, as the BACK key. */
    data object Back : CockpitAct
    /** Everything open over the screen away, and Home. */
    data object Clear : CockpitAct

    enum class RadioKind { Wifi, Bluetooth, Hotspot }

    companion object {
        const val NEXT = "next"
        /** A zoom to the end of the map's scale. */
        const val ALL_THE_WAY = 30
    }

    /** Whether the act changes nothing the driver can get back: she asks first. */
    val asksFirst: Boolean get() = this == DeleteLastTrip || this == DeleteLastFill

    /** Whether the driver asked to see something: with Cockpit behind another app it then comes to the front. */
    val shows: Boolean
        get() = when (this) {
            is DriveView, is MapZoom, MapRecentre, is ExportTrips, is Standby -> true
            is QuickPanel -> open
            else -> false
        }
}

/** What came of a [CockpitAct], so she says what happened and nothing else. */
sealed interface CockpitDid {
    /** Done; [value] is the new figure where there is one (brightness in percent). */
    data class Done(val value: Int? = null) : CockpitDid
    /** It was so already. */
    data object Already : CockpitDid
    /** Android keeps this one for its own page, which is open now. */
    data object PageOpened : CockpitDid
    /** There is nothing to do it to (no trip, no warning on screen). */
    data object Nothing : CockpitDid
    /** This unit or this build cannot: no such app, no such screen. */
    data object NotHere : CockpitDid
}

/** What the driver wants closed. */
sealed interface CloseWhat {
    /** "Close this", "close the app", "close the pop-up": whatever is over the cockpit. */
    data object This : CloseWhat
    /** "Close everything", "sab band karo". */
    data object Everything : CloseWhat
    /** "Go back". */
    data object Back : CloseWhat
    /** Cockpit itself: it is the home screen and stays. */
    data object Cockpit : CloseWhat
    /** A screen of the cockpit by its [Screens] key: "close settings". */
    data class Screen(val key: String) : CloseWhat
    /** An installed app by name. [exact]: said in a way that also fits other things ("turn off X"), so only an app of that very name. */
    data class App(val name: String, val exact: Boolean = false) : CloseWhat
}

/** "Close YouTube", "close this app", "YouTube band karo", "close everything", "go back": out of the driver's way. */
object ClosePhrases {
    private const val WORDS = "(?:the |my |this |that )?"
    private val RX_CLOSE = Regex("^(?:close|close down|exit|exit from|quit|shut|shut down|kill|hide|minimise|minimize|get out of|come out of|get rid of" +
        "|i am done with this app close|band karo|band kar do) $WORDS(.+?)$TAIL$")
    /** Said of lights, a fan or a setting as well as of an app. */
    private val RX_OFF = Regex("^(?:turn off|switch off|stop) $WORDS(.+?)$TAIL$")
    private val RX_OFF_AFTER = Regex("^(?:turn|switch) $WORDS(.+?)$TAIL off$")
    private val RX_HI = Regex(
        "^(.+?)$TAIL(?: ko)? " +
            "(?:band|bandh|close|hata|bandh kar|band kar)(?: karo| kar do| kardo| kar| do| de| kijiye| kar dijiye| dijiye| karna)?$",
    )
    private val RX_HI_HATAO = Regex("^(.+?)$TAIL(?: ko)? (?:hatao|hataao|hata do|se bahar niklo|se bahar nikalo|se niklo)$")
    private val RX_DEVANAGARI = Regex("^(.+?)(?: ऐप)?(?: को)? बंद (?:करो|कर दो|कीजिए)$")
    private const val TAIL = "(?: app| application| window| screen| page)?"

    private val BACK = setOf(
        "go back", "back", "go one back", "take me back", "go back one screen", "go to the previous screen", "press back", "hit the back button",
            "press the back button", "go back a screen", "vapas jao",
        "pichli screen pe jao", "pichli screen dikhao", "pichla screen dikhao", "pichli screen", "previous screen", "previous page", "last screen",
            "back one screen", "peeche jao",
        "piche jao", "peeche chalo", "wapas jao", "wapis jao", "wapas chalo", "back jao", "back karo",
        "peeche karo", "पीछे जाओ", "वापस जाओ",
    )
    private val EVERYTHING = setOf(
        "everything", "all", "all apps", "all the apps", "all of them", "all of it", "all windows", "every app", "all open apps", "sab", "sab kuch",
        "sabhi", "saare apps", "sare apps", "sabhi apps", "sab apps", "saari apps", "sara kuch", "सब", "सब कुछ",
    )
    private val THIS = setOf(
        "it", "this", "that", "app", "this app", "the app", "current app", "open app", "yeh", "ye", "yeh app", "ye app", "is app", "isko", "ise", "isse",
        "usko", "popup", "pop up", "popup window", "pop up window", "pop up view", "floating", "floating window", "small window", "mini player",
        "miniplayer", "picture in picture", "pip",
        "video", "the video", "this video", "current screen", "screen", "page", "app in front", "ऐप", "यह", "ये",
        "इसको", "यह ऐप",
    )
    private val WARNING = setOf("warning", "alert", "notification", "notice", "message", "banner", "card", "warning message", "pop up message")
    private val PANEL = setOf(
        "panel", "quick panel", "quick settings", "control panel", "control centre", "control center", "shortcuts panel", "drop down", "dropdown",
    )
    private val COCKPIT = setOf("cockpit", "launcher", "cockpit app", "yourself")
    private val HERSELF = setOf("meg", "listening", "talking", "speaking", "bolna", "sunna")
    private val MUSIC = setOf(
        "music", "song", "songs", "gaana", "gana", "gaane", "gane", "playing", "playback", "music player", "player", "playing music", "playing songs",
        "गाना", "संगीत",
    )
    /** Not hers to close: parts of the car, and things "off" is also said of. */
    private val CAR = setOf(
        "window", "windows", "door", "doors", "sunroof", "boot", "trunk", "bonnet", "hood", "tank", "fuel lid", "lid", "glovebox", "roof", "mirror",
        "mirrors", "sheesha", "sheeshe", "pankha", "ac", "a c", "air conditioner", "heater", "blower", "fan", "light", "lights", "headlight",
            "headlights", "wiper", "wipers",
        "indicator", "indicators", "engine", "car", "gaadi", "gadi", "khidki", "darwaza", "dikki", "horn", "hazard", "hazards", "call", "the call",
        "phone call", "alarm", "deal", "eyes", "eye", "mouth", "up", "down", "off", "by", "to", "in", "one",
    )
    private val JOIN = Regex(" (?:and|then|aur|phir|or|while|when|at|because) ")
    private const val MAX_WORDS = 4
    /** "play Indian Ocean band", "close call that was scary": another command, or no command. */
    private val OTHER_VERBS = setOf("play", "call", "navigate", "find", "search", "message", "text", "tell", "remember", "open", "who", "what", "don")

    /**
     * "WhatsApp band karo", before the messages: a sentence that starts with "WhatsApp" is otherwise a message to someone called "band".
     */
    fun whatsApp(s: String): MegCommand? = if (s.startsWith("whatsapp ")) parse(s)?.takeIf { it == MegCommand.Close(CloseWhat.App("whatsapp")) } else null

    fun parse(said: String): MegCommand? {
        val s = HindiWords.latin(said)
        if (s in BACK) return MegCommand.Close(CloseWhat.Back)
        val sure = RX_CLOSE.matchEntire(s) ?: RX_HI_HATAO.matchEntire(s) ?: RX_HI.matchEntire(s) ?: RX_DEVANAGARI.matchEntire(s)
        val m = sure ?: RX_OFF.matchEntire(s) ?: RX_OFF_AFTER.matchEntire(s) ?: return null
        val what = m.groupValues[1].trim()
        // "close this window": without a name in front, "window" may as well be the car's, and "this app" lost its last word
        return if (JOIN.containsMatchIn(" $what ") || what.substringBefore(' ') in OTHER_VERBS) null else of(what, exact = sure == null)
    }

    private fun of(what: String, exact: Boolean): MegCommand? = when {
        what in HERSELF -> MegCommand.Cancel
        what in MUSIC -> MegCommand.Media(MediaOp.Pause)
        what in CAR || what.split(' ').any { it in CAR_ALWAYS } -> null
        what in EVERYTHING -> MegCommand.Close(CloseWhat.Everything)
        what in PANEL -> MegCommand.Cockpit(CockpitAct.QuickPanel(open = false))
        what in WARNING -> MegCommand.Cockpit(CockpitAct.Dismiss)
        what in COCKPIT -> MegCommand.Close(CloseWhat.Cockpit)
        else -> named(what, exact)
    }

    /** Whatever is in front, one of the cockpit's screens, or an app; "turn off" said of the first two is said of something else. */
    private fun named(what: String, exact: Boolean): MegCommand? {
        val screen = Screens.find(what)
        val on = when {
            what in THIS -> CloseWhat.This
            screen != null -> CloseWhat.Screen(screen)
            else -> null
        }
        if (on != null) return if (exact) null else MegCommand.Close(on)
        return if (what.split(' ').size > MAX_WORDS) null else MegCommand.Close(CloseWhat.App(what, exact))
    }

    private val CAR_ALWAYS = setOf("sunroof", "windows", "khidki", "sheesha", "darwaza", "dikki", "door", "doors", "ac")
}

/** The cockpit's own controls by voice: brightness, night colours, the standby clock, the quick panel, Drive's faces, the map, trips, radios. */
object CockpitPhrases {
    private const val BRIGHT = "(?:the |my )?(?:screen |display )?(?:ki )?(?:brightness|roshni|chamak)(?: level)?"
    private const val HI_END = "(?: karo| kar do| kardo| kar| kijiye| rakho)?"
    private val RX_LEVEL = Regex("^(?:set |put |make |keep |change |turn )?$BRIGHT (?:to |at |on |ko |level )?(\\w+|\\w+ \\w+)(?: percent| per cent| pe" +
        "| par)?$HI_END$")
    private val RX_UP = Regex(
        "^(?:$BRIGHT (?:ko )?(?:thoda |thodi |zara |a bit |a little )?(?:up|badhao|badha do|zyada|increase|higher|tez)$HI_END|(?:increase|raise|turn up" +
            "|brighten|up|boost) (?:the )?(?:screen|display|$BRIGHT)|(?:make )?(?:the |my )?(?:screen |display |it )?(?:a bit |a little )?brighter" +
                "|turn $BRIGHT up|(?:the )?screen is too dark|(?:the )?screen (?:bahut )?(?:dark|dim) hai|screen dikh nahi (?:raha|rahi)(?: hai)?" +
                    "|(?:the )?screen is too dark i can t see|i can t see the screen)$",
    )
    private val RX_DOWN = Regex(
        "^(?:$BRIGHT (?:ko )?(?:thoda |thodi |zara |a bit |a little )?(?:down|kam|ghatao|decrease|lower)$HI_END|(?:decrease|reduce|lower|turn down|dim" +
            "|down) (?:the )?(?:screen|display|$BRIGHT)(?: a bit| a little)?|dim it|(?:make )?(?:the |my )?(?:screen |display |it )?(?:a bit " +
                "|a little )?dimmer|turn $BRIGHT down|(?:the )?screen is too bright|(?:the )?screen (?:bahut )?bright hai|aankhon mein lag (?:raha" +
                    "|rahi) hai(?: screen thoda dim karo)?)$",
    )
    private val RX_MAX = Regex("^(?:(?:full|max|maximum|poori|puri) $BRIGHT|(?:set |turn )?$BRIGHT (?:to |ko )?(?:full|max|maximum|poori|puri" +
        "|all the way up)$HI_END)$")
    private val RX_MIN = Regex("^(?:(?:minimum|min|lowest) $BRIGHT|(?:set |turn )?$BRIGHT (?:to |ko )?(?:minimum|min|lowest|sabse kam" +
        "|all the way down)$HI_END)$")
    private val RX_HALF = Regex("^(?:half|aadhi|aadha|medium) $BRIGHT$HI_END$")
    private val AUTO = setOf(
        "auto brightness", "turn on auto brightness", "automatic brightness", "brightness auto", "brightness auto karo", "auto brightness on",
        "set brightness to auto", "set the brightness to auto", "auto brightness chalu karo", "adaptive brightness",
    )
    private const val MAX = 100
    private const val MIN = 5
    private const val HALF = 50
    private const val STEP = 20

    private const val DARK = "(?:night|dark|raat|raat wala|raat ka|raat ke)(?: mode| colours?| colors?| look)"
    private const val DAY = "(?:day|light|din|din wala|din ka|din ke)(?: mode| colours?| colors?| look)"
    private const val ON = "(?: on| chalu| lagao| laga do)?$HI_END"
    private val RX_NIGHT_ON = Regex("^(?:(?:turn on|switch on|switch to|enable|use|go to|start|put on|activate) (?:the )?$DARK|(?:turn" +
        "|switch) (?:the )?$DARK on|$DARK$ON)$")
    private val RX_NIGHT_OFF = Regex(
        "^(?:(?:turn off|switch off|disable|stop|exit) (?:the )?$DARK|(?:turn|switch) (?:the )?$DARK off|$DARK (?:off|band|bandh|hatao)$HI_END|(?:turn on" +
            "|switch on|switch to|enable|use|go to|put on) (?:the )?$DAY|(?:turn|switch) (?:the )?$DAY on|$DAY$ON)$",
    )

    private val SCREEN_OFF = setOf(
        "screen off", "turn off the screen", "turn the screen off", "turn off screen", "switch off the screen", "switch the screen off", "display off",
        "turn off the display", "turn the display off", "screen band karo", "screen band kar do", "display band karo", "screen off karo", "screen off kar do",
        "standby", "go to standby", "standby mode", "sleep mode", "show the clock", "just show the clock", "clock screen", "screen so jao",
            "switch off the display",
        "show the clock screen", "display off kar do", "display off karo", "blank the screen",
        "black out the screen", "स्क्रीन बंद करो",
    )
    private val SCREEN_ON = setOf(
        "screen on", "turn on the screen", "turn the screen on", "turn on screen", "switch on the screen", "wake up", "wake the screen", "wake up the screen",
        "display on", "turn on the display", "screen chalu karo", "screen on karo", "screen on kar do",
        "turn the screen back on", "screen wapas on karo", "screen wapas chalu karo",
        "turn the screen on again", "स्क्रीन चालू करो",
    )
    private const val PANEL = "(?:the )?(?:quick panel|quick settings|control panel|control centre|control center|shortcuts panel|quick controls" +
        "|upar wala panel|top panel|panel)"
    private val RX_PANEL = Regex("^(?:(?:open|show|show me|pull down|bring up) $PANEL|$PANEL (?:kholo|khol do|dikhao)|$PANEL)$")

    private val RX_VIEW = Regex(
        "^(?:(?:open|show|show me|switch to|go to|change to|put on) )?(?:the )?(?:drive )?(cluster|boost|turbo|cruise)(?: wala)? (?:view|face|gauge" +
            "|gauges|screen|dial|page)(?: kholo| dikhao| lagao| laga do)?$|^(?:switch|change|set) drive to (cluster|boost|cruise)$|^(?:show" +
                "|show me) (?:the )?(boost|turbo)(?: pressure)?$|^(boost|turbo) dikhao$",
    )

    private val NEXT_VIEW = setOf(
        "change the drive view", "change drive view", "next drive view", "drive ka view badlo", "drive view badlo", "change the gauges", "next gauge",
        "switch the drive view", "drive ka agla view",
    )
    private val RX_ZOOM_FAR = Regex("^zoom (?:all the way|fully|completely) (?:in|out)$")

    private const val MAP = "(?:the )?(?:map|maps)"
    private val RX_ZOOM_IN = Regex("^(?:(?:$MAP )?zoom (?:$MAP )?in(?: (?:on )?$MAP)?(?: a bit| a little)?(?: more)?|$MAP (?:ko )?(?:thoda )?(?:bada" +
        "|zoom in|zoom)(?: karo| kar do)|zoom karo|make $MAP (?:bigger|larger))$")
    private val RX_ZOOM_OUT = Regex("^(?:(?:$MAP )?zoom (?:$MAP )?out(?: (?:of |on )?$MAP)?(?: a bit| a little)?(?: more)?" +
        "|$MAP (?:ko )?(?:thoda )?(?:chhota|chota|zoom out)(?: karo| kar do)|make $MAP smaller)$")
    private val RX_CENTRE = Regex(
        "^(?:(?:re ?)?cent(?:re|er) $MAP|recent(?:re|er)|$MAP (?:re)?cent(?:re|er)(?: karo| kar do)?|(?:show|find) (?:me |my car |my location " +
            "|my position |where i am )(?:on $MAP)|show my (?:car|location|position)|follow (?:the|my) car|cent(?:re|er) $MAP on (?:me|the car|my car)" +
                "|$MAP ko beech mein lao|$MAP (?:mein|pe) meri (?:location|gaadi) dikhao)$",
    )
    private const val GUIDE = "(?:the )?(?:navigation voice|voice guidance|navigation sound|map voice|direction voice|directions voice|voice directions" +
        "|navigation guidance|spoken directions)"
    private val RX_GUIDE_OFF = Regex("^(?:(?:mute|turn off|switch off|stop|silence) $GUIDE|mute (?:the )?(?:navigation|directions|map|maps)|(?:turn" +
        "|switch) $GUIDE off|$GUIDE (?:off|band|mute)$HI_END)$")
    private val RX_GUIDE_ON = Regex("^(?:(?:unmute|turn on|switch on|start) $GUIDE|unmute (?:the )?(?:navigation|directions|map|maps)|(?:turn" +
        "|switch) $GUIDE on|$GUIDE (?:on|chalu|unmute)$HI_END)$")

    private val RX_EXPORT = Regex("^(?:export|save|download|copy) (?:the |my )?(all |last |this |latest |all my |all the )?(trips?|drives?|trip history" +
        "|trip log|trip data)(?: (?:to|as) (?:a |the )?(?:usb|pen drive|pendrive|file|csv|stick))?$")
    private val RX_EXPORT_HI = Regex("^(?:(last|pichla|pichli) )?(?:trips?|drives?) export(?: karo| kar do)?$")
    private val DELETE_TRIP = Regex("^(?:delete|remove|erase|clear) (?:the |my )?(?:last|latest|previous) (?:trip|drive)$|^(?:pichla|pichli|aakhri|akhri" +
        "|last) (?:trip|drive) (?:delete|hatao|hata do|mita do)(?: karo| kar do)?$")
    private val DELETE_FILL =
        Regex("^(?:delete|remove|erase|undo) (?:the |my )?(?:last|latest|previous) (?:fill up|fillup|fuel entry|fuel log|refill|petrol entry|fuel fill" +
            "|fill)$|^(?:pichla|last) (?:fill up|petrol|fuel entry) (?:delete|hatao|hata do)(?: karo| kar do)?$")
    private val RX_DASHCAM = Regex("^(?:(?:open|show|show me|start|launch) (?:the )?)?(?:dash ?cam|dash camera|dashboard camera)(?: kholo| dikhao| chalao" +
        "| chalu karo)?$")
    private val RX_REAR = Regex("^(?:(?:open|show|show me|start|launch) (?:the )?)?(?:rear|reverse|reversing|back|backup|parking|peeche ka" +
        "|peeche wala) (?:camera|view camera|cam)(?: kholo| dikhao| chalao| chalu karo)?$")

    private const val NET = "(wi ?fi|bluetooth|blue tooth|hotspot|hot spot|mobile hotspot|personal hotspot)"
    private val RX_NET_ON = Regex("^(?:(?:turn on|switch on|enable|start) (?:the |my )?$NET|(?:turn|switch) (?:the |my )?$NET on|$NET (?:on|chalu" +
        "|start)$HI_END)$")
    private val RX_NET_OFF = Regex("^(?:(?:turn off|switch off|disable|stop) (?:the |my )?$NET|(?:turn|switch) (?:the |my )?$NET off|$NET (?:off|band" +
        "|bandh)$HI_END)$")
    private val RX_NET = Regex("^(?:open |show |show me |go to |connect to |connect |change |pair )?(?:the |my |a |android |phone ka " +
        "|phone ko )*$NET(?: settings| setting| page| menu| device| network| kholo| dikhao| connect karo| se connect karo| jodo| se jodo)?$|^pair (?:my " +
            "|the |a )?(?:phone|mobile)$")
    private val RX_SYSTEM = Regex("^(?:open |show |go to )?(?:the |my )?(?:android|system|phone|phone s|unit|tablet|device) (?:ki )?settings(?: kholo" +
        "| dikhao)?$")

    fun parse(said: String): MegCommand? = parseLatin(HindiWords.latin(said))

    private fun parseLatin(s: String): MegCommand? = (screen(s) ?: driving(s) ?: records(s) ?: radio(s))?.let { MegCommand.Cockpit(it) }

    private fun screen(s: String): CockpitAct? = brightness(s) ?: when {
        RX_NIGHT_OFF.matches(s) -> CockpitAct.Night(false)
        RX_NIGHT_ON.matches(s) -> CockpitAct.Night(true)
        s in SCREEN_OFF -> CockpitAct.Standby(true)
        s in SCREEN_ON -> CockpitAct.Standby(false)
        RX_PANEL.matches(s) -> CockpitAct.QuickPanel(open = true)
        else -> null
    }

    private fun brightness(s: String): CockpitAct? = when {
        RX_MAX.matches(s) -> CockpitAct.Brightness(MAX)
        RX_MIN.matches(s) -> CockpitAct.Brightness(MIN)
        RX_UP.matches(s) -> CockpitAct.Brightness(step = STEP)
        RX_DOWN.matches(s) -> CockpitAct.Brightness(step = -STEP)
        s in AUTO -> CockpitAct.BrightnessAuto
        RX_HALF.matches(s) -> CockpitAct.Brightness(HALF)
        else -> RX_LEVEL.matchEntire(s)?.groupValues?.get(1)?.let(::percent)?.let { CockpitAct.Brightness(it) }
    }

    /** "40", "forty", "seventy five", "half", "aadhi": percent, 0 to 100; null when it is no number. */
    private fun percent(w: String): Int? {
        if (w in HALVES) return HALF
        val tens = TENS.indexOf(w.substringBefore(' ')).takeIf { it >= 0 }?.let { (it + 2) * TEN }
        val more = w.substringAfter(' ', "")
        val n = when {
            w == "hundred" || w == "sau" -> MAX
            tens == null -> LocalGrammar.number(w)
            more.isEmpty() -> tens
            else -> LocalGrammar.number(more)?.takeIf { it in 1 until TEN }?.let { tens + it }
        }
        return n?.takeIf { it in 0..MAX }
    }

    private val HALVES = setOf("half", "aadha", "aadhi", "medium", "middle")
    private val TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private const val TEN = 10

    /** Drive's faces, the map and the cameras. */
    private fun driving(s: String): CockpitAct? = when {
        RX_ZOOM_IN.matches(s) -> CockpitAct.MapZoom(1)
        RX_ZOOM_OUT.matches(s) -> CockpitAct.MapZoom(-1)
        RX_CENTRE.matches(s) -> CockpitAct.MapRecentre
        RX_GUIDE_OFF.matches(s) -> CockpitAct.MapVoice(false)
        RX_GUIDE_ON.matches(s) -> CockpitAct.MapVoice(true)
        RX_DASHCAM.matches(s) -> CockpitAct.Camera("dashcam")
        RX_REAR.matches(s) -> CockpitAct.Camera("camera")
        s in NEXT_VIEW -> CockpitAct.DriveView(CockpitAct.NEXT)
        RX_ZOOM_FAR.matches(s) -> CockpitAct.MapZoom(if (s.endsWith("in")) CockpitAct.ALL_THE_WAY else -CockpitAct.ALL_THE_WAY)
        else -> RX_VIEW.matchEntire(s)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
            ?.let { CockpitAct.DriveView(if (it == "turbo") "boost" else it) }
    }

    private fun records(s: String): CockpitAct? = when {
        DELETE_TRIP.matches(s) -> CockpitAct.DeleteLastTrip
        DELETE_FILL.matches(s) -> CockpitAct.DeleteLastFill
        else -> RX_EXPORT_HI.matchEntire(s)?.let { CockpitAct.ExportTrips(all = it.groupValues[1].isEmpty()) } ?: export(s)
    }

    /** "export the trip", "export my last drive": the newest one; "export my trips": all of them. */
    private fun export(s: String): CockpitAct? = RX_EXPORT.matchEntire(s)?.groupValues?.let { (_, which, what) ->
        val one = which.trim() in setOf("last", "latest", "this") || what in setOf("trip", "drive")
        CockpitAct.ExportTrips(all = !one || which.startsWith("all"))
    }

    private fun radio(s: String): CockpitAct? {
        if (RX_SYSTEM.matches(s)) return CockpitAct.SystemSettings
        val on = RX_NET_ON.matchEntire(s)
        val off = RX_NET_OFF.matchEntire(s)
        val m = on ?: off ?: RX_NET.matchEntire(s) ?: return null
        val name = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: "bluetooth"         // "pair my phone"
        val kind = when {
            name.startsWith("wi") -> CockpitAct.RadioKind.Wifi
            name.startsWith("blue") -> CockpitAct.RadioKind.Bluetooth
            else -> CockpitAct.RadioKind.Hotspot
        }
        return CockpitAct.Radio(kind, if (on != null) true else if (off != null) false else null)
    }
}
