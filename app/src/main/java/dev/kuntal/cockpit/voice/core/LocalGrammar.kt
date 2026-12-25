package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.PlaceQuery

/**
 * The offline fast path: common commands in English, Hindi (Devanagari) and Hinglish, matched on the device with no network
 * (docs/VOICE.md 3.4). Pure functions, so every phrase is a JVM test. Anything it does not know returns null and goes to the
 * cloud brain when there is one.
 */
object LocalGrammar {
    /** What is read before "hey", "please" and the like are cut: screen control's words, "home please" (go home), "hey girl wake word off". */
    private fun asSaid(text: String): MegCommand? = ScreenPhrases.parse(text)
        ?: (if (RX_HOME_WISH.matches(text.trim().lowercase())) MegCommand.Navigate("home") else null)
        ?: PrefPhrases.wakeFirst(text)

    /** A command spoken at the top level of a turn, or null when the grammar does not know it. [lang]: pass it when already known. */
    fun parse(text: String, lang: Lang = detectLang(text)): Parsed? {
        asSaid(text)?.let { return Parsed(it, lang) }
        val s = normalize(text)
        if (s.isEmpty()) return null
        val c = rules(s)
        // "phone connect nahi ho raha, bluetooth settings kholo": a remark, then a control, is no call to someone of that name (v60)
        val control = if (c is MegCommand.Call && c.name.split(' ').size > 2) Remarks.after(s, ::controls) else null
        return (control ?: c ?: Remarks.command(s, ::controls))?.let { Parsed(songWithNow(text, s, it), lang) }
    }

    /**
     * "Play Right Now" is a song: "now" is dropped from the end of every command ("next song now"), but in a song's name it is a
     * word of the title, and the search was for "right". A played song keeps it; "play Arijit now" then searches "arijit now",
     * which still finds Arijit.
     */
    private fun songWithNow(text: String, s: String, c: MegCommand): MegCommand {
        if (c !is MegCommand.PlayMusic) return c
        val kept = normalize(text, keepNow = true)
        return if (kept == s) c else playMusic(kept) ?: c
    }

    /** What was refused is not done, whatever rule would have taken it ([Negation]); what was corrected is not done as first said. */
    private fun rules(said: String): MegCommand? {
        val s = LoosePhrases.reword(said)
        if (Negation.refuses(s)) return allRules(s)?.takeIf(Negation::meansIt)
        val meant = Correction.of(s, ::single)
        return if (meant != null) meant.command else allRules(s)
    }

    /** Whether [s] starts or ends as a command does: "call Mom", "Arijit bajao". */
    internal fun commandLike(s: String): Boolean = s.substringBefore(' ') in STARTERS || (' ' in s && s.substringAfterLast(' ') in ENDERS)

    private fun allRules(s: String): MegCommand? {
        commandOnTheWay(s)?.let { return rules(it) }
        val c = controls(s)
        // The fill-up and service logs read words anywhere in the sentence, so "filled 30 litres and then navigate to the office"
        // was one fill-up and the navigation was dropped; a stop takes all that follows it ("a stop at the airport and call mom").
        // For those, a split into several commands wins when there is one.
        if (c.logs || c is MegCommand.AddStop) return multi(s) ?: c
        return (c ?: multi(s) ?: AppPhrases.parse(s, places(s)) ?: MemoryPhrases.loose(s) ?: LoosePhrases.late(s)).takeUnless(Reported::aboutSomeone)
    }

    /** One command, never split: a part of a several-part request. */
    private fun single(s: String): MegCommand? {
        val c = (commandOnTheWay(s)?.let { single(it) }) ?: controls(s) ?: AppPhrases.parse(s, places(s))
        return c?.takeIf { !Negation.refuses(s) || Negation.meansIt(it) }
    }

    /**
     * "Navigate to the airport and call Rahul", "next song then volume up": split at an "and" / "then" whose next word starts a
     * command, when every part is a command of its own. "Play rock and roll" stays one song: "roll" starts nothing. Hinglish puts
     * the verb last ("airport chalo aur Arijit bajao"), so a part that ends on a Hinglish verb counts as starting a command too.
     */
    private fun multi(s: String, depth: Int = 0): MegCommand.Multi? {
        if (depth >= MAX_PARTS - 1) return null
        return RX_JOIN.findAll(s).firstNotNullOfOrNull { m -> joined(s.substring(0, m.range.first).trim(), s.substring(m.range.last + 1).trim(), depth) }
    }

    private fun joined(left: String, right: String, depth: Int): MegCommand.Multi? {
        if (left.isEmpty() || (right.substringBefore(' ') !in STARTERS && right.substringAfterLast(' ') !in ENDERS)) return null
        // a part that is only a guess ([MegCommand.Loose]) makes no sure list of commands
        val first = single(left)?.takeIf { it != MegCommand.Cancel && it !is MegCommand.Loose } ?: return null
        val rest = multi(right, depth + 1)?.parts ?: single(right)?.takeIf { it != MegCommand.Cancel && it !is MegCommand.Loose }?.let { listOf(it) }
            ?: return null
        return MegCommand.Multi(listOf(first) + rest)
    }

    private const val MAX_PARTS = 6
    /** Words after an "and" that make a sentence of their own rather than the rest of a place's name. */
    private const val CLAUSE_WORDS = 3
    private val RX_JOIN = Regex(" (?:and then|and also|and|then|after that|aur phir|aur|phir|uske baad) ")
    private val STARTERS = setOf(
        "play", "call", "phone", "dial", "ring", "navigate", "open", "show", "set", "volume", "go", "take", "skip", "pause", "tell", "message",
        "text", "msg", "send", "remember", "note", "find", "add", "stop", "next", "previous", "mute", "unmute", "turn", "search", "resume",
        "louder", "quieter", "whatsapp", "sms", "close", "exit", "quit", "switch", "brightness", "dim", "zoom", "export", "delete", "increase",
        "decrease", "lower", "raise", "reduce", "make", "enable", "disable",
    )
    /** Last words of a Hinglish command: "aur Arijit bajao", "aur ghar chalo". */
    private val ENDERS = setOf(
        "bajao", "lagao", "chalao", "sunao", "chalo", "karo", "kholo", "dikhao", "dhundo", "dhoondo", "badhao", "do", "hatao", "बजाओ", "लगाओ", "चलाओ",
        "चलो", "करो", "खोलो",
    )

    /** Commands about the car and the player, tried first: their phrases are fixed and must never become a search. */
    private fun controls(s: String): MegCommand? =
        CANCEL(s) ?: prefs(s) ?:
            spelled(s, ::stopNavigation) ?: addStop(s) ?: LoosePhrases.early(s) ?: spelled(s, VolumePhrases::parse) ?: spelled(s, ::media) ?: control(s) ?:
            showApp(s) ?: talk(s) ?: goHome(s) ?: if (s.length > LONGEST_CONTROL) null else openScreen(s) ?: cockpitCommand(s)

    /** A control is short: a whole story read out (or a passenger's chatter) is not searched for one. */
    private const val LONGEST_CONTROL = 120

    /** Team meg: "what can you do", a setting or Home's layout. */
    private fun prefs(s: String): MegCommand? =
        if (s.length > LONGEST_CONTROL) null else HelpPhrases.parse(s) ?:
            SavePlacePhrases.parse(s) ?: PrefPhrases.parse(s) ?: HomePhrases.parse(s) ?: PrefRules.parse(s)

    /**
     * The phrase books of the car, the service log, driving, notes, messages and split view. Notes and messages come before the
     * fill-up and service logs: those match on words anywhere in the sentence, so "tell Mom I got the oil changed" and "tell Rahul
     * to fill 20 litres" were logged instead of sent. A sentence that starts with tell / message / remember is never a log entry.
     */
    private fun talk(s: String): MegCommand? =
        SayAgainPhrases.parse(s) ?: ClockPhrases.parse(s) ?: ParkingPhrases.parse(s) ?: ReminderPhrases.parse(s) ?: MemoryPhrases.parse(s) ?:
            ClosePhrases.whatsApp(s) ?:
            MessagePhrases.any(s) ?: CarPhrases.parse(s) ?: ServicePhrases.parse(s) ?:
            DrivePhrases.parse(s) ?: SplitPhrases.parse(s) ?: IdentityPhrases.parse(s) ?: TripPhrases.parse(s) ?: MediaPhrases.parse(s)

    /** [rule] on [s] as it is, then with its Devanagari command words in Latin letters ([HindiWords]). */
    private fun spelled(s: String, rule: (String) -> MegCommand?): MegCommand? = rule(s) ?: HindiWords.latin(s).takeIf { it != s }?.let(rule)

    /** Then the ones that carry a name: a contact, a video, a place nearby, a song, a destination. */
    private fun places(s: String): MegCommand? {
        return call(s) ?: youTube(s) ?: findNearby(s) ?: onTheMap(s) ?: playMusic(s) ?: navigate(s)
    }

    /** An answer while Meg waits for one: yes, no, cancel or the n-th option. Returns null for anything else (it may be an option's name). */
    fun parseAnswer(text: String): MegCommand? {
        val s = normalize(text).ifEmpty { withoutWakeName(text) }
        if (s.isEmpty()) return null
        CANCEL(s)?.let { return it }
        if (Answers.callsOff(s)) return MegCommand.Cancel
        if (s in YES || Answers.yes(s) || Agreed.yes(text)) return MegCommand.Yes
        if (s in NO) return MegCommand.No
        val stripped = s.replace(PICK_LEAD, "").replace(PICK_TAIL, "")
        ORDINALS.forEachIndexed { i, words -> if (stripped in words) return MegCommand.Pick(i) }
        return null
    }

    /**
     * "Okay Meg" as an answer is a yes, but the whole of it is the wake phrase that [normalize] cuts from the front of a command,
     * which left nothing. Here only her name goes, so "okay" is left ("hey Meg" leaves "hey", which is no answer).
     */
    private fun withoutWakeName(text: String): String =
        text.lowercase().split(NOT_A_LETTER).filter { it.isNotEmpty() && it !in WAKE_NAME }.joinToString(" ")

    private val WAKE_NAME = setOf("meg", "मेग")
    private val NOT_A_LETTER = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    fun detectLang(text: String): Lang = when {
        text.any { it in 'ऀ'..'ॿ' } -> Lang.Hi
        HinglishMarkers.heard(normalize(text)) -> Lang.Hinglish
        else -> Lang.En
    }

    /** Lower case, no punctuation, single spaces, and without the wake phrase or politeness words in front. */
    fun normalize(text: String): String = normalize(text, keepNow = false)

    private fun normalize(text: String, keepNow: Boolean): String {
        // "3,200" and "1,20,000" are one number each and "32.5" keeps its point (a fill-up); every other comma and dot is punctuation.
        var s = text.replace(ZERO_WIDTH, "").lowercase().replace(THOUSANDS, "").replace(NON_WORD, " ").replace(STRAY_DOT, " ").replace(SPACES, " ").trim()
        var changed = true
        while (changed) {
            changed = false
            for (p in LEADING) if (s == p || s.startsWith("$p ")) { s = s.removePrefix(p).trim(); changed = true }
            for (f in FILLERS) if (s.startsWith("$f ")) { s = s.removePrefix(f).trim(); changed = true }
        }
        s = s.replace(HESITATION, "")                            // "play uh Arijit Singh"
        if (MUSIC_CHALO.containsMatchIn(s)) s = s.removePrefix("chalo ")
        changed = true
        while (changed) {                                       // "next song please na": every trailing filler, in any order
            changed = false
            for (t in TRAILING) if (s.endsWith(" $t") && !(keepNow && t == NOW)) { s = s.removeSuffix(" $t").trim(); changed = true }
        }
        return s
    }

    // ---- rules, most specific first -------------------------------------------------------------------------------------------

    private val CANCEL = { s: String -> if (s in CANCEL_WORDS) MegCommand.Cancel else null }

    private fun stopNavigation(s: String): MegCommand? =
        if (RX_STOP_NAV.matches(s) || s == "stop navigating" || RX_STOP_NAV_HI.matches(s)) MegCommand.StopNavigation else null

    private fun addStop(s: String): MegCommand? {
        if (RX_REMOVE_STOP.matches(s) || RX_REMOVE_STOP_HI.matches(s)) return MegCommand.RemoveStop(next = !RX_LAST_STOP.containsMatchIn(s))
        // "add a petrol pump on the way" before "<X> on the way": the stop is the pump, not "add a petrol pump"
        val m = RX_ADD_STOP.matchEntire(s) ?: RX_ADD_A.matchEntire(s) ?: RX_STOP_ON_THE_WAY.matchEntire(s) ?: return null
        return SpokenNames.stop(m.groupValues[1])?.let { LooseRoute.stopAt(it, s) }
    }

    /**
     * "call Aarav on the way", "play songs on the way": a command said on the drive, not a stop called "call Aarav". Returns the
     * command part; the whole phrase then means that command or nothing (it was AddStop("call aarav"), or a search for "songs on the way").
     */
    private fun commandOnTheWay(s: String): String? =
        RX_ON_THE_WAY.matchEntire(s)?.groupValues?.get(1)
            ?.takeIf { it.substringBefore(' ') in VERBS }

    private fun media(s: String): MegCommand? = MorePhrases.parse(s) ?: mediaOp(s) ?: mediaOp(s.replace(SAID_TO_HER, "").replace(PLAY_ME, "play "))

    /** The whole of [s] is a phrase for the player: a song's name is never cut to fit one ("abhi na jaao", "play me and you"). */
    private fun mediaOp(s: String): MegCommand? = when (s) {
        in NEXT -> MediaOp.Next
        in PREV -> MediaOp.Prev
        in PAUSE -> MediaOp.Pause
        in PLAY -> MediaOp.Play
        else -> null
    }?.let { MegCommand.Media(it) }

    /** Seek, start over, shuffle, repeat, like: the player's own controls, by voice. */
    private fun control(s: String): MegCommand? = playerControl(s) ?: MusicPhrases.parse(s) { media(it) ?: MediaPhrases.parse(it) }

    private fun playerControl(s: String): MegCommand? {
        SeekPhrases.seconds(s)?.let { return MegCommand.Control(MediaCtl.SeekBy(it)) }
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

    /** "open YouTube Music", "show the video", "open YouTube": the app itself in front. */
    private fun showApp(s: String): MegCommand? = when {
        s in VIDEO -> MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC, video = true)
        RX_SHOW_YTM.matches(s) || RX_SHOW_YTM_HI.matches(s) ->
            MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC)
        RX_SHOW_YT.matches(s) || RX_SHOW_YT_HI.matches(s) -> MegCommand.ShowApp(TaskSpecs.YOUTUBE)
        else -> AppPhrases.known(s)
    }

    /** "play X on YouTube", "search YouTube for X", "YouTube pe X lagao": the video app, not YouTube Music. */
    private fun youTube(s: String): MegCommand? {
        val q = RX_YT.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) }
        return q?.trim()?.takeIf { it.isNotEmpty() && it !in CUT_OFF && it !in GENERIC_MUSIC }?.let { MegCommand.PlayOnYouTube(it) }
    }

    private fun call(s: String): MegCommand? {
        RX_CALL.matchEntire(s)?.let { m -> return nameOrNull(m.groupValues[1])?.let { MegCommand.Call(it) } }
        RX_CALL_HI.matchEntire(s)?.let { m -> return nameOrNull(m.groupValues[1].removeSuffix(" ko").removeSuffix(" को"))?.let { MegCommand.Call(it) } }
        return null
    }

    private fun playMusic(s: String): MegCommand? {
        RX_PLAY.matchEntire(s)?.let { m ->
            // "my liked songs" is YouTube Music's playlist by that name: the trailing "songs" stays on.
            val q = m.groupValues[1].let { if (it.endsWith("liked") && s.endsWith("liked songs")) "$it songs" else it }
            if (SpokenNames.elsewhere(s)) return null
            if (q !in GENERIC_MUSIC && q !in CUT_OFF && !TalkPhrases.isTalk(q)) return MegCommand.PlayMusic(MusicSearch.album(q, s))
        }
        RX_PLAY_BY_HI.matchEntire(s)?.takeIf { !SpokenNames.notASong(it.groupValues[1]) }?.let { return MegCommand.PlayMusic(it.groupValues[1]) }
        return RX_PLAY_HI.matchEntire(s)?.let { m -> hindiSong(m.groupValues[1])?.let { MegCommand.PlayMusic(it) } }
    }

    /**
     * The song in "<x> bajao / sunao": null when x is something to tell rather than play ("ek joke sunao", "kuch funny sunao"),
     * which is the chat model's. The filler around a mood goes, so the search is for "romantic", not "kuch romantic sa".
     */
    private fun hindiSong(raw: String): String? {
        val q = raw.removeSuffix(" wala gaana").removeSuffix(" gaana").removeSuffix(" song").trim()
        if (TalkPhrases.isTalk(q) || SpokenNames.notASong(q)) return null
        // "AC chala do", "wiper chalao": a part of the car switched on, not a song called "AC". She has no control of these; the
        // chat model says so instead of playing something.
        if (q.split(' ').any { it in CAR_PARTS }) return null
        val w = q.split(' ').toMutableList()
        while (w.size > 1 && w.first() in SONG_LEAD) w.removeAt(0)
        while (w.size > 1 && w.last() in SONG_TAIL) w.removeAt(w.lastIndex)
        // "ek gaana sunao", "koi gaana bajao" name no song: "ek" or "koi" alone is not one.
        return w.joinToString(" ").takeIf { it !in GENERIC_MUSIC && it !in SONG_LEAD && it != "ek" && Screens.find(it) == null }
    }

    private fun openScreen(s: String): MegCommand? {
        if (RX_RESET_TRIP.matches(s)) return MegCommand.ResetTrip()
        if (RX_RADIO_ON.matches(s)) return MegCommand.OpenScreen("radio")
        // "open X", "X kholo", "kholo X" (the verb first, as people also say it), and a screen said on its own ("settings", "back to
        // home", "drive screen"), which went to the chat model and could only be talked about.
        return SCREEN_FORMS.firstNotNullOfOrNull { rx -> rx.matchEntire(s)?.groupValues?.get(1)?.let(Screens::find) }?.let { MegCommand.OpenScreen(it) }
    }

    /**
     * "Take me home" is a drive to the place Maps has saved as Home, not the launcher's Home screen ("go home", "home screen" stay the
     * screen). Checked before screens, since "home" is also a screen's name.
     */
    private fun goHome(s: String): MegCommand? =
        if (s in HOME_PHRASES) MegCommand.Navigate("home") else null

    /** "Find a petrol pump", "nearest ATM", "petrol pump near me", "paas mein ATM dhundo": somewhere near the car, not a named place. */
    /**
     * "petrol pump dhundo" on its own is a search; "kahan hai" and "chahiye" only with "paas mein" / "nearest" in front ("Aarav kahan
     * hai" is not a place to find), or after a kind of place: "petrol pump kahan hai" can only mean the nearest one.
     */
    private fun hinglishNearby(s: String): String? {
        val m = RX_NEARBY_HI.matchEntire(s) ?: return null
        val nearWord = m.groups["near"] != null
        val search = m.groups["verb"]?.value in SEARCH_VERBS
        return m.groups["what"]?.value?.takeIf { nearWord || search || PlaceQuery.of(it).kind }
    }

    /** "Petrol pump kahan hai", "hospital pe le chalo", "is there a toilet" (nearby): the place alone, or no kind of place is seen in it. */
    private fun onlyPlace(q: String): String = q.trim().replace(NEARBY_ASKED, "").replace(NEARBY_VERB, "").removePrefix("the ").trim()

    private fun findNearby(s: String): MegCommand? {
        val found = RX_NEARBY.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) } ?: hinglishNearby(s)
            ?: NEARBY_GO.matchEntire(s)?.groupValues?.get(1)
        val q = found?.let(::onlyPlace) ?: return null
        // "find parking nearby": said with a word of nearness, "parking" is a place to find, not the parking-sensors screen.
        val screen = Screens.find(q) != null && !RX_NEAR_WORD.containsMatchIn(s)
        if (MusicSearch.music(q, s)) return playMusic("play $q")
        return q.takeIf { it.isNotEmpty() && it !in CUT_OFF && !screen && it.substringBefore(' ') !in VERBS && !joinsAClause(it) }
            ?.takeIf { RX_NEAR_WORD.containsMatchIn(s) || SpokenNames.nearby(it) }?.let { MegCommand.FindNearby(it) }
    }

    /**
     * "pharmacy and the music is too loud", "pharmacy nearby and turn it down": what follows the "and" is a second sentence, not
     * part of the place, so the whole goes to the model rather than becoming one odd search. "beer and wine shop" stays a place.
     */
    private fun joinsAClause(q: String): Boolean {
        val join = RX_CLAUSE_JOIN.find(q) ?: return false
        val rest = q.substring(join.range.last + 1)
        return rest.split(' ').size >= CLAUSE_WORDS || rest.substringBefore(' ') in STARTERS
    }

    /** "Map pe airport lagao": put on the map, not played. */
    private fun onTheMap(s: String): MegCommand? = RX_ON_THE_MAP.matchEntire(s)?.let { placeOrNull(it.groupValues[1]) }?.let { MegCommand.Navigate(it) }

    private fun navigate(s: String): MegCommand? {
        if (RX_ASK_DESTINATION.matches(s)) return MegCommand.AskDestination
        val english = RX_NAVIGATE.matchEntire(s)
        val hindi = if (english == null) RX_NAVIGATE_HI.matchEntire(s) else null
        val m = english ?: hindi ?: RX_DESTINATION.matchEntire(s) ?: return null
        // "go to the doctor tomorrow" is a plan, not a drive now
        val place = placeOrNull(m.groupValues[1], whenToo = hindi != null)?.takeUnless { p -> p.split(' ').any { it in LATER } }
        // "set the destination to" with the place cut off: she asks for it rather than leaving it to the model
        return if (place != null) LooseRoute.drive(place, s) else MegCommand.AskDestination.takeIf { RX_SET_DESTINATION.containsMatchIn(s) }
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------

    /** Pronouns and "back" name nobody in the phone book ("call him" was a search for a contact called "him"). */
    private fun nameOrNull(raw: String): String? = raw.trim().takeIf {
        it.isNotEmpty() && it !in NOBODY
    }?.let(SpokenNames::person)

    /** A place, or null when it was cut off or names a screen. Home ("navigate home", "ghar chalo") is the place Maps has saved as Home.
     *  [whenToo]: said the Hindi way ("ab airport chalo"), where "ab" and "chalo" are no part of the name; "navigate to Chalo Punjab" is one. */
    private fun placeOrNull(raw: String, whenToo: Boolean = false): String? {
        val said = Plausible.bare(raw).removePrefix("the ")
        val bare = said.replaceFirst(BEFORE_PLACE, "").trim()
        if (bare == "home" || bare == "ghar" || bare == "घर") return "home"
        val q = if (whenToo) bare else said.replaceFirst(BACK_TO, "").trim()
        return q.takeIf { it.isNotEmpty() && it !in CUT_OFF && Screens.find(it) == null && !SpokenNames.manner(it) }
    }

    /** Digits, English words (zero..thirty) or Hindi number words (ek..tees). */
    fun number(w: String): Int? = w.toIntOrNull() ?: EN_NUMBERS.indexOf(w).takeIf { it >= 0 } ?: HI_NUMBERS[w]

    // The recogniser writes the driver's hesitation down too: "umm play Arijit" was no command, and went to the chat model. The wake
    // phrases the driver can switch on (Settings > Wake phrases: "hey girl", "girl", "hey AI") lead a sentence as "hey Meg" does.
    private val LEADING = listOf("hey meg", "hi meg", "ok meg", "okay meg", "meg", "hey girl", "girl", "hey ai", "hey", "please", "plz", "zara",
        "jara", "i need you to", "i need to", "can you", "could you", "will you", "i want to", "i d like to", "i would like to", "हे मेग", "मेग",
        "umm", "um", "uhh", "uh",
        "hmm", "erm", "er", "okay so", "ok so", "so")
    /** Only in front of more words: "okay" or "acha" on its own is an answer (yes), not a filler. */
    private val FILLERS = listOf("okay", "ok", "acha", "achha", "uhm", "arre", "arrey")
    private const val NOW = "now"
    private val TRAILING = listOf("please", "plz", "na", "yaar", "jaldi", "jaldi se", "now", "ab", "for me", "meg")
    /** What is left when the place or song itself was cut off ("navigate to", "play the"): never a destination or a search. */
    private val CUT_OFF = setOf("to", "the", "a", "an", "there", "here", "it", "that", "this")
    /** First words of a command; "<command> on the way" is that command, not a stop. */
    private val VERBS = setOf("play", "call", "phone", "dial", "ring", "navigate", "open", "show", "set", "volume", "go", "take", "skip", "pause")

    private val RESTART = setOf("replay", "replay this", "replay this song", "replay the song", "restart", "restart the song",
        "restart song", "restart this song", "start again", "start the song again", "start over", "from the beginning", "from the start",
        "play from the beginning", "play it again", "play again", "play this again", "play this song again", "play the song again",
        "play that again", "play that song again",
        "phir se chalao", "phir se bajao",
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

    private val YES = setOf("yes", "yes keep it", "yes keep", "haan rakh lo", "haan rakho", "yes save it", "haan save karo", "yeah", "yep", "yup",
        "sure", "ok", "okay", "do it", "go ahead", "haan", "han", "haa", "ha", "haanji", "haan ji",
        "ji haan", "ji", "theek hai", "thik hai", "kar do", "karo", "bilkul", "हाँ", "हां", "जी", "ठीक है", "कर दो")
    private val NO = setOf("no", "nope", "nah", "don t", "dont", "nahi", "nahin", "na", "mat karo", "mat", "नहीं", "मत करो")
    private val ORDINALS = listOf(
        setOf("first", "1", "one", "1st", "pehla", "pahla", "pehli", "pahli", "pehle", "ek", "पहला", "पहली", "एक"),
        setOf("second", "2", "two", "2nd", "doosra", "dusra", "doosri", "dusri", "दूसरा", "दूसरी", "दो"),
        setOf("third", "3", "three", "3rd", "teesra", "tisra", "teesri", "tisri", "teen", "तीसरा", "तीसरी", "तीन"),
    )
    private val GENERIC_MUSIC = setOf("music", "song", "songs", "a song", "something", "some music", "gaana", "gana", "gaane", "koi gaana",
        "kuch", "kuch bhi", "anything", "the music", "it", "that", "this", "again", "on youtube music", "on youtube", "on yt music")
    private val EN_NUMBERS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty", "twenty one", "twenty two", "twenty three",
        "twenty four", "twenty five", "twenty six", "twenty seven", "twenty eight", "twenty nine", "thirty")
    private val HI_NUMBERS = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6,
        "che" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "baarah" to 12, "terah" to 13,
        "chaudah" to 14, "pandrah" to 15, "solah" to 16, "satrah" to 17, "atharah" to 18, "unnis" to 19, "bees" to 20, "pachchis" to 25,
        "tees" to 30, "shunya" to 0)
}

// ---- LocalGrammar's patterns and phrase sets, compiled once: parse runs on every turn, and building ~40 Regex objects each time
// cost the weak SoC. Top level, not in the object, to keep the rules readable apart from the data.

/** Dropped, not turned into spaces: a ZWJ/ZWNJ inside a Devanagari word is part of how it is written, not a word break. */
private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\uFEFF]")
private val NON_WORD = Regex("[^\\p{L}\\p{M}\\p{N} .]")
// Western "3,200" and Indian "1,20,000" grouping: a comma before pairs of digits that end in a group of three.
private val THOUSANDS = Regex("(?<=\\d),(?=(?:\\d{2},)*\\d{3}(?!\\d))")
private val STRAY_DOT = Regex("(?<!\\d)\\.|\\.(?!\\d)")
private val SPACES = Regex("\\s+")
/** The driver's hesitation inside a sentence; in front it goes with the other fillers. */
private val HESITATION = Regex("(?<= )(?:uhh|uh|umm|um) ")
/** "Chalo koi gaana lagao": "come on", not a word of the song. */
private val MUSIC_CHALO = Regex("^chalo .*(?:gaana|gana|gaane|music|song|songs) (?:lagao|bajao|chalao|sunao)$")
/** Home is a drive there when it is wished for; "go home" alone stays the cockpit's Home screen. Before [LocalGrammar.normalize] takes the wish. */
private val RX_HOME_WISH = Regex("^(?:(?:hey |ok |okay )?meg,? )?(?:i (?:want|need|have|would like) to|i'd like to" +
    "|i wanna) go (?:back )?home[.!]?(?: now| please)?[.!]?$")
/** "Navigate to wapas office": back to a place. */
private val BACK_TO = Regex("^(?:wapas|wapis|vapas|vapis|वापस) ")
/**
 * "Wapas ghar chalo", "ab ghar chalo", "yaar jaldi airport chalo": back to a place, or when to go; no part of its name. "AB Road" is one.
 */
private val BEFORE_PLACE = Regex("^(?:(?:wapas|wapis|vapas|vapis|वापस|ab(?! (?:road|rd|block|nagar)\\b)|abhi|jaldi se|jaldi|phir se|phir|chalo|haan ji|haan|" +
    "bhai|bhaiya|yaar|zara|jara|अब|अभी|जल्दी|फिर) )+")
/** Said to her, or when, in front of a phrase for the player: "yaar gaana lagao", "abhi gaana bajao". */
private val SAID_TO_HER = Regex("^(?:(?:yaar|bhai|bhaiya|ab|abhi|jaldi se|jaldi|zara|jara) )+")
private val PLAY_ME = Regex("^play (?:me|us) ")
/** Around the answer to "Which one?": "number one", "option two", "the second one", "doosra wala". "The one" is only begun ("... from office"). */
private val PICK_LEAD = Regex("^(?!the one$)(?:(?:the|number|option) )+")
private val PICK_TAIL = Regex("(?: (?:wala|wali|wale|वाला|वाली|वाले|one|option|number))+$")
private val RX_ON_THE_MAP = Regex("^(?:google )?maps? (?:pe|par|mein|me) (.+?) (?:lagao|laga do|daalo|daal do|dalo|set karo|set kar do)$")
private val CANCEL_WORDS = setOf("cancel", "stop", "never mind", "nevermind", "forget it", "rehne do", "rahne do", "chhodo", "chodo", "kuch nahi",
    "ruko", "रहने दो", "छोड़ो", "कुछ नहीं", "रुको")
private val RX_STOP_NAV = Regex("^(stop|cancel|end|exit|close) (the )?(navigation|navigating|directions|route|trip)" +
    "(?: (?:we re|we are|i m) (?:here|there))?$")
private val RX_STOP_NAV_HI = Regex("^(navigation|directions|route) (band|khatam|bandh|ruko|roko)( karo| kar do| kijiye)?$")
private const val ON_THE_WAY = "(?:on the way|along the way|raste mein|raste me|raaste mein|raaste me)"
private val RX_ADD_STOP = Regex("^(?:add (?:a )?stop (?:at|for)|stop at|on the way|along the way|raste mein|raste me|raaste mein|raaste me|रास्ते में) " +
    "(?:a |an |koi |ek )?(.+?)(?: dhundo| dhoondo| chahiye| bhi| please| ढूंढो| add karo| add kar do| jodo| jod do| daalo| daal do|" +
    "(?: pe| par| पर| पे)? (?:rukna hai|rukna|rukenge|ruk jaana|ruk jana|रुकना है|रुकना|रुकेंगे))?$")
/** "Add a petrol pump", "add an ATM stop", "add a stop": a stop by its kind (team meg, for maps). */
private val RX_ADD_A = Regex("^add (?:a|an|one|ek) (?!note|reminder|song|songs|tile|shortcut|contact|playlist|fill|fuel|litre|liter|stop$)(.+?)(?: stop)?" +
    "(?: on the way| to the route| to my route)?$")
private val RX_REMOVE_STOP = Regex("^(?:remove|skip|cancel|delete|drop|take off)(?: the| my)?(?: next| last| this| that)? stop" +
    "(?: from the route| please)?$")
private val RX_REMOVE_STOP_HI = Regex("^(?:agla |next |pichla |last |yeh |woh )?stop " +
    "(?:hatao|hata do|cancel karo|cancel kar do|skip karo|skip kar do|nikalo|nikal do)$")
private val RX_LAST_STOP = Regex("\\b(?:last|pichla)\\b")
private val RX_STOP_ON_THE_WAY = Regex("^(?:a |an |koi |ek )?(.+?) $ON_THE_WAY(?: dhundo| dhoondo| chahiye| bhi)?$")
private val RX_ON_THE_WAY = Regex("^(.+?) $ON_THE_WAY$")

/** "Radio chalao", "FM lagao": the radio, not a song called "radio". */
private val RX_RADIO_ON = Regex(
    "^(?:radio|fm)(?: ko| pe kuch| pe| par kuch| par)? (?:chalao|chala do|lagao|laga do|bajao|baja do|sunao|on karo|on kar do" +
        "|chalu karo|chalu kar do)$|^play (?:the )?(?:radio|fm)$",
)
/** "Reset trip", "trip reset karo": the trip meter back to zero (she asks first). */
private val RX_RESET_TRIP = Regex("^(?:reset|clear|zero)(?: the| my)? trip(?: meter| a| counter| distance)?$|^trip (?:reset|zero) (?:karo|kar do)$")
/** "Back to home", "home screen", "settings menu": a screen named on its own. */
private val RX_SCREEN_ALONE = Regex("^(?:(?:go )?back to |the )?(.+?)(?: screen| menu| page| please)?$")
private val SCREEN_FORMS by lazy { listOf(RX_OPEN, RX_OPEN_HI, RX_OPEN_VERB_FIRST, RX_SCREEN_ALONE) }

private val NEXT = setOf("next", "next song", "next track", "skip", "skip song", "skip this", "skip this song", "agla", "agla gaana", "agla gana",
    "gaana badlo", "gana badlo", "song badlo", "change the song", "change song", "अगला गाना", "गाना बदलो",
    // "play the next song" was PlayMusic("the next"): a search for a song called "the next".
    "play next", "play next song", "play the next song", "skip to next song", "skip to the next song", "go to next song", "go to the next song",
    "agla gaana lagao", "agla gaana chalao",
    "agla gaana bajao",
    // no song is named in these either: they were searched for as titles
    "play another song", "play another one", "play something else", "play something different", "play a different song", "play the next one")
private val PREV = setOf("previous", "previous song", "previous track", "go back a song", "last song", "pichla", "pichla gaana", "pichhla gaana",
    "pichla gana", "पिछला गाना", "play previous", "play last song", "play previous song", "play the previous song", "play the last song", "pichla gaana lagao",
    "pichla gaana chalao")
private val PAUSE = setOf("pause", "pause music", "pause the music", "pause song", "pause the song", "stop music", "stop the music", "stop the song",
    "stop song", "gaana roko", "gaana rok do", "gana roko", "music roko", "gaana band karo", "music band karo", "gaana band", "music band",
    "gaana band kar do", "gana band karo", "gana band kar do", "music band kar do", "gaane band karo", "gaane band kar do", "turn off the music",
    "turn the music off", "turn off music", "switch off the music", "switch the music off", "music off", "stop playing", "close the music",
    "गाना रोको", "गाना बंद करो", "गाना बंद कर दो")
private val PLAY = setOf("play", "resume", "play music", "resume music", "resume the music", "resume the song", "continue", "gaana chalao", "gana chalao",
    "music chalao", "gaana lagao", "music lagao", "gaana bajao", "play some music", "गाना चलाओ",
    "start the music", "start music", "start playing music", "start playing the music", "start playing", "music start karo", "music start kar do",
    "play the music", "turn on the music", "turn the music on", "turn on music", "switch on the music", "switch the music on", "music on",
    "music on karo", "music chalu karo", "music chalu kar do", "gaana chalu karo", "gaana start karo",
    // qa-drive round 2, item 23: "something" is any music, as "play some music" is (resume, else her usual)
    "play something", "play anything", "play a song", "play some songs", "kuch gaana bajao", "kuch gaana lagao", "kuch gaana chalao",
    "koi gaana bajao", "koi gaana lagao", "koi gaana chalao", "kuch music lagao", "kuch music chalao", "kuch bajao", "कुछ गाना बजाओ")


/** Opening an app by its name alone: "YouTube chalao" is the app, "YouTube pe Arijit chalao" a video. */
private const val OPEN_HI = "(?:kholo|khol do|dikhao|kholiye|chalao|chala do|lagao|laga do|chalu karo|chalu kar do|" +
    "(?:open|on|start) (?:karo|kar do)|खोलो|चलाओ|लगाओ)"
private val RX_SHOW_YTM = Regex("^(?:open|show|show me|launch|go to|switch to) (?:the )?(?:youtube music|yt music)(?: app)?$")
private val RX_SHOW_YTM_HI = Regex("^(?:youtube music|yt music)(?: app)? $OPEN_HI$")
private val RX_SHOW_YT = Regex("^(?:open|show|launch|go to|switch to) (?:the )?youtube(?: app)?$")
private val RX_SHOW_YT_HI = Regex("^youtube(?: app)? $OPEN_HI$")
/** "play X on YouTube", "search YouTube for X", "YouTube pe X lagao", "X YouTube pe lagao": tried in this order. */
private val RX_YT = listOf(
    Regex("^(?:play|search|search for|find|show me|show|watch|put on|open) (.+?) on youtube$"),
    Regex("^(?:search youtube for|search on youtube for|youtube search|look up on youtube) (.+)$"),
    Regex("^youtube (?:pe|par|par se|mein|पर|पे) (.+?)(?: lagao| chalao| dikhao| search karo| dhundo| bajao| लगाओ| चलाओ| दिखाओ)$"),
    Regex("^(.+?) youtube (?:pe|par|mein|पर|पे) (?:lagao|chalao|dikhao|search karo|dhundo|bajao|लगाओ|चलाओ|दिखाओ)$"),
)

private val RX_CALL = Regex("^(?:call|phone|dial|ring|give a call to|make a call to) (.+?)(?: now| on (?:his|her|their) (?:mobile|phone))?$")
private val RX_CALL_HI = Regex("^(.+?) (?:ko )?(?:call|phone|fone|कॉल|फोन) (?:karo|kar do|lagao|laga do|kijiye|karna hai|karo na|करो|कर दो|लगाओ)$")
private val NOBODY = setOf("someone", "somebody", "anyone", "kisi", "kisi ko", "me", "mujhe", "him", "her", "them", "back", "it", "us")

private val RX_PLAY = Regex("^play (?:the song |the album |songs by |music by |some )?(.+?)(?: on (?:youtube music|yt music|youtube))?(?: songs| song)?$")
private val RX_PLAY_BY_HI = Regex("^(.+?) (?:ka|ki|ke|का|की|के) (?:koi |kuch |ek )?(?:gaana|gana|gaane|gane|song|songs|music|गाना|गाने) " +
    "(?:lagao|chalao|bajao|sunao|play karo|laga do|chala do|baja do|suna do|लगाओ|चलाओ|बजाओ|सुनाओ)$")
private val RX_PLAY_HI = Regex("^(.+?) (?:lagao|bajao|chalao|sunao|play karo|laga do|baja do|chala do|suna do|लगाओ|बजाओ|चलाओ|सुनाओ)$")

// longer verbs first: with "show" tried before "show me", "show me the dashboard" left "me the dashboard" as the screen name
private val RX_OPEN = Regex("^(?:open up|open|show me|show|go to|go|switch to|take me to|take me|launch) (?:the |my )?(.+?)(?: screen| page| app| menu)?$")
private val RX_OPEN_HI = Regex("^(.+?)(?: screen| page)? (?:kholo|khol do|dikhao|dikha do|pe jao|par jao|pe chalo|kholiye|खोलो|दिखाओ)$")
private val RX_OPEN_VERB_FIRST = Regex("^(?:kholo|khol do|dikhao|dikha do|kholiye|खोलो|दिखाओ) (?:the |my |mera |meri )?(.+?)(?: screen| page| app)?$")
private val HOME_PHRASES = setOf("take me home", "take me back home", "drive home", "drive me home", "let s go home", "lets go home", "let s head home",
    "head home", "navigate me home", "directions home", "directions to home", "route home", "take me to my home", "ghar le chalo",
    "ghar chalo", "mujhe ghar le chalo", "ghar jana hai", "ghar jaana hai", "घर ले चलो", "घर चलो")

private val RX_NEARBY_HI = Regex("^(?<near>paas mein |paas me |aas paas |aaspaas |nearest |sabse paas (?:ka |ki |wala |wali )?)?" +
    "(?:koi |ek )?(?<what>.+?) " +
    "(?<verb>dhundo|dhoondo|dhoondho|dhund do|ढूंढो|kahan hai|kaha hai|कहाँ है|chahiye|चाहिए)$")
/** A Hindi verb or question left on a place after "nearest": "nearest hospital le chalo", "nearest petrol pump kahan hai". */
private const val NEARBY_TO = "(?: (?:pe|par|tak|ko))? (?:le chalo|chalo|chalna hai|jaana hai|jana hai)| ka (?:rasta|raasta)(?: dikhao| dikha do| batao)?"
private val NEARBY_VERB = Regex("(?:$NEARBY_TO| kahan hai| kaha hai| kahan pe hai| kidhar hai| dhundo| dhoondo| dhoondho| dhund do| chahiye| dikhao| batao)$")
private val NEARBY_ASKED = Regex("^(?:is|are) there (?!(?:any )?(?:traffic|jam))(?:a |an |any |some )?")
/** "Sabse paas ka hospital le chalo": the nearest one, not a place of that name. */
private val NEARBY_GO = Regex("^(?:paas ka |paas ki |paas wala |paas wale |sabse paas (?:ka |ke |ki |wala |wale |wali )?)(?:koi |ek )?(.+?)(?:$NEARBY_TO)$")
/** A word that says "near the car": with one, a screen's name ("parking") is a place to find. */
private val RX_NEAR_WORD = Regex("\\b(?:nearby|near me|near here|near by|nearest|closest|around here|close by|paas|aas paas|aaspaas)\\b")
private val RX_CLAUSE_JOIN = Regex(" (?:and|aur|then|phir) ")
/** Around a song or mood in "kuch romantic sa bajao", "kuch Arijit ka bajao": filler, not part of what to search for. */
private val SONG_LEAD = setOf("kuch", "koi")
private val SONG_TAIL = setOf("sa", "si", "se", "ka", "ki", "ke", "kuch")
private val SEARCH_VERBS = setOf("dhundo", "dhoondo", "dhoondho", "dhund do", "ढूंढो")
private const val NEAR_ARTICLE = "(?:a |an |the |me a |me an |me the |some |koi |ek )?"
private const val NEAR_HERE = "(?: near me| nearby| near here| around here| close by| around| near by| paas mein| paas me| aas paas| aaspaas)?"
private const val NEAR_VERB = "(?:find|search for|look for|search|locate|show me|show|where is|where s|wheres|i need)"
/** "find the nearest X", "find X", "nearest X", "X near me": tried in this order, then the Hinglish forms. */
private val RX_NEARBY = listOf(
    Regex("^$NEAR_VERB $NEAR_ARTICLE(?:nearest |closest |nearby |near by )(.+?)$NEAR_HERE$"),
    Regex("^(?:find|search for|look for|locate|i need) $NEAR_ARTICLE(.+?)$NEAR_HERE$"),
    Regex("^(?:the )?(?:nearest|closest) (.+?)$NEAR_HERE$"),
    Regex("^$NEAR_ARTICLE(.+?) (?:near me|nearby|near here|around here|close by)$"),
)

// "set destination Indiranagar": speech recognition often drops the "to", so it is optional after destination / location / navigation.
private val RX_NAVIGATE = Regex("^(?:(?:set|change|update) (?:the |my |a |our |new |a new )?(?:destination|location|navigation|route)(?: to| as| for)?|" +
    "navigate (?:me )?to|navigate|take me to|directions to|get directions to|drive to|go to|navigation to|route to|" +
    "start (?:the )?navigation (?:to|for)|start navigating to|let s go to|lets go to|destination to) (.+)$")
private val RX_SET_DESTINATION = Regex("^(?:set|change|update) ")
private val LATER = setOf("tomorrow", "kal", "tonight", "later", "parso", "someday", "baad")
/** A destination asked for with no place: "set the destination", "change destination", "start navigation", "destination set karo". */
private val RX_ASK_DESTINATION = Regex("^(?:(?:set|change|update|enter|choose|pick|add) (?:the |my |a |our |new |a new )?(?:destination|location)|" +
    "(?:set|start) (?:the |a )?(?:navigation|route)|navigate|navigation|start navigating|where to|take me somewhere|" +
    "(?:destination|मंज़िल|manzil) (?:set karo|set kar do|batati hoon|सेट करो)|kahan chalna hai|kahin chalo)$")
private val RX_NAVIGATE_HI = Regex("^(?:mujhe |humein |hume |मुझे )?(?:gaadi |gadi |car )?(.+?) (?:tak |ko |को |तक )?(?:chalo|chaliye|chalte hain|le chalo|" +
    "le chalo na|jaana hai|jana hai|jaana he|ka rasta dikhao|ka raasta dikhao|ka rasta|ka raasta|navigate karo|ki taraf chalo|चलो|ले चलो|जाना है|" +
    "pahunchna hai|pahuchna hai|pohochna hai|jaana hai rasta dikhao|jana hai rasta dikhao|jaana hai route dikhao|ka rasta laga do|" +
    "ka raasta laga do|ka route laga do|ki taraf le lo|ki taraf le chalo|ki taraf le jao|ki taraf chalao|tak le lo|tak le jao)$")
private val RX_DESTINATION = Regex("^(?:destination|मंज़िल) (.+?)(?: set karo| set kar do| rakho| सेट करो)?$")

/** Parts of the car people switch on with "chalao" or "chala do", which would otherwise read as a song to play. */
private val CAR_PARTS = setOf(
    "ac", "a c", "aircon", "aircondition", "fan", "blower", "heater", "wiper", "wipers", "window", "windows", "sheesha", "light", "lights",
    "headlight", "headlights", "sunroof", "horn", "engine", "defogger", "demister", "seat",
)

/**
 * Things Meg tells rather than plays: "ek joke sunao", "koi kahani sunao", "kuch funny sunao". "Sunao" is both "play" and "tell",
 * so the words around it decide: a joke, a story, a poem or "something funny" goes to the chat model; a song, an artist or a
 * mood ("kuch romantic sunao") plays. A song with such a word in a longer name ("Story of My Life") still plays.
 */
internal object TalkPhrases {
    /** At most this many words besides filler for "a joke about traffic" to be a joke and not a song's name. */
    private const val MAX_TALK_WORDS = 2

    fun isTalk(q: String): Boolean {
        val words = q.split(' ')
        val content = words.filter { it !in FILLER && it !in ADJ }
        if (content.isEmpty()) return words.any { it in ADJ }
        return content.any { it in NOUNS } && (content.size <= MAX_TALK_WORDS || words.any { it in ABOUT })
    }

    private val NOUNS = setOf(
        "joke", "jokes", "chutkula", "chutkule", "chutkala", "kahani", "kahaani", "kahaniyan", "story", "stories", "shayari", "shayri",
        "poem", "poems", "poetry", "kavita", "baat", "baatein", "baaten", "kissa", "kisse", "news", "khabar", "khabrein", "samachar",
        "paheli", "riddle", "riddles", "fact", "facts", "जोक", "चुटकुला", "चुटकुले", "कहानी", "शायरी", "कविता", "बात", "ख़बर", "खबर",
        "समाचार", "किस्सा", "पहेली",
    )
    /** "Kuch funny sunao", "kuch acha sunao": a kind of talk with no noun at all. */
    private val ADJ = setOf(
        "funny", "acha", "accha", "achha", "acchha", "achchha", "achhi", "acchi", "achi", "interesting", "mazedaar", "mazedar", "majedar",
        "majedaar", "hasane", "मज़ेदार", "मजेदार", "अच्छा", "अच्छी",
    )
    private val FILLER = setOf(
        "ek", "koi", "kuch", "aur", "sa", "si", "se", "ka", "ki", "ke", "ko", "aaj", "abhi", "mujhe", "hume", "humein", "hamein", "mere",
        "liye", "wala", "wali", "wale", "a", "an", "the", "some", "me", "us", "one", "another", "dusra", "doosra", "dusri", "doosri",
        "chhota", "chhoti", "short", "little", "एक", "कोई", "कुछ", "और",
    )
    /** "traffic pe koi joke", "a joke about Bangalore": a topic, so the noun is what is asked for even with more words. */
    private val ABOUT = setOf("pe", "par", "about", "baare", "पर", "बारे")
}
