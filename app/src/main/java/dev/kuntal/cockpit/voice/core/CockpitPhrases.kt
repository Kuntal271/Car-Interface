package dev.kuntal.cockpit.voice.core

/** The cockpit's own controls by voice: brightness, night colours, the standby clock, the quick panel, Drive's faces, the map, trips, radios. */
object CockpitPhrases {
    private const val STEP = 20
    private const val MAX = 100
    private const val MIN = 5
    private const val HALF = 50

    private const val BR = "brightness roshni chamak"
    private const val SCREEN = "screen display"
    private const val OFF = "off band bandh"
    private const val ON = "on chalu start enable activate jala jalao"
    private const val SHOW = "open show kholo khol dikhao view see"
    private const val COLOURS = "mode colour look rang"
    private const val MAP = "map maps"
    private const val GUIDE = "voice sound guidance awaaz spoken"
    private const val LAST = "last latest previous pichli pichla pichle aakhri akhri"
    private const val DELETE = "delete remove erase wipe rid undo uda udao hata hatao mita clear"

    private val UP = CockpitAct.Brightness(step = STEP)
    private val DOWN = CockpitAct.Brightness(step = -STEP)

    private val BRIGHTNESS: List<WordRule<CockpitAct>> = listOf(
        WordRule(CockpitAct.BrightnessAuto, "auto automatic adaptive", "brightness", also = "$ON $SCREEN let be"),
        WordRule(CockpitAct.Brightness(MAX), "max maximum full fully poori puri brightest", "$BR bright brightest", also = "up $SCREEN at bilkul"),
        WordRule(CockpitAct.Brightness(MAX), "sabse", "zyada tez", BR, also = SCREEN),
        WordRule(CockpitAct.Brightness(MIN), "min minimum lowest sabse fully right dum", BR, also = "kam down $SCREEN at ek"),
        WordRule(CockpitAct.Brightness(HALF), "half aadhi aadha medium", BR, also = "$SCREEN at"),
        // what is wrong with it, instead of what to do: "screen zyada chamak rahi hai", "the screen is too dark"
        WordRule(UP, "cantsee", also = "$SCREEN $BR i is too dark dim bright brighter raha rahi hai badhao up kuch"),
        WordRule(DOWN, "glare", also = "$SCREEN $BR raha rahi rahe hai dim kam down bright"),
        WordRule(UP, "too hai rahi raha is", "dark dim kam andhera", "$SCREEN $BR", also = "bahut very"),
        WordRule(DOWN, "too hai rahi raha is", "bright $BR", also = "$SCREEN bahut very zyada tez"),
        WordRule(DOWN, "less kam dim dimmer decrease reduce lower ghatao ghata halka halki", "$SCREEN $BR bright", also = "karke"),
        WordRule(DOWN, "down", BR, also = SCREEN),
        WordRule(DOWN, "dim dimmer"),
        WordRule(UP, "bright brighter brighten badhao badha increase raise zyada tez higher boost bump", "$SCREEN $BR", also = "up"),
        WordRule(UP, "up", BR, also = SCREEN),
        WordRule(UP, "brighter brighten"),
    )

    private val SURFACE: List<WordRule<CockpitAct>> = listOf(
        WordRule(CockpitAct.Standby(true), "$OFF black blank kill out", SCREEN, also = "ho thodi der liye"),
        WordRule(CockpitAct.Standby(false), "$ON wake", SCREEN, also = "back wapas again up"),
        WordRule(CockpitAct.Standby(false), "wake", "up"),
        WordRule(CockpitAct.Standby(true), "standby", also = "mode $SCREEN on"),
        WordRule(CockpitAct.Standby(true), "clock", "show dikhao screen", also = "display"),
        WordRule(CockpitAct.Standby(true), "sleep so", "mode screen display", also = "jaye jao"),
        WordRule(CockpitAct.Night(false), "night dark raat", COLOURS, "$OFF disable stop exit hatao hata remove", also = "leave"),
        WordRule(CockpitAct.Night(true), "night dark raat", COLOURS, also = "$ON in into use lagao laga activate"),
        WordRule(CockpitAct.Night(false), "day light din", COLOURS, also = "$ON in into use back wapas lagao laga"),
        WordRule(CockpitAct.QuickPanel(false), "panel", "close hatao hata hide shut exit dismiss chhupa chhupao $OFF", also = "up upar top quick"),
        WordRule(CockpitAct.QuickPanel(true), "panel", also = "$SHOW $ON bring pull drop down up upar top quick neeche lao"),
    )

    private val DRIVING: List<WordRule<CockpitAct>> = listOf(
        WordRule(CockpitAct.DriveView(CockpitAct.NEXT), "drive gauge gauges", "next other another doosra dusra agla badlo badal change",
            also = "view face gauge gauges screen"),
        WordRule(CockpitAct.DriveView("boost"), "boost turbo", "view face gauge gauges dial screen page pressure drive $SHOW", also = "lagao laga"),
        WordRule(CockpitAct.DriveView("cluster"), "cluster", "view face gauge gauges dial page drive", also = "$SHOW lagao laga screen"),
        // never "cruise control": that is the car's
        WordRule(CockpitAct.DriveView("cruise"), "cruise", "view face gauge gauges dial screen page drive", also = "$SHOW lagao laga"),
        WordRule(CockpitAct.MapZoom(CockpitAct.ALL_THE_WAY), "zoom", "in", "fully completely full", also = MAP),
        WordRule(CockpitAct.MapZoom(-CockpitAct.ALL_THE_WAY), "zoom", "out", "fully completely full", also = MAP),
        WordRule(CockpitAct.MapZoom(-1), "zoom", "out", also = "$MAP on"),
        WordRule(CockpitAct.MapZoom(-1), MAP, "chhota chota smaller wider farther further door", also = "on zoom"),
        WordRule(CockpitAct.MapZoom(1), "zoom", also = "$MAP in on closer bada"),
        WordRule(CockpitAct.MapZoom(1), MAP, "closer bada bigger larger nazdeek paas", also = "on"),
        WordRule(CockpitAct.MapRecentre, "recentre", also = "$MAP on car"),
        // team meg for maps: traffic on the map, and an area kept for no signal
        WordRule(CockpitAct.Traffic(false), "traffic", "hide off band hatao hata chhupao chhupa remove", also = "$MAP on the se"),
        WordRule(CockpitAct.Traffic(true), "traffic", also = "$SHOW $ON $MAP on the lagao laga"),
        WordRule(CockpitAct.KeepArea, "save download keep store", "area map maps", also = "this is ka offline the current yeh ye here region"),
        WordRule(CockpitAct.MapRecentre, MAP, "centre beech back car gaadi location position where kidhar kahan",
            also = "on bring lao le show find dikhao am i meri mera wapas main hoon"),
        WordRule(CockpitAct.MapRecentre, "follow show", "car location position", also = "on $MAP"),
        WordRule(CockpitAct.MapWhole, "whole entire poora pura full saara sara overview", "route rasta raasta way trip",
            also = "$SHOW $MAP on all of"),
        WordRule(CockpitAct.MapWhole, "overview", also = "route $SHOW $MAP"),
        WordRule(CockpitAct.MapVoice(false), "navigation directions direction $MAP", GUIDE, "$OFF mute stop silence", also = "turns"),
        WordRule(CockpitAct.MapVoice(false), "voice spoken", "guidance directions", "$OFF mute stop silence"),
        WordRule(CockpitAct.MapVoice(false), "mute", "navigation directions guidance $MAP"),
        WordRule(CockpitAct.MapVoice(true), "navigation directions direction $MAP", GUIDE, "$ON unmute", also = "back"),
        WordRule(CockpitAct.MapVoice(true), "voice spoken", "guidance directions", "$ON unmute", also = "back"),
        WordRule(CockpitAct.MapVoice(true), "unmute", "navigation directions guidance $MAP"),
        WordRule(CockpitAct.Camera("dashcam"), "dashcam", also = "$SHOW $ON launch chalao"),
        WordRule(CockpitAct.Camera("camera"), "rear reverse reversing back backup parking peeche", "camera cam", also = "$SHOW $ON launch chalao"),
    )

    private const val INTO = "a as save csv file usb pendrive stick copy download history log data"
    private val RECORDS: List<WordRule<CockpitAct>> = listOf(
        WordRule(CockpitAct.DeleteLastTrip, DELETE, LAST, "trip drive"),
        WordRule(CockpitAct.DeleteLastFill, DELETE, LAST, "fillup refill fuel petrol fill", also = "entry log up"),
        WordRule(CockpitAct.ExportTrips(all = false), "export save send file", "$LAST this", "trip drive", also = "$INTO export banao"),
        WordRule(CockpitAct.ExportTrips(all = true), "export save send file csv", "trips drives",
            also = "$INTO export banao all saare sari saari sab meri mere"),
        WordRule(CockpitAct.ExportTrips(all = true), "export", "trip", also = "$INTO all"),
    )

    private fun radio(kind: CockpitAct.RadioKind, name: String): List<WordRule<CockpitAct>> = listOf(
        WordRule(CockpitAct.Radio(kind, false), name, "$OFF disable stop"),
        WordRule(CockpitAct.Radio(kind, true), name, ON),
        WordRule(CockpitAct.Radio(kind), name, also = "$SHOW page settings setting menu connect pair jodo device network android phone"),
    )

    private val SYSTEM: List<WordRule<CockpitAct>> = CockpitAct.RadioKind.entries.flatMap { radio(it, it.name.lowercase()) } + listOf(
        WordRule(CockpitAct.Radio(CockpitAct.RadioKind.Bluetooth), "pair jodo connect", "phone mobile"),
        WordRule(CockpitAct.SystemSettings, "android system phone unit tablet device", "settings", also = SHOW),
    )

    private val RULES = BRIGHTNESS + SURFACE + DRIVING + RECORDS + SYSTEM

    /** "How is the traffic", "traffic kaisa hai": Google Maps' traffic view is the answer (team home); no word claims a jam. */
    private val TRAFFIC_ASK = Regex("^(?:how s|hows|how is|what s|whats|what is|how does)(?: the)? traffic(?: like| look| looking| ahead| now| today)?$|" +
        "^(?:aage )?(?:traffic kaisa hai|kitna traffic hai|traffic kitna hai|traffic kaisi hai)$")

    fun parse(said: String): MegCommand? {
        if (TRAFFIC_ASK.matches(said)) return MegCommand.Cockpit(CockpitAct.Traffic(true))
        val w = WordRule.of(said) ?: return null
        return (RULES.first(w) ?: level(w))?.let { MegCommand.Cockpit(it) }
    }

    /** "Brightness 40", "brightness pachas percent kar do", "set the screen brightness to seventy five": the figure is what is left. */
    private fun level(w: List<String>): CockpitAct? {
        if (w.none { it == "brightness" || it == "roshni" }) return null
        return percent(w.filter { it !in BESIDE_LEVEL })?.let { CockpitAct.Brightness(it) }
    }

    private val BESIDE_LEVEL = WordRule.words("$BR $SCREEN the my to at on level percent per cent set put make keep change turn " +
        "ko ki pe par kar karo do kardo rakho kijiye le jao")

    /** "40", "forty", "seventy five", "pachas": 0 to 100; null when it is no number. */
    private fun percent(w: List<String>): Int? {
        val tens = TENS[w.firstOrNull()]
        val n = when {
            w.isEmpty() || w.size > 2 -> null
            w.size == 2 -> LocalGrammar.number(w[1])?.takeIf { it in 1 until TEN }?.let { one -> tens?.plus(one) }
            else -> tens ?: LocalGrammar.number(w[0])
        }
        return n?.takeIf { it in 0..MAX }
    }

    private const val TEN = 10
    private val TENS: Map<String?, Int> = listOf(
        "twenty bees", "thirty tees", "forty chalis chaalis", "fifty pachas pachaas", "sixty saath", "seventy sattar", "eighty assi", "ninety nabbe",
        "hundred sau",
    ).flatMapIndexed { i, names -> names.split(' ').map { it to (i + 2) * TEN } }.toMap()
}

/** What the driver asks of the cockpit itself: a settings page or theme, one of its controls, something closed. */
internal fun cockpitCommand(s: String): MegCommand? = SettingsPhrases.parse(s) ?: CockpitPhrases.parse(s) ?: ClosePhrases.parse(s)
