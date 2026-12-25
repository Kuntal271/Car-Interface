package dev.kuntal.cockpit.voice.core

/**
 * "Close YouTube", "close this app", "YouTube band karo", "close everything", "go back": out of the driver's way. One word says to close,
 * and what is left once the small words are gone says what: this, everything, a part of the cockpit, or an app's name.
 */
object ClosePhrases {
    private val CLOSE = WordRule.words("close exit quit shut kill hide minimise minimize dismiss leave end band bandh hatao hata uda bas finished")
    /** Said of lights, a fan or a setting as well as of an app: only an app of that very name. */
    private val MAYBE = WordRule.words("off stop")
    /** "Get out of YouTube", "is app se bahar aao". */
    private val OUT = WordRule.words("bahar out rid")
    private val BESIDE = WordRule.words(
        "the my down up of from se ko get aao niklo nikalo nikal jao come rid out turn switch please karo kar kardo do de dena dijiye kijiye karna " +
            "app application window thing now abhi thoda just anymore zara yaar na ab i m am with could can s",
    )

    private val BACK: List<WordRule<Unit>> = listOf(
        WordRule(Unit, "back peeche piche wapas vapas wapis",
            also = "take one step screen page button press hit chalo le ek get me where i was baar pe pichli wali " +
            "jahan the tha wahin jao undo that"),
        WordRule(Unit, "previous last pichli pichla pichle pehle pehli", "screen page", also = "return show dikhao one kholo khol open lao wali wala"),
        WordRule(Unit, "return", also = "go screen"),
    )

    private val THIS = WordRule.words("it this that yeh ye is isko ise isse usko popup floating small mini player miniplayer picture pip video current open " +
        "front in wala wali jo khula hai screen page video one")
    private val EVERY = WordRule.words("everything all every both dono sab sabhi saare sare sari saari whatever")
    private val WITH_EVERY = EVERY + THIS + WordRule.words("apps app windows them kuch i s")
    private val WARNING = WordRule.words("warning alert notification notice message banner card")
    private val COCKPIT = WordRule.words("cockpit launcher yourself")
    private val HERSELF = WordRule.words("meg listening talking speaking bolna sunna")
    private val MUSIC = WordRule.words("music song songs gaana gana gaane gane playing playback player radio fm")
    /** Not hers to close: parts of the car, things around it, and words "close" means something else with. */
    private val CAR = WordRule.words(
        "windows door doors sunroof sunshade boot trunk bonnet hood tank lid glovebox roof mirror mirrors sheesha sheeshe khidki darwaza dikki ac heater " +
            "blower fan pankha light lights headlight headlights wiper wipers indicator indicators engine car gaadi gadi horn hazard hazards call alarm " +
            "deal eyes eye mouth sun shade",
    )
    /** Another command, another sentence, or a part of one. */
    private val OTHER = WordRule.words(
        "play navigate find search text tell remember open who what want doesn't and then aur phir or while when at because baje shop bank mall road " +
            "raasta friend me here kab hogi hoga dukaan phone to for lagao bajao sunao chalo karke chat apps aid wake kisne kiya kiye",
    )
    private const val MAX_NAME = 3

    /**
     * "WhatsApp band karo", before the messages: a sentence that starts with "WhatsApp" is otherwise a message to someone called "band".
     */
    fun whatsApp(s: String): MegCommand? = if (s.startsWith("whatsapp ")) parse(s)?.takeIf { it == MegCommand.Close(CloseWhat.App("whatsapp")) } else null

    fun parse(said: String): MegCommand? {
        // an app's name the recogniser split in two; "could you ..." is asked, not "close you"
        val glued = said.replace(SPLIT_NAMES, "$1$2").replace(COULD_YOU, "")
        val w = WordRule.of(glued) ?: return null
        if (BACK.first(w) != null) return MegCommand.Close(CloseWhat.Back)
        val sure = w.any { it in CLOSE } || (w.any { it in OUT } && w.any { it in GOING })
        // "shape off you chalao" (a recogniser's "of"): a song played, not an app closed
        if (!sure && (w.none { it in MAYBE } || PLAYED.containsMatchIn(glued))) return null
        val what = w.filter { it !in CLOSE && it !in MAYBE && it !in BESIDE && it !in OUT }
        return if (letBe(w, what)) calledOff(w)
            else if (NEAR_BY.containsMatchIn(glued)) null else target(w, what, sure)
    }

    private fun target(w: List<String>, what: List<String>, sure: Boolean): MegCommand? =
        if (what.isEmpty()) bare(w) else both(what, sure) ?: of(what, exact = !sure)

    /**
     * "Leave it", "that's it bas", "it's finished", "this is the end": things people say, and no app, screen or page in them to close.
     * The first two call her off ([LET_BE]); the others are about something else.
     */
    private fun letBe(w: List<String>, what: List<String>): Boolean =
        what.isNotEmpty() && what.all { it in POINTING } && w.none { it in APP } && w.filter { it in CLOSE }.let { c -> c.isNotEmpty() && c.all { it in SOFT } }

    private fun calledOff(w: List<String>): MegCommand? = if (w.any { it in LET_BE }) MegCommand.Cancel else null

    private val LET_BE = WordRule.words("leave bas")
    private val SOFT = LET_BE + WordRule.words("finished end")
    private val APP = WordRule.words("app application window")
    /** "It", "that", "everything", and what stands around them. */
    private val POINTING = EVERY + WordRule.words("it this that yeh ye is isko ise isse usko one open them kuch i s hai")
    /** "It's close", "that's very close", "is it close": how far a place is. */
    private val NEAR_BY = Regex("(?:^| )(?:(?:it|that|this) (?:s|is|was)|is (?:it|that|this))(?: very| so| too| quite| really| pretty)? close$")
    private val PLAYED = Regex(" (?:chalao|chala do|bajao|baja do|lagao|laga do|sunao|suna do)$")
    private val GOING = WordRule.words("get come aao niklo nikalo nikal jao")
    private val SPLIT_NAMES = Regex("\\b(whats|you|face|insta|spot|net) (app|tube|book|gram|ify|flix)\\b")
    private val COULD_YOU = Regex("^(?:could|can|would) you ")
    private val AND = WordRule.words("and aur")

    /** "YouTube aur Spotify dono band karo": two apps by name, each closed (team meg). */
    private fun both(what: List<String>, sure: Boolean): MegCommand? {
        if (!sure || what.none { it in AND }) return null
        val names = what.filter { it !in EVERY }.joinToString(" ").split(" and ", " aur ").map { it.trim() }
        return if (names.size == 2 && names.all(::appName)) MegCommand.Multi(names.map { MegCommand.Close(CloseWhat.App(it)) }) else null
    }

    /** A plain name of an app: no part of the car, no other command, no "this". */
    private fun appName(n: String): Boolean {
        val w = n.split(' ').filter { it.isNotEmpty() }
        return w.isNotEmpty() && w.none { it in OTHER || it in AND || it in CAR || it in THIS }
    }

    /** "Close the app", "app band karo", "band karo": what is in front. "Turn off" alone is not enough, and "window" may be the car's. */
    private fun bare(w: List<String>): MegCommand? = if ("app" in w || "application" in w) MegCommand.Close(CloseWhat.This) else null

    private fun of(what: List<String>, exact: Boolean): MegCommand? {
        fun all(set: Set<String>) = what.all { it in set }
        return when {
            all(HERSELF) -> MegCommand.Cancel
            all(MUSIC) -> MegCommand.Media(MediaOp.Pause)
            what.any { it in CAR } -> null
            what.any { it in EVERY } && all(WITH_EVERY) -> MegCommand.Close(CloseWhat.Everything)
            what.any { it in WARNING } && what.size <= 2 -> MegCommand.Cockpit(CockpitAct.Dismiss)
            all(COCKPIT) -> MegCommand.Close(CloseWhat.Cockpit)
            else -> named(what, exact)
        }
    }

    /** Whatever is in front, one of the cockpit's screens, or an app; "turn off" said of the first two is said of something else. */
    private fun named(what: List<String>, exact: Boolean): MegCommand? {
        val name = what.joinToString(" ")
        // "close the split screen": the screen's name without the word "screen" (qa-voice v54)
        val bare = what.filter { it != "screen" && it != "page" }.takeIf { it.isNotEmpty() && it.size < what.size }
        val screen = Screens.find(name) ?: bare?.let { Screens.find(it.joinToString(" ")) }
        val on = when {
            what.all { it in THIS } -> CloseWhat.This
            screen != null -> CloseWhat.Screen(screen)
            else -> null
        }
        return when {
            name == "apps" -> null                                        // "can you close apps?" asks what she can do
            on != null -> if (exact) null else MegCommand.Close(on)
            what.size > MAX_NAME || what.any { it in OTHER } -> null
            else -> MegCommand.Close(CloseWhat.App(name, exact))
        }
    }
}
