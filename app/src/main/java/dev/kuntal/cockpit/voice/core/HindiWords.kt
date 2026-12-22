package dev.kuntal.cockpit.voice.core

import java.text.Normalizer

/**
 * The recogniser writes a Hindi command in Devanagari or in Latin letters ("brightness kam karo") as it likes. The phrase books of the
 * cockpit's controls know the Latin form; this spells the command words of the Devanagari one the same way, so each phrase is written
 * down once. A word it does not know stays as it is (a name, a song), and so does a sentence without Devanagari.
 */
internal object HindiWords {
    fun latin(s: String): String =
        if (s.none { it in '\u0900'..'\u097F' }) s else s.split(' ').joinToString(" ") { WORDS[plain(it)] ?: it }

    /** One spelling for letters Unicode can write in two ways (ज़, ढ़). */
    private fun plain(w: String) = Normalizer.normalize(w, Normalizer.Form.NFC)

    private val WORDS: Map<String, String> = listOf(
        "ब्राइटनेस" to "brightness", "रोशनी" to "roshni", "स्क्रीन" to "screen", "डिस्प्ले" to "display", "कम" to "kam", "ज़्यादा" to "zyada",
        "बढ़ाओ" to "badhao", "बढ़ा" to "badha", "घटाओ" to "ghatao", "करो" to "karo", "कर" to "kar", "दो" to "do", "कीजिए" to "kijiye", "को" to "ko",
        "की" to "ki", "का" to "ka", "के" to "ke", "थोड़ा" to "thoda", "थोड़ी" to "thodi", "चालू" to "chalu", "ऑन" to "on", "ऑफ" to "off",
        "ऑफ़" to "off", "बंद" to "band", "हटाओ" to "hatao", "हटा" to "hata", "खोलो" to "kholo", "दिखाओ" to "dikhao", "लगाओ" to "lagao",
        "लगा" to "laga", "नाइट" to "night", "नाईट" to "night", "डार्क" to "dark", "रात" to "raat", "दिन" to "din", "मोड" to "mode", "वाला" to "wala",
        "मैप" to "map", "नक्शा" to "map", "ज़ूम" to "zoom", "जूम" to "zoom", "इन" to "in", "आउट" to "out", "बड़ा" to "bada", "छोटा" to "chhota",
        "वाईफाई" to "wifi", "वाईफ़ाई" to "wifi", "ब्लूटूथ" to "bluetooth", "हॉटस्पॉट" to "hotspot", "पिछली" to "pichli", "पिछला" to "pichla",
        "ट्रिप" to "trip", "डिलीट" to "delete", "क्विक" to "quick", "पैनल" to "panel", "बूस्ट" to "boost", "क्रूज़" to "cruise", "व्यू" to "view",
        "यूट्यूब" to "youtube", "म्यूजिक" to "music", "व्हाट्सऐप" to "whatsapp", "व्हॉट्सएप" to "whatsapp", "एप" to "app", "ऐप" to "app",
        "यह" to "yeh", "ये" to "yeh", "इस" to "is", "इसको" to "isko", "इसे" to "ise", "सब" to "sab", "कुछ" to "kuch", "सारे" to "saare",
        "पीछे" to "peeche", "वापस" to "wapas", "जाओ" to "jao", "चलो" to "chalo", "खिड़की" to "khidki", "दरवाज़ा" to "darwaza", "शीशा" to "sheesha",
        "एसी" to "ac", "लाइट" to "light", "पंखा" to "pankha", "गाना" to "gaana", "गाने" to "gaane", "सेटिंग्स" to "settings", "सेटिंग" to "settings",
        "विंडो" to "window", "वॉल्यूम" to "volume", "आवाज़" to "awaaz", "आवाज" to "awaaz", "नेविगेशन" to "navigation", "अगला" to "agla", "चलाओ" to "chalao",
        "बजाओ" to "bajao", "रोको" to "roko", "रोक" to "rok", "पाँच" to "paanch", "पांच" to "paanch", "दस" to "das", "पंद्रह" to "pandrah", "बीस" to "bees",
        "पच्चीस" to "pachchis", "तीस" to "tees",
        "कब" to "kab", "दुकान" to "dukaan", "होगी" to "hogi", "फुल" to "full", "पेज" to "page", "पिछले" to "pichle", "पर" to "par",
        "वाईफ़ाई" to "wifi", "व्हाट्सएप" to "whatsapp", "दिखा" to "dikha",
        // team meg: settings and Home's layout
        "घड़ी" to "ghadi", "बारह" to "barah", "चौबीस" to "chaubis", "घंटे" to "ghante", "वाली" to "wali", "अलर्ट" to "alert", "अलर्ट्स" to "alerts",
        "बोलना" to "bolna", "होम" to "home", "माइलेज" to "mileage", "टाइल" to "tile", "शॉर्टकट" to "shortcut", "स्पीड" to "speed",
        "मील" to "miles", "में" to "mein", "से" to "se", "पे" to "pe", "रेडियो" to "radio", "एनिमेशन" to "animation", "चमक" to "chamak",
        "तेज़" to "tez", "तेज" to "tez", "पचास" to "pachas", "सौ" to "sau", "स्पॉटिफाई" to "spotify", "स्पोटिफाई" to "spotify", "पेज" to "page",
        "बीस" to "bees", "तीस" to "tees", "चालीस" to "chalis", "साठ" to "saath", "सत्तर" to "sattar", "अस्सी" to "assi", "नब्बे" to "nabbe",
        "हज़ार" to "hazaar", "हजार" to "hazaar", "लेआउट" to "layout", "डिफ़ॉल्ट" to "default", "डिफॉल्ट" to "default", "किलोमीटर" to "kilometres",
            "आवाज़" to "awaaz", "आवाज" to "awaaz", "इंजन" to "engine", "चैट" to "chat", "हटा" to "hata",
    ).associate { (hi, latin) -> plain(hi) to latin }
}
