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
        return rules(s)?.let { Parsed(it, lang) }
    }

    private fun rules(s: String): MegCommand? {
        commandOnTheWay(s)?.let { return rules(it) }
        return controls(s) ?: places(s)
    }

    /** Commands about the car and the player, tried first: their phrases are fixed and must never become a search. */
    private fun controls(s: String): MegCommand? =
        CANCEL(s) ?: stopNavigation(s) ?: addStop(s) ?: volume(s) ?: media(s) ?: control(s) ?: showApp(s) ?: goHome(s) ?: openScreen(s)

    /** Then the ones that carry a name: a contact, a video, a place nearby, a song, a destination. */
    private fun places(s: String): MegCommand? {
        return call(s) ?: youTube(s) ?: findNearby(s) ?: playMusic(s) ?: navigate(s)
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
        if (Regex("^(stop|cancel|end|exit|close) (the )?(navigation|navigating|directions|route|trip)$").matches(s) || s == "stop navigating" ||
            Regex("^(navigation|directions|route) (band|khatam|bandh|ruko|roko)( karo| kar do| kijiye)?$").matches(s)) MegCommand.StopNavigation else null

    private fun addStop(s: String): MegCommand? {
        Regex("^(?:add (?:a )?stop (?:at|for)|stop at|on the way|along the way|raste mein|raste me|raaste mein|raaste me|रास्ते में) (?:a |an |koi |ek )?(.+?)(?: dhundo| dhoondo| chahiye| bhi| please| ढूंढो)?$").matchEntire(s)
            ?.let { return MegCommand.AddStop(it.groupValues[1]) }
        Regex("^(?:a |an |koi |ek )?(.+?) (?:on the way|along the way|raste mein|raste me|raaste mein|raaste me)(?: dhundo| dhoondo| chahiye| bhi)?$").matchEntire(s)
            ?.let { return MegCommand.AddStop(it.groupValues[1]) }
        return null
    }

    /**
     * "call Aarav on the way", "play songs on the way": a command said on the drive, not a stop called "call Aarav". Returns the
     * command part; the whole phrase then means that command or nothing (it was AddStop("call aarav"), or a search for "songs on the way").
     */
    private fun commandOnTheWay(s: String): String? =
        Regex("^(.+?) (?:on the way|along the way|raste mein|raste me|raaste mein|raaste me)$").matchEntire(s)?.groupValues?.get(1)
            ?.takeIf { it.substringBefore(' ') in VERBS }

    private fun volume(s: String): MegCommand? {
        val noun = "(?:volume|awaaz|aawaz|awaz|aavaz|sound|आवाज़|आवाज|वॉल्यूम)"
        val level = "(\\w+|twenty \\w+)(?: kar do| karo| kijiye| pe| par| पर| कर दो| करो)?"
        Regex("^(?:set )?$noun (?:to |level |ko )?$level$").matchEntire(s)?.let { m ->       // "volume ko 10 karo" too
            number(m.groupValues[1])?.let { return MegCommand.Volume(level = it) }
        }
        val bit = "(?:ko )?(?:thoda |thodi |zara |a bit |a little )?"
        Regex("^$noun $bit(up|badhao|badha do|tez karo|tez|zyada karo|increase|louder|बढ़ाओ)$").matchEntire(s)?.let { return MegCommand.Volume(step = 2) }
        Regex("^$noun $bit(down|kam karo|kam kar do|kam|ghatao|dheere karo|decrease|lower|quieter|कम करो)$").matchEntire(s)
            ?.let { return MegCommand.Volume(step = -2) }
        if (s in setOf("louder", "turn it up", "turn up the volume", "turn the volume up", "increase the volume", "increase volume")) {
            return MegCommand.Volume(step = 2)
        }
        if (s in setOf("quieter", "turn it down", "turn down the volume", "turn the volume down", "decrease the volume", "decrease volume",
                "lower the volume")) return MegCommand.Volume(step = -2)
        if (s in MUTE) return MegCommand.Mute(true)
        if (s in UNMUTE) return MegCommand.Mute(false)
        if (s in FULL_VOLUME) return MegCommand.Volume(level = MegCommand.Volume.MAX)
        Regex("^$noun (?:ko )?(max|maximum|full|poora|poori|puri|pura|full on|sabse tez|पूरी|फुल)(?: kar do| karo| kijiye| कर दो| करो)?$").matchEntire(s)
            ?.let { return MegCommand.Volume(level = MegCommand.Volume.MAX) }
        return null
    }

    private fun media(s: String): MegCommand? = when {
        s in setOf("next", "next song", "next track", "skip", "skip song", "skip this", "skip this song", "agla", "agla gaana", "agla gana",
            "gaana badlo", "gana badlo", "song badlo", "change the song", "change song", "अगला गाना", "गाना बदलो",
            // "play the next song" was PlayMusic("the next"): a search for a song called "the next".
            "play next", "play next song", "play the next song", "skip to next song", "skip to the next song", "agla gaana lagao", "agla gaana chalao",
            "agla gaana bajao") -> MegCommand.Media(MediaOp.Next)
        s in setOf("previous", "previous song", "previous track", "go back a song", "last song", "pichla", "pichla gaana", "pichhla gaana",
            "pichla gana", "पिछला गाना", "play previous song", "play the previous song", "play the last song", "pichla gaana lagao",
            "pichla gaana chalao") -> MegCommand.Media(MediaOp.Prev)
        s in setOf("pause", "pause music", "pause the music", "pause song", "pause the song", "stop music", "stop the music", "stop the song",
            "stop song", "gaana roko", "gana roko", "music roko", "gaana band karo", "music band karo", "gaana band", "music band",
            "गाना रोको") -> MegCommand.Media(MediaOp.Pause)
        s in setOf("play", "resume", "play music", "resume music", "resume the music", "resume the song", "continue", "gaana chalao", "gana chalao",
            "music chalao", "gaana lagao", "music lagao", "gaana bajao", "play some music", "गाना चलाओ") -> MegCommand.Media(MediaOp.Play)
        else -> null
    }

    /** Seek, start over, shuffle, repeat, like: the player's own controls, by voice. */
    private fun control(s: String): MegCommand? {
        seek(s)?.let { return MegCommand.Control(MediaCtl.SeekBy(it)) }
        val ctl = when (s) {
            in RESTART -> MediaCtl.Restart
            in SHUFFLE_ON -> MediaCtl.Shuffle(true)
            in SHUFFLE_OFF -> MediaCtl.Shuffle(false)
            in REPEAT_ONE -> MediaCtl.Repeat(Loop.One)
            in REPEAT_ALL -> MediaCtl.Repeat(Loop.All)
            in REPEAT_OFF -> MediaCtl.Repeat(Loop.Off)
            in LIKE -> MediaCtl.Like(true)
            in DISLIKE -> MediaCtl.Like(false)
            else -> null
        }
        return ctl?.let { MegCommand.Control(it) }
    }

    /** Seconds to seek: "forward 30 seconds", "go back 10 seconds", "30 second aage", "rewind"; null when it is not a seek. */
    private fun seek(s: String): Int? {
        val amount = "(\\w+|twenty \\w+|thirty|forty|fifty|sixty) (seconds|second|secs|sec|minutes|minute|mins|min)"
        val fwd = Regex("^(?:skip |go |jump |fast )?(?:forward|ahead|aage)(?: by)? $amount$").matchEntire(s)
            ?: Regex("^$amount (?:forward|ahead|aage)(?: karo| kar do| jao)?$").matchEntire(s)
        val back = Regex("^(?:go |jump |skip )?(?:back|backward|backwards|rewind|peeche|piche)(?: by)? $amount$").matchEntire(s)
            ?: Regex("^$amount (?:back|backward|backwards|peeche|piche)(?: karo| kar do| jao)?$").matchEntire(s)
        val m = fwd ?: back
        val n = m?.let { number(it.groupValues[1]) ?: TENS[it.groupValues[1]] }
        val sec = n?.let { if (m.groupValues[2].startsWith("min")) it * SECONDS_PER_MINUTE else it }
        return when {
            s in SEEK_BACK -> -SEEK_DEFAULT_BACK
            s in SEEK_AHEAD -> SEEK_DEFAULT_AHEAD
            sec == null -> null
            fwd != null -> sec
            else -> -sec
        }
    }

    /** "open YouTube Music", "show the video", "open YouTube": the app itself in front. */
    private fun showApp(s: String): MegCommand? = when {
        s in VIDEO -> MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC, video = true)
        Regex("^(?:open|show|show me|launch|go to|switch to) (?:the )?(?:youtube music|yt music)(?: app)?$").matches(s) ||
            Regex("^(?:youtube music|yt music)(?: app)? (?:kholo|khol do|dikhao|kholiye|खोलो)$").matches(s) ->
            MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC)
        Regex("^(?:open|show|launch|go to|switch to) (?:the )?youtube(?: app)?$").matches(s) ||
            Regex("^youtube(?: app)? (?:kholo|khol do|dikhao|kholiye|खोलो)$").matches(s) -> MegCommand.ShowApp(TaskSpecs.YOUTUBE)
        else -> null
    }

    /** "play X on YouTube", "search YouTube for X", "YouTube pe X lagao": the video app, not YouTube Music. */
    private fun youTube(s: String): MegCommand? {
        val q = Regex("^(?:play|search|search for|find|show me|show|watch|put on|open) (.+?) on youtube$").matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^(?:search youtube for|search on youtube for|youtube search|look up on youtube) (.+)$").matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^youtube (?:pe|par|par se|mein|पर|पे) (.+?)(?: lagao| chalao| dikhao| search karo| dhundo| bajao| लगाओ| चलाओ| दिखाओ)$")
                .matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^(.+?) youtube (?:pe|par|mein|पर|पे) (?:lagao|chalao|dikhao|search karo|dhundo|bajao|लगाओ|चलाओ|दिखाओ)$")
                .matchEntire(s)?.groupValues?.get(1)
        return q?.trim()?.takeIf { it.isNotEmpty() && it !in CUT_OFF && it !in GENERIC_MUSIC }?.let { MegCommand.PlayOnYouTube(it) }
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
            // "my liked songs" is YouTube Music's playlist by that name: the trailing "songs" stays on.
            val q = m.groupValues[1].let { if (it.endsWith("liked") && s.endsWith("liked songs")) "$it songs" else it }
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
        // "kholo settings", "dikhao trips": the verb first, as people also say it.
        Regex("^(?:kholo|khol do|dikhao|dikha do|kholiye|खोलो|दिखाओ) (?:the |my |mera |meri )?(.+?)(?: screen| page| app)?$").matchEntire(s)
            ?.let { m -> Screens.find(m.groupValues[1])?.let { return MegCommand.OpenScreen(it) } }
        return null
    }

    /**
     * "Take me home" is a drive to the place Maps has saved as Home, not the launcher's Home screen ("go home", "home screen" stay the
     * screen). Checked before screens, since "home" is also a screen's name.
     */
    private fun goHome(s: String): MegCommand? =
        if (s in setOf("take me home", "take me back home", "drive home", "drive me home", "let s go home", "lets go home", "let s head home",
                "head home", "navigate me home", "directions home", "directions to home", "route home", "take me to my home", "ghar le chalo",
                "ghar chalo", "mujhe ghar le chalo", "ghar jana hai", "ghar jaana hai", "घर ले चलो", "घर चलो")) MegCommand.Navigate("home") else null

    /** "Find a petrol pump", "nearest ATM", "petrol pump near me", "paas mein ATM dhundo": somewhere near the car, not a named place. */
    /**
     * "petrol pump dhundo" on its own is a search; "kahan hai" and "chahiye" only with "paas mein" / "nearest" in front ("Aarav kahan
     * hai" is not a place to find).
     */
    private fun hinglishNearby(s: String): String? {
        val m = Regex("^(?<near>paas mein |paas me |aas paas |aaspaas |nearest |sabse paas (?:ka |ki |wala |wali )?)?(?:koi |ek )?(?<what>.+?) " +
            "(?<verb>dhundo|dhoondo|dhoondho|dhund do|ढूंढो|kahan hai|kaha hai|कहाँ है|chahiye|चाहिए)$").matchEntire(s) ?: return null
        val nearWord = m.groups["near"] != null
        val search = m.groups["verb"]?.value in setOf("dhundo", "dhoondo", "dhoondho", "dhund do", "ढूंढो")
        return m.groups["what"]?.value?.takeIf { nearWord || search }
    }

    private fun findNearby(s: String): MegCommand? {
        val article = "(?:a |an |the |me a |me an |me the |some |koi |ek )?"
        val near = "(?: near me| nearby| near here| around here| close by| around| near by| paas mein| paas me| aas paas| aaspaas)?"
        val verb = "(?:find|search for|look for|search|locate|show me|show|where is|where s|wheres|i need)"
        val found = Regex("^$verb $article(?:nearest |closest |nearby |near by )(.+?)$near$").matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^(?:find|search for|look for|locate|i need) $article(.+?)$near$").matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^(?:the )?(?:nearest|closest) (.+?)$near$").matchEntire(s)?.groupValues?.get(1)
            ?: Regex("^$article(.+?) (?:near me|nearby|near here|around here|close by)$").matchEntire(s)?.groupValues?.get(1)
            ?: hinglishNearby(s)
        val q = found?.trim()?.removePrefix("the ")?.trim() ?: return null
        return q.takeIf { it.isNotEmpty() && it !in CUT_OFF && Screens.find(it) == null && it.substringBefore(' ') !in VERBS }
            ?.let { MegCommand.FindNearby(it) }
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

    /** Pronouns and "back" name nobody in the phone book ("call him" was a search for a contact called "him"). */
    private fun nameOrNull(raw: String): String? = raw.trim().takeIf {
        it.isNotEmpty() && it !in setOf("someone", "somebody", "anyone", "kisi", "kisi ko", "me", "mujhe", "him", "her", "them", "back", "it", "us")
    }

    /** A place, or null when it was cut off or names a screen. Home ("navigate home", "ghar chalo") is the place Maps has saved as Home. */
    private fun placeOrNull(raw: String): String? {
        val q = raw.trim().removePrefix("the ").trim()
        if (q == "home" || q == "ghar") return "home"
        return q.takeIf { it.isNotEmpty() && it !in CUT_OFF && Screens.find(it) == null }
    }

    /** Digits, English words (zero..thirty) or Hindi number words (ek..tees). */
    fun number(w: String): Int? = w.toIntOrNull() ?: EN_NUMBERS.indexOf(w).takeIf { it >= 0 } ?: HI_NUMBERS[w]

    private val LEADING = listOf("hey meg", "hi meg", "ok meg", "okay meg", "meg", "hey", "please", "plz", "zara", "jara", "can you", "could you",
        "will you", "i want to", "i d like to", "i would like to", "हे मेग", "मेग")
    private val TRAILING = listOf("please", "plz", "na", "yaar", "jaldi", "now", "for me", "meg")
    /** What is left when the place or song itself was cut off ("navigate to", "play the"): never a destination or a search. */
    private val CUT_OFF = setOf("to", "the", "a", "an", "there", "here", "it", "that", "this")
    /** First words of a command; "<command> on the way" is that command, not a stop. */
    private val VERBS = setOf("play", "call", "phone", "dial", "ring", "navigate", "open", "show", "set", "volume", "go", "take", "skip", "pause")

    private val SEEK_BACK = setOf("rewind", "rewind a bit", "go back a bit", "thoda peeche", "thoda peeche karo")
    private val SEEK_AHEAD = setOf("fast forward", "skip ahead", "forward a bit", "thoda aage", "thoda aage karo")
    private const val SEEK_DEFAULT_BACK = 10
    private const val SEEK_DEFAULT_AHEAD = 30
    private const val SECONDS_PER_MINUTE = 60
    private val TENS = mapOf("thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60)
    private val RESTART = setOf("replay", "replay this", "replay this song", "replay the song", "restart", "restart the song",
        "restart song", "restart this song", "start again", "start the song again", "start over", "from the beginning", "from the start",
        "play from the beginning", "play it again", "play again", "play this again", "play the song again", "phir se chalao", "phir se bajao",
        "shuru se chalao", "shuru se", "dobara chalao", "dobara bajao", "gaana phir se", "gaana phir se chalao", "फिर से चलाओ")
    private val SHUFFLE_ON = setOf("shuffle", "shuffle on", "turn on shuffle", "turn shuffle on", "shuffle the songs", "shuffle songs",
        "shuffle my music", "shuffle karo", "shuffle kar do", "shuffle chalu karo")
    private val SHUFFLE_OFF = setOf("shuffle off", "turn off shuffle", "turn shuffle off", "stop shuffling", "no shuffle", "shuffle band karo",
        "shuffle band kar do", "shuffle hatao")
    private val REPEAT_ONE = setOf("repeat this song", "repeat this", "repeat song", "repeat the song", "repeat one", "loop this song",
        "loop this", "put this on repeat", "put this song on repeat", "on repeat", "repeat karo", "yeh gaana repeat karo", "ye gaana repeat karo",
        "gaana repeat karo", "repeat kar do")
    private val REPEAT_ALL = setOf("repeat all", "repeat the playlist", "repeat playlist", "repeat the queue", "loop the playlist",
        "loop all", "sab repeat karo", "playlist repeat karo")
    private val REPEAT_OFF = setOf("repeat off", "turn off repeat", "turn repeat off", "stop repeating", "no repeat", "repeat band karo",
        "repeat band kar do", "repeat hatao")
    private val LIKE = setOf("like this song", "like this", "like the song", "like it", "i like this song", "i like this", "i like this one",
        "thumbs up", "add to liked songs", "add this to liked songs", "add this to my liked songs", "save this song", "love this song",
        "i love this song", "yeh gaana pasand hai", "ye gaana pasand hai", "gaana like karo", "like karo", "like kar do", "ये गाना पसंद है")
    private val DISLIKE = setOf("dislike this", "dislike this song", "dislike", "thumbs down", "i don t like this song", "i don t like this",
        "i dont like this song", "i dont like this", "don t play this again", "dont play this again", "yeh gaana pasand nahi",
        "ye gaana pasand nahi", "yeh gaana pasand nahi hai", "dislike karo", "dislike kar do")
    private val VIDEO = setOf("show the video", "show video", "show me the video", "switch to video", "play the video", "video mode",
        "watch the video", "show the music video", "video dikhao", "video chalao", "gaane ka video dikhao", "वीडियो दिखाओ")

    private val MUTE = setOf("mute", "mute it", "mute the music", "mute the sound", "mute the volume", "mute karo", "mute kar do",
        "awaaz band karo", "awaaz band", "awaaz band kar do", "sound off", "sound band karo", "आवाज़ बंद करो", "आवाज बंद करो")
    private val UNMUTE = setOf("unmute", "unmute it", "un mute", "unmute the music", "unmute the sound", "unmute karo", "unmute kar do",
        "sound on", "sound back on", "turn the sound back on", "turn the sound on", "awaaz chalu karo", "awaaz chalu", "awaaz wapas karo",
        "awaaz wapas lao", "आवाज़ चालू करो", "आवाज चालू करो")
    private val FULL_VOLUME = setOf("full volume", "max volume", "maximum volume", "volume all the way up", "turn it all the way up",
        "turn the volume all the way up", "full awaaz", "poori awaaz", "puri awaaz", "poori awaaz karo", "full awaaz karo")

    private val YES = setOf("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "do it", "go ahead", "haan", "han", "haa", "ha", "haanji", "haan ji",
        "ji haan", "ji", "theek hai", "thik hai", "kar do", "karo", "bilkul", "हाँ", "हां", "जी", "ठीक है", "कर दो")
    private val NO = setOf("no", "nope", "nah", "don t", "dont", "nahi", "nahin", "na", "mat karo", "mat", "नहीं", "मत करो")
    private val ORDINALS = listOf(
        setOf("first", "1", "one", "1st", "pehla", "pahla", "pehli", "pahli", "pehle", "ek", "पहला", "पहली", "एक"),
        setOf("second", "2", "two", "2nd", "doosra", "dusra", "doosri", "dusri", "दूसरा", "दूसरी", "दो"),
        setOf("third", "3", "three", "3rd", "teesra", "tisra", "teesri", "tisri", "teen", "तीसरा", "तीसरी", "तीन"),
    )
    private val GENERIC_MUSIC = setOf("music", "song", "songs", "a song", "something", "some music", "gaana", "gana", "gaane", "koi gaana",
        "kuch", "kuch bhi", "anything", "the music", "it", "that", "this", "again", "on youtube music", "on youtube", "on yt music")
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
