package dev.kuntal.cockpit.voice.core

/** "Volume 12", "louder", "awaaz kam karo", "volume 50 percent", "mute": the unit's volume. Input is already normalised. */
internal object VolumePhrases {
    fun parse(s: String): MegCommand? = level(s) ?: when {
        RX_VOL_UP.matches(s) || s in LOUDER -> MegCommand.Volume(step = STEP)
        RX_VOL_DOWN.matches(s) || s in QUIETER -> MegCommand.Volume(step = -STEP)
        s in MUTE -> MegCommand.Mute(true)
        s in UNMUTE -> MegCommand.Mute(false)
        else -> RX_TURN_VOL.matchEntire(s)?.let { MegCommand.Volume(step = if (it.groupValues[1] == "up") STEP else -STEP) }
    }

    /** A level of its own: a number on the unit's scale ("volume ko 10 karo" too), a percentage, full or half. */
    private fun level(s: String): MegCommand.Volume? {
        val percent = RX_VOL_PERCENT.matchEntire(s)?.let { LocalGrammar.number(it.groupValues[1]) }?.let(MegCommand.Volume::percent)
        val at = percent ?: RX_VOL_LEVEL.matchEntire(s)?.let { LocalGrammar.number(it.groupValues[1]) } ?: when {
            s in FULL_VOLUME || RX_VOL_MAX.matches(s) -> MegCommand.Volume.MAX
            s in HALF_VOLUME -> MegCommand.Volume.HALF
            else -> null
        }
        return at?.let { MegCommand.Volume(level = it) }
    }

    private const val STEP = 2

    private const val VOL_NOUN = "(?:volume|awaaz|aawaz|awaz|aavaz|sound|आवाज़|आवाज|वॉल्यूम)"
    private const val VOL_LEVEL = "(\\w+|twenty \\w+)(?: kar do| karo| kijiye| pe rakho| par rakho| rakho| pe| par| पर| कर दो| करो)?"
    private const val VOL_BIT = "(?:ko )?(?:thoda |thodi |zara |a bit |a little )?(?:sa |si )?(?:aur )?"
    private val RX_VOL_LEVEL = Regex("^(?:set )?$VOL_NOUN (?:to |level |ko )?$VOL_LEVEL$")       // "volume ko 10 karo" too
    private val RX_VOL_UP = Regex("^$VOL_NOUN $VOL_BIT(up|badhao|badha do|tez karo|tez|zyada karo|increase|louder|बढ़ाओ)$")
    private val RX_VOL_DOWN = Regex("^$VOL_NOUN $VOL_BIT(down|kam karo|kam kar do|kam|ghatao|dheere karo|dheere kar do|dheemi karo" +
        "|dheemi kar do|dheema karo|dheema kar do|decrease|lower|quieter|कम करो)$")
    private val RX_VOL_MAX = Regex("^$VOL_NOUN (?:ko )?(max|maximum|full|poora|poori|puri|pura|full on|sabse tez|पूरी|फुल)" +
        "(?: kar do| karo| kijiye| कर दो| करो)?$")
    private val LOUDER = setOf("louder", "turn it up", "turn up the volume", "turn the volume up", "increase the volume", "increase volume",
        "make it louder", "a bit louder", "little louder", "a little louder", "more volume", "louder music", "make it a lot louder",
        "pump up the volume", "pump it up", "raise the volume", "raise volume", "play it louder", "play louder")
    /** "turn the music down a bit", "turn it up a little": up or down, and the "bit" changes nothing (one step is already small). */
    private val RX_TURN_VOL = Regex(
        "^turn (?:it|this|the music|the volume|the sound|music|volume|sound) (up|down)(?: a bit| a little| a little bit| a tad| some)?$",
    )
    private val QUIETER = setOf("quieter", "turn it down", "turn down the volume", "turn the volume down", "decrease the volume", "decrease volume",
        "lower the volume", "lower volume", "reduce the volume", "reduce volume", "play it quieter", "play quieter", "play softer",
        "make it quieter", "make it softer", "softer", "a bit softer", "a little softer", "a bit quieter", "a little quieter", "less volume")
    /** "Half volume", "aadha volume": half the unit's own scale (the planner knows the scale). */
    private val HALF_VOLUME = setOf("half volume", "volume half", "volume to half", "volume at half", "set volume to half", "aadha volume",
        "volume aadha", "volume aadha karo", "volume aadhi karo", "awaaz aadhi karo", "half")
    private val RX_VOL_PERCENT = Regex("^(?:set )?(?:the )?(?:volume|awaaz|sound) (?:to |at |ko )?(\\w+|\\w+ \\w+) (?:percent" +
        "|per cent)(?: karo| kar do| pe karo)?$")
    private val MUTE = setOf("mute", "mute it", "mute the music", "mute the sound", "mute the volume", "mute karo", "mute kar do",
        "awaaz band karo", "awaaz band", "awaaz band kar do", "sound off", "sound band karo", "आवाज़ बंद करो", "आवाज बंद करो")
    private val UNMUTE = setOf("unmute", "unmute it", "un mute", "unmute the music", "unmute the sound", "unmute karo", "unmute kar do",
        "sound on", "sound back on", "turn the sound back on", "turn the sound on", "awaaz chalu karo", "awaaz chalu", "awaaz wapas karo",
        "awaaz wapas lao", "आवाज़ चालू करो", "आवाज चालू करो")
    private val FULL_VOLUME = setOf("full volume", "max volume", "maximum volume", "volume all the way up", "turn it all the way up",
        "turn the volume all the way up", "full awaaz", "poori awaaz", "puri awaaz", "poori awaaz karo", "full awaaz karo")
}
