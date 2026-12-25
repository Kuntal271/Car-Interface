package dev.kuntal.cockpit.voice.core

/**
 * What she says when a theme is put on by voice: a short line in the character of the place drawn, for every theme there is (night M36).
 * Said only after the theme is on. A theme with no row here gets the plain sentence ([SettingsReplies.themeSet]); a theme that changes
 * by itself (Settings, by the hour) is not said at all.
 */
object ThemeWords {
    /** "name|English|Hinglish", at most eight words each. No real person and no character from a book or a film. */
    private const val TABLE = """
        Dial|Dial it is. Cream, charcoal, one orange needle.|Dial. Ek narangi sui, baaki sab shaant.
        My picture|Your own picture. It suits the car.|Aapki apni tasveer. Gaadi pe jach rahi hai.
        Ukiyo|Ukiyo. Snow's falling, the lanterns are lit.|Ukiyo. Barf gir rahi hai, laaltein jal gayi.
        Sun Crest|Sun Crest. Armour on, golden sun up.|Sun Crest. Kavach pehno, sunehra suraj nikla.
        Four Colour|Four Colour. The city's inked, let's fly.|Four Colour. Sheher rang gaya, chalo udein.
        Dragon Tide|Dragon Tide. Hold on, the sea's awake.|Dragon Tide. Sambhalna, samundar jaag gaya.
        Arcana|Arcana. Shh, the library is rearranging itself.|Arcana. Shh, kitaabein jagah badal rahi hain.
        Iron Knight|Iron Knight. Visor down, plume up, ride.|Iron Knight. Kavach taiyaar, ghoda bhi. Chalein?
        Neon Rain|Neon Rain. Wet streets, bright signs, drive.|Neon Rain. Bheegi sadak, chamakti battiyan.
        Tiger Mountain|Tiger Mountain. Softly now, the cubs are asleep.|Tiger Mountain. Dheere, bachche so rahe hain.
        Shan Shui|Shan Shui. One lantern, many blue mountains.|Shan Shui. Ek laalten, neele pahaad.
        Cosmic Cliffs|Cosmic Cliffs. New stars, next exit.|Cosmic Cliffs. Agle mod pe naye taare.
        Timberline|Timberline. Snow outside, the stove is warm.|Timberline. Bahar barf, andar garam choolha.
        Lava Night|Lava Night. Mountain's glowing, moon's keeping cool.|Lava Night. Pahaad garam, chaand thanda.
        Pearl Dragon|Pearl Dragon. Gold thread, soft clouds, lovely.|Pearl Dragon. Sone ka dhaaga, naram baadal.
        Wheat Storm|Wheat Storm. Feel that wind in the wheat.|Wheat Storm. Gehun mein hawa daud rahi hai.
        Red Dragon|Red Dragon. Velvet claws, chasing the pearl.|Red Dragon. Makhmali panje, moti ke peeche.
        Wild Stallion|Wild Stallion. Steady, there's something in the dark.|Wild Stallion. Aaram se, andhere mein kuch hai.
        Ghost Sea|Ghost Sea. Big wave ahead, stay close.|Ghost Sea. Badi lehar aa rahi hai.
        Fire Watch|Fire Watch. Coats wet, hearts brave, onward.|Fire Watch. Himmat rakho, aag bujha denge.
        Night Post|Night Post. Lamp lit, letters loaded.|Night Post. Lamp jala, chitthiyan taiyaar.
        Highway|Highway. Marigolds up, horn polished.|Highway. Genda sajaya, horn chamkaya.
        Natsu|Natsu. Tall clouds, slow train, no hurry.|Natsu. Oonche baadal, dheemi train, koi jaldi nahi.
        Starlite|Starlite. Neon's on, the desert's all ours.|Starlite. Neon jala, registan apna hai.
        Monsoon|Monsoon. First rain! Somebody find the pakoras.|Monsoon. Pehli baarish! Pakode kahan hain?
        Jantar|Jantar. Brass polished, stars right on time.|Jantar. Peetal chamka, taare time pe.
        Konkan|Konkan. Smell that sea breeze?|Konkan. Samundar ki hawa aayi?
        Hedgerow|Hedgerow. Narrow lane, warm pub light ahead.|Hedgerow. Patli gali, aage garam roshni.
        Vitrail|Vitrail. Moonlight through coloured glass, so quiet.|Vitrail. Rangeen kaanch, chaandni, sab shaant.
        Ford|Ford. Blue through and through.|Ford. Poora neela, dil se.
        Midnight|Midnight. Navy, lime, and the old days.|Midnight. Wahi purana andaaz, navy aur lime.
        Daylight|Daylight. Sunglasses optional.|Daylight. Dhoop ka chashma nikaaliye.
        OLED black|OLED black. Darker than a power cut.|OLED black. Bijli jaane se bhi kaala.
        Graphite|Graphite. Plain, calm, freshly sharpened.|Graphite. Seedha, shaant, abhi chheela hua.
        Aurora|Aurora. Violet sky, dancing just for us.|Aurora. Baingani aasmaan, sirf hamare liye.
    """

    private val LINES: Map<String, Pair<String, String>> = TABLE.lineSequence().map { it.trim().split('|') }.filter { it.size == COLUMNS }
        .associate { (name, en, hi) -> name to (en to hi) }

    fun line(name: String, lang: Lang): String? = LINES[name]?.let { if (lang == Lang.En) it.first else it.second }

    private const val COLUMNS = 3
}
