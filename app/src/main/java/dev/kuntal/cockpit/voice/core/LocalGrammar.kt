package dev.kuntal.cockpit.voice.core

/**
 * The offline fast path: common commands in English, Hindi (Devanagari) and Hinglish, matched on the device with no network
 * (docs/VOICE.md 3.4). Pure functions, so every phrase is a JVM test. Anything it does not know returns null and goes to the
 * cloud brain when there is one.
 */
object LocalGrammar {

    /** A command spoken at the top level of a turn, or null when the grammar does not know it. */
    fun parse(text: String): Parsed? {
        val lang = detectLang(text)
        val s = normalize(text)
        if (s.isEmpty()) return null
        val cmd = CANCEL(s) ?: stopNavigation(s) ?: addStop(s) ?: volume(s) ?: media(s) ?: openScreen(s) ?: call(s) ?: playMusic(s) ?: navigate(s)
        return cmd?.let { Parsed(it, lang) }
    }

    /** An answer while Meg waits for one: yes, no, cancel or the n-th option. Returns null for anything else (it may be an option's name). */
    fun parseAnswer(text: String): MegCommand? {
        val s = normalize(text)
        if (s.isEmpty()) return null
        CANCEL(s)?.let { return it }
        if (s in YES) return MegCommand.Yes
        if (s in NO) return MegCommand.No
        val stripped = s.removeSuffix(" wala").removeSuffix(" wali").removeSuffix(" wale").removeSuffix(" वाला").removeSuffix(" वाली").removeSuffix(" वाले").removeSuffix(" one").removePrefix("the ").removePrefix("number ").trim()
        ORDINALS.forEachIndexed { i, words -> if (stripped in words) return MegCommand.Pick(i) }
        return null
    }

    fun detectLang(text: String): Lang = when {
        text.any { it in 'ऀ'..'ॿ' } -> Lang.Hi
        normalize(text).split(' ').any { it in HINGLISH_MARKERS } -> Lang.Hinglish
        else -> Lang.En
    }

    /** Lower case, no punctuation, single spaces, and without the wake phrase or politeness words in front. */
    fun normalize(text: String): String {
        var s = text.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        var changed = true
        while (changed) {
            changed = false
            for (p in LEADING) if (s == p || s.startsWith("$p ")) { s = s.removePrefix(p).trim(); changed = true }
        }
        changed = true
        while (changed) {                                       // "next song please na": every trailing filler, in any order
            changed = false
            for (t in TRAILING) if (s.endsWith(" $t")) { s = s.removeSuffix(" $t").trim(); changed = true }
        }
        return s
    }

    // ---- rules, most specific first -------------------------------------------------------------------------------------------

    private val CANCEL = { s: String ->
        if (s in setOf("cancel", "stop", "never mind", "nevermind", "forget it", "rehne do", "rahne do", "chhodo", "chodo", "kuch nahi", "ruko",
                "रहने दो", "छोड़ो", "कुछ नहीं", "रुको")) MegCommand.Cancel else null
    }

    private fun stopNavigation(s: String): MegCommand? =
        if (Regex("^(stop|cancel|end|exit|close) (the )?(navigation|directions|route)$").matches(s) ||
            Regex("^(navigation|directions|route) (band|khatam|bandh|ruko|roko)( karo| kar do| kijiye)?$").matches(s)) MegCommand.StopNavigation else null

    private fun addStop(s: String): MegCommand? {
        Regex("^(?:add (?:a )?stop (?:at|for)|stop at|on the way|along the way|raste mein|raste me|raaste mein|raaste me|रास्ते में) (?:a |an |koi |ek )?(.+?)(?: dhundo| dhoondo| chahiye| bhi| please| ढूंढो)?$").matchEntire(s)
            ?.let { return MegCommand.AddStop(it.groupValues[1]) }
        Regex("^(?:a |an |koi |ek )?(.+?) (?:on the way|along the way|raste mein|raste me|raaste mein|raaste me)(?: dhundo| dhoondo| chahiye| bhi)?$").matchEntire(s)
            ?.let { return MegCommand.AddStop(it.groupValues[1]) }
        return null
    }

    private fun volume(s: String): MegCommand? {
        val noun = "(?:volume|awaaz|aawaz|awaz|aavaz|sound|आवाज़|आवाज|वॉल्यूम)"
        Regex("^(?:set )?$noun (?:to |level )?(\\w+|twenty \\w+)(?: kar do| karo| kijiye| pe| par| पर| कर दो| करो)?$").matchEntire(s)?.let { m ->
            number(m.groupValues[1])?.let { return MegCommand.Volume(level = it) }
        }
        Regex("^$noun (?:thoda |thodi |zara |a bit |a little )?(up|badhao|badha do|tez karo|tez|zyada karo|increase|louder|बढ़ाओ)$").matchEntire(s)?.let { return MegCommand.Volume(step = 2) }
        Regex("^$noun (?:thoda |thodi |zara |a bit |a little )?(down|kam karo|kam kar do|kam|ghatao|dheere karo|decrease|lower|quieter|कम करो)$").matchEntire(s)?.let { return MegCommand.Volume(step = -2) }
        if (s in setOf("louder", "turn it up", "turn up the volume", "increase the volume", "increase volume")) return MegCommand.Volume(step = 2)
        if (s in setOf("quieter", "turn it down", "turn down the volume", "decrease the volume", "decrease volume", "lower the volume")) return MegCommand.Volume(step = -2)
        if (s in setOf("mute", "mute it", "awaaz band karo", "awaaz band", "sound off")) return MegCommand.Volume(level = 0)
        return null
    }

    private fun media(s: String): MegCommand? = when {
        s in setOf("next", "next song", "next track", "skip", "skip song", "skip this", "skip this song", "agla", "agla gaana", "agla gana",
            "gaana badlo", "gana badlo", "song badlo", "change the song", "change song", "अगला गाना", "गाना बदलो") -> MegCommand.Media(MediaOp.Next)
        s in setOf("previous", "previous song", "previous track", "go back a song", "last song", "pichla", "pichla gaana", "pichhla gaana",
            "pichla gana", "पिछला गाना") -> MegCommand.Media(MediaOp.Prev)
        s in setOf("pause", "pause music", "pause the music", "pause song", "stop music", "stop the music", "gaana roko", "gana roko",
            "music roko", "gaana band karo", "music band karo", "गाना रोको") -> MegCommand.Media(MediaOp.Pause)
        s in setOf("play", "resume", "play music", "resume music", "continue", "gaana chalao", "gana chalao", "music chalao", "gaana lagao",
            "music lagao", "gaana bajao", "play some music", "गाना चलाओ") -> MegCommand.Media(MediaOp.Play)
        else -> null
    }

    private fun call(s: String): MegCommand? {
        Regex("^(?:call|phone|dial|ring|give a call to|make a call to) (.+?)(?: now| on (?:his|her|their) (?:mobile|phone))?$").matchEntire(s)
            ?.let { m -> return nameOrNull(m.groupValues[1])?.let { MegCommand.Call(it) } }
        Regex("^(.+?) (?:ko )?(?:call|phone|fone|कॉल|फोन) (?:karo|kar do|lagao|laga do|kijiye|karna hai|karo na|करो|कर दो|लगाओ)$").matchEntire(s)
            ?.let { m -> return nameOrNull(m.groupValues[1].removeSuffix(" ko").removeSuffix(" को"))?.let { MegCommand.Call(it) } }
        return null
    }

    private fun playMusic(s: String): MegCommand? {
        Regex("^play (?:the song |the album |songs by |music by |some )?(.+?)(?: on (?:youtube music|yt music|youtube))?(?: songs| song)?$").matchEntire(s)?.let { m ->
            val q = m.groupValues[1]
            if (q !in GENERIC_MUSIC && q !in CUT_OFF) return MegCommand.PlayMusic(q)
        }
        Regex("^(.+?) (?:ka|ki|ke|का|की|के) (?:koi |kuch |ek )?(?:gaana|gana|gaane|gane|song|songs|music|गाना|गाने) (?:lagao|chalao|bajao|sunao|play karo|laga do|chala do|baja do|suna do|लगाओ|चलाओ|बजाओ|सुनाओ)$").matchEntire(s)
            ?.let { return MegCommand.PlayMusic(it.groupValues[1]) }
        Regex("^(.+?) (?:lagao|bajao|chalao|sunao|play karo|laga do|baja do|chala do|suna do|लगाओ|बजाओ|चलाओ|सुनाओ)$").matchEntire(s)?.let { m ->
            val q = m.groupValues[1].removeSuffix(" wala gaana").removeSuffix(" gaana").removeSuffix(" song").trim()
            if (q !in GENERIC_MUSIC && Screens.find(q) == null) return MegCommand.PlayMusic(q)
        }
        return null
    }

    private fun openScreen(s: String): MegCommand? {
        Regex("^(?:open|show|show me|go to|go|switch to|take me to|take me|launch|open up) (?:the |my )?(.+?)(?: screen| page| app)?$").matchEntire(s)
            ?.let { m -> Screens.find(m.groupValues[1])?.let { return MegCommand.OpenScreen(it) } }
        Regex("^(.+?)(?: screen| page)? (?:kholo|khol do|dikhao|dikha do|pe jao|par jao|pe chalo|kholiye|खोलो|दिखाओ)$").matchEntire(s)
            ?.let { m -> Screens.find(m.groupValues[1])?.let { return MegCommand.OpenScreen(it) } }
        return null
    }

    private fun navigate(s: String): MegCommand? {
        Regex("^(?:set (?:the |my )?destination (?:to|as)|navigate to|navigate|take me to|directions to|get directions to|drive to|go to|navigation to|route to|start navigation to|let s go to|lets go to) (.+)$").matchEntire(s)
            ?.let { return placeOrNull(it.groupValues[1])?.let { q -> MegCommand.Navigate(q) } }
        Regex("^(?:mujhe |humein |hume |मुझे )?(.+?) (?:tak |ko |को |तक )?(?:chalo|chaliye|chalte hain|le chalo|le chalo na|jaana hai|jana hai|jaana he|ka rasta dikhao|ka raasta dikhao|ka rasta|ka raasta|navigate karo|ki taraf chalo|चलो|ले चलो|जाना है)$").matchEntire(s)
            ?.let { return placeOrNull(it.groupValues[1])?.let { q -> MegCommand.Navigate(q) } }
        Regex("^(?:destination|मंज़िल) (.+?)(?: set karo| set kar do| rakho| सेट करो)?$").matchEntire(s)
            ?.let { return placeOrNull(it.groupValues[1])?.let { q -> MegCommand.Navigate(q) } }
        return null
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------

    private fun nameOrNull(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it !in setOf("someone", "kisi", "kisi ko", "me", "mujhe") }

    private fun placeOrNull(raw: String): String? {
        val q = raw.trim().removePrefix("the ").trim()
        return q.takeIf { it.isNotEmpty() && it !in CUT_OFF && Screens.find(it) == null }
    }

    /** Digits, English words (zero..thirty) or Hindi number words (ek..tees). */
    fun number(w: String): Int? = w.toIntOrNull() ?: EN_NUMBERS.indexOf(w).takeIf { it >= 0 } ?: HI_NUMBERS[w]

    private val LEADING = listOf("hey meg", "hi meg", "ok meg", "okay meg", "meg", "hey", "please", "plz", "zara", "jara", "can you", "could you",
        "will you", "i want to", "i d like to", "i would like to", "हे मेग", "मेग")
    private val TRAILING = listOf("please", "plz", "na", "yaar", "jaldi", "now", "for me", "meg")
    /** What is left when the place or song itself was cut off ("navigate to", "play the"): never a destination or a search. */
    private val CUT_OFF = setOf("to", "the", "a", "an", "there", "here")

    private val YES = setOf("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "do it", "go ahead", "haan", "han", "haa", "ha", "haanji", "haan ji",
        "ji haan", "ji", "theek hai", "thik hai", "kar do", "karo", "bilkul", "हाँ", "हां", "जी", "ठीक है", "कर दो")
    private val NO = setOf("no", "nope", "nah", "don t", "dont", "nahi", "nahin", "na", "mat karo", "mat", "नहीं", "मत करो")
    private val ORDINALS = listOf(
        setOf("first", "1", "one", "1st", "pehla", "pahla", "pehli", "pahli", "pehle", "ek", "पहला", "पहली", "एक"),
        setOf("second", "2", "two", "2nd", "doosra", "dusra", "doosri", "dusri", "दूसरा", "दूसरी", "दो"),
        setOf("third", "3", "three", "3rd", "teesra", "tisra", "teesri", "tisri", "teen", "तीसरा", "तीसरी", "तीन"),
    )
    private val GENERIC_MUSIC = setOf("music", "song", "songs", "a song", "something", "some music", "gaana", "gana", "gaane", "koi gaana",
        "kuch", "kuch bhi", "anything", "the music", "it")
    private val HINGLISH_MARKERS = setOf("karo", "kar", "chalo", "lagao", "bajao", "chalao", "badlo", "kitna", "kitni", "hai", "hain",
        "mein", "ko", "ka", "ki", "ke", "kholo", "dikhao", "awaaz", "gaana", "gana", "raste", "nahi", "haan", "thoda", "jana", "jaana", "wala",
        "kya", "kaise", "kab", "mujhe", "chahiye", "dhundo", "roko", "band")
    private val EN_NUMBERS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty", "twenty one", "twenty two", "twenty three",
        "twenty four", "twenty five", "twenty six", "twenty seven", "twenty eight", "twenty nine", "thirty")
    private val HI_NUMBERS = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6,
        "che" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "baarah" to 12, "terah" to 13,
        "chaudah" to 14, "pandrah" to 15, "solah" to 16, "satrah" to 17, "atharah" to 18, "unnis" to 19, "bees" to 20, "pachchis" to 25,
        "tees" to 30, "shunya" to 0)
}
