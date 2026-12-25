package dev.kuntal.cockpit.voice.core

/** The words that say a sentence in Latin letters is Hinglish: the language Meg answers in, and with it her voice's speed. */
internal object HinglishMarkers {
    /** Whether [s] (normalised) has one. */
    fun heard(s: String): Boolean = s.split(' ').any { it in MARKERS }

    private val MARKERS = setOf("karo", "kar", "chalo", "lagao", "bajao", "chalao", "badlo", "kitna", "kitni", "hai", "hain",
        "mein", "ko", "ka", "ki", "ke", "kholo", "dikhao", "awaaz", "gaana", "gana", "raste", "nahi", "haan", "thoda", "jana", "jaana", "wala",
        "kya", "kaise", "kab", "mujhe", "chahiye", "dhundo", "roko", "band",
        // night M10; never "do", "to", "me", "par", "main" or "are", which are English too
        "badhao", "hatao", "laga", "chala", "baja", "suna", "sunao", "jao", "wapas", "peeche", "aage", "yaad", "dilana", "dila", "baje", "baad", "ghante",
        "subah", "shaam", "raat", "aaj", "awaz", "gaane", "bolo", "batao", "agla", "agli", "dusra", "doosra", "pehla", "mat", "kam", "maine", "rakho",
        "rakhna", "aankhein", "gaadi", "ghar", "phir", "abhi", "hata", "mita", "chhupa", "bahar", "niklo", "neeche", "upar", "sab", "saare",
        "pichla", "pichli", "pichle", "tha", "thi",
        "wali", "wale", "bata", "dena", "aakhri",
        // at the roadside and at the pump: "accident ho gaya", "main kahan hoon", "bees litre petrol dalwaya", "2000 rupaye lage"
        "gaya", "gayi", "gaye", "kahan", "kahaan", "hoon", "raha", "rahi", "rahe", "mera", "meri", "mere", "yahan", "wahan", "kharab",
        "dalwaya", "dalwayi", "bharwaya", "karwaya", "lage", "hazaar", "hazar", "rupaye", "galat", "bulao", "madad", "bachao", "kijiye", "boliye",
        "lijiye")
}
