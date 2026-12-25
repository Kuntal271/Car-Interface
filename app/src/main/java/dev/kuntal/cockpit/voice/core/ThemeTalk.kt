package dev.kuntal.cockpit.voice.core

/*
 * The themes by voice (night M14, M24, M26, M33): one by its name, said as people and recognisers write it ("starlight", "neonrain",
 * "ukiyo e"), the next, the last or any one, which one is on, and a picture looked for to make one of your own. Pure: the names come
 * from the cockpit when a theme is applied, so a new theme is found by its name with nothing added here.
 */

enum class ThemeStep { Next, Previous, Surprise, Which }

/** "Next theme", "pichla theme", "surprise me with a theme", "which theme is this". */
data class StepTheme(val step: ThemeStep) : MegCommand

/** "Find me a mountains wallpaper": a picture search for [query] in the browser; the driver shares one to Cockpit from there. */
data class FindPicture(val query: String) : MegCommand

/** What the cockpit does for [StepTheme]: only it knows which theme is on. */
data class ThemeStepEffect(val step: ThemeStep) : Effect

/** A picture search ([url]) in the browser. */
data class PictureSearch(val url: String) : Effect

/** What else a theme is called, by its name on the Themes page. A name with no row here is still found by itself. */
object ThemeNames {
    private val ALIASES: Map<String, List<String>> = mapOf(
        "Night Post" to listOf("night mail", "post office"),
        "Highway" to listOf("truck", "lorry", "truck art"),
        "Ukiyo" to listOf("ukiyo e", "yukiyo", "woodblock", "you key oh", "you kiyo", "ukio", "yukio", "u kiyo"),
        "Neon Rain" to listOf("neon", "neon rein", "neon train"),
        "Arcana" to listOf("arkana", "library"),
        "Shan Shui" to listOf("shanshui", "shan shuey", "shan shway"),
        "Natsu" to listOf("natsoo", "natasu"),
        "Starlite" to listOf("starlight", "star light", "star lite"),
        "Four Colour" to listOf("4 colour", "for colour", "comic"),
        "Timberline" to listOf("timber line", "timber"),
        "Jantar" to listOf("jantar mantar", "stars", "jantr"),
        "Konkan" to listOf("beach", "kokan"),
        "Daylight" to listOf("day light"),
        "OLED black" to listOf("oled", "black", "o led", "o l e d"),
        "Sun Crest" to listOf("sun crust", "sunkrest", "samurai"),
        "Dragon Tide" to listOf("dragon tied", "dragon tight"),
        "Iron Knight" to listOf("iron night", "iron nite", "aayan knight", "iron man"),
        "Cosmic Cliffs" to listOf("cosmic cliff", "cosmic clips", "cosmic lift"),
        "Tiger Mountain" to listOf("tiger maintain", "tiger mount"),
        "Lava Night" to listOf("lava knight", "larva night", "lava nite"),
        "Pearl Dragon" to listOf("purl dragon", "perl dragon", "pal dragon"),
        "Wheat Storm" to listOf("wheatstorm", "wheat strom", "heat storm", "sweet storm"),
        "Red Dragon" to listOf("read dragon", "laal dragon", "lal dragon"),
        "Wild Stallion" to listOf("wild stallions", "wild stalin", "wild italian"),
        "Ghost Sea" to listOf("ghost see", "ghost c", "goes to sea"),
        "Fire Watch" to listOf("firewatch", "fire what", "fire watches"),
        "Hedgerow" to listOf("hedge row", "hedge roe", "head row", "edge row"),
        "Vitrail" to listOf("vitral", "vitriol", "vitrol", "vitrial", "we trail", "vee trail", "stained glass"),
        "My picture" to listOf("my photo", "my own picture", "meri photo", "meri picture", "apni photo"),
    )

    /** Names that are also songs, films or cars people ask for: "Highway lagao" may be the film's songs, "night post lagao" cannot. */
    private val PLAIN = setOf("dial", "highway", "monsoon", "ford", "midnight", "daylight", "aurora", "graphite", "arcana", "natsu", "my picture")

    fun aliases(name: String): List<String> = ALIASES[name].orEmpty()

    /** Whether [said] is a theme's name and nothing else, so it needs no word "theme" beside it. */
    fun unmistakable(said: String): Boolean = ThemeMatch.key(said) in SURE

    private val SURE: Set<String> = ALIASES.keys.filter { it.lowercase() !in PLAIN }
        .flatMap { name -> listOf(name) + ALIASES.getValue(name).filter { ' ' in it && it != "post office" } }.map { ThemeMatch.key(it) }.toSet() + "starlight"
}

/** Which theme a spoken name means, among [names] as the cockpit has them. */
object ThemeMatch {
    /** Letters and digits only, one spelling of colour: "Four-Color", "four colour" and "fourcolour" are the same. */
    fun key(s: String): String = s.lowercase().filter(Char::isLetterOrDigit).replace("color", "colour")

    /** The whole name, else a name people use for it, else the only one it begins or is a word of, or misses by a letter or two. */
    fun find(said: String, names: List<String>): String? {
        val q = key(said)
        if (q.isEmpty()) return null
        return exact(said, names)
            // "dragon" begins one name and is a word of two more: no guess
            ?: names.filter { n -> q.length >= MIN_START && key(n).startsWith(q) || n.lowercase().split(' ').any { key(it) == q } }.singleOrNull()
            ?: names.filter { near(q, key(it)) }.singleOrNull()
    }

    /** The whole name or one people use for it, never a guess. */
    fun exact(said: String, names: List<String>): String? {
        val q = key(said).ifEmpty { return null }
        return names.firstOrNull { key(it) == q } ?: names.firstOrNull { n -> ThemeNames.aliases(n).any { key(it) == q } }
    }

    /** At most three names that sound like [said] or share a word with it, the closest first; empty when none does. */
    fun close(said: String, names: List<String>): List<String> {
        val q = key(said)
        val words = said.lowercase().split(' ').filter { it.length >= MIN_START }.toSet()
        return names.map { n -> n to if (n.lowercase().split(' ').any { it in words }) 1 else distance(q, key(n)) }
            .filter { (n, d) -> d * CLOSE_SHARE <= maxOf(q.length, key(n).length) }.sortedBy { it.second }.take(MAX_CLOSE).map { it.first }
    }

    /** The theme [step] leads to from [now]; null when there is none. "My picture" is the driver's to choose, never a surprise. */
    fun step(step: ThemeStep, now: String?, names: List<String>, seed: Int): String? {
        if (names.isEmpty()) return null
        val at = names.indexOf(now)
        return when (step) {
            ThemeStep.Next -> names[(at + 1) % names.size]
            ThemeStep.Previous -> names[(if (at < 0) names.lastIndex else at - 1 + names.size) % names.size]
            ThemeStep.Surprise -> (names - setOfNotNull(now, OWN)).let { if (it.isEmpty()) null else it[Math.floorMod(seed, it.size)] }
            ThemeStep.Which -> now
        }
    }

    private fun near(q: String, name: String): Boolean {
        val shorter = minOf(q.length, name.length)
        return shorter >= MIN_NEAR && distance(q, name) <= if (shorter >= LONG_NAME) 2 else 1
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1).also { it[0] = i + 1 }
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    private const val OWN = "My picture"
    private const val MIN_START = 3
    private const val MIN_NEAR = 5
    private const val LONG_NAME = 7
    private const val MAX_CLOSE = 3
    /** Close: at least two letters in three are right. */
    private const val CLOSE_SHARE = 3
}

object ThemePhrases {
    private const val GO = "(?:(?:go to|switch to|show|show me|use|put on|try|change to|set|give me|apply) )?(?:the |a |an )?"
    private const val DO = "(?: lagao| laga do| laga de| karo| kar do| dikhao| dikha do| pe jao| please)?"
    private const val THEME = "(?:theme|look)"
    private val NEXT = Regex("^$GO(?:next|another|different|agla|agli|doosra|doosri|dusra|dusri) $THEME$DO$")
    private val PREVIOUS = Regex("^$GO(?:previous|last|pichla|pichli) $THEME$DO$|^(?:go )?back to the (?:last|previous) $THEME$")
    private val SURPRISE = Regex("^$GO(?:random|any|surprise|koi bhi|koi si bhi|koi aur) $THEME$DO$|^surprise me with (?:a |a new |another |any )?$THEME$")
    private val WHICH = Regex("^(?:what s|what is|which is) (?:the |this |my )?(?:current )?$THEME(?: now| called)?$|" +
        "^(?:which|what) $THEME is (?:this|on|it)(?: now)?$|" +
        "^(?:ye |yeh )?(?:kaunsi|kaun si|kaunsa|kaun sa) $THEME (?:hai|lagi hai|laga hai|chal rahi hai)$|^$THEME kaunsi hai$")
    private val LIST = Regex("^(?:what|which) themes (?:do you have|are there|have you got|can i (?:have|use|pick))$|" +
        "^(?:list|show|show me) (?:me )?(?:all )?(?:the )?themes$|" +
        "^(?:kaunsi|kaun kaun si|kaun si|kitni) themes? hain$|^themes (?:batao|dikhao)$|" +
        "^(?:switch to |use |put on |change to )?(?:the |a )?(?:dark|light) theme$DO$")

    /** "Change the look to Starlite", "Starlite look": any name after "look to", and only a theme's own name before a bare "look". */
    private val LOOK_TO = Regex("^(?:switch|change|set) (?:the |my )?look to (.+)$")
    private val NAMED = Regex("^(?:switch to|change to|open|put on|use) (.+?)(?: look)?$|^(.+?) (?:look|lagao|laga do|kar do|pe jao)$")

    private const val PICTURE = "(?:wallpapers?|background pictures?|background photos?)"
    private const val ANY = "(?:pictures?|photos?|images?)"
    private const val FOR_IT = "for (?:my |the )?(?:theme|home screen|home|background|wallpaper|cockpit)"
    private const val FIND = "(?:(?:find|search for|search|look for|get|show)(?: me)? (?:a |an |some |the )?)"
    private val PICTURES = listOf(
        Regex("^$FIND(.+?) $PICTURE(?: $FOR_IT)?$"), Regex("^$FIND$PICTURE (?:of|with) (?:a |an |the )?(.+?)(?: $FOR_IT)?$"),
        Regex("^$FIND(.+?) $ANY $FOR_IT$"), Regex("^$FIND$ANY (?:of|with) (?:a |an |the )?(.+?) $FOR_IT$"),
        Regex("^(.+?) (?:ka |ki |ke |wala |wali )?$PICTURE (?:dhundo|dhoondo|dhundho|dhoondho|dhund do|dikhao|chahiye)$"),
        Regex("^(?:meri |mere )?theme ke liye (.+?) (?:ka |ki |ke )?(?:$PICTURE|$ANY) (?:dhundo|dhoondo|dhundho|dhoondho|dhund do|dikhao|chahiye)$"),
    )
    /** A picture asked for with nothing said about what is on it: Your pictures, where one is chosen. */
    private val NO_SUBJECT = setOf("a", "an", "the", "new", "some", "nice", "good", "koi", "ek", "naya", "nayi", "accha", "achha", "acha")

    fun parse(s: String): MegCommand? = picture(s) ?: step(s)?.let { StepTheme(it) } ?: when {
        LIST.matches(s) -> MegCommand.OpenSettings("themes")
        else -> (LOOK_TO.matchEntire(s)?.groupValues?.get(1) ?: bareName(s))?.let { MegCommand.SetTheme(it) }
    }

    private fun bareName(s: String): String? =
        NAMED.matchEntire(s)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.takeIf(ThemeNames::unmistakable)

    private fun step(s: String): ThemeStep? = when {
        NEXT.matches(s) -> ThemeStep.Next
        PREVIOUS.matches(s) -> ThemeStep.Previous
        SURPRISE.matches(s) -> ThemeStep.Surprise
        WHICH.matches(s) -> ThemeStep.Which
        else -> null
    }

    private fun picture(s: String): MegCommand? {
        val q = PICTURES.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) }?.trim() ?: return null
        return if (q.split(' ').all { it in NO_SUBJECT }) MegCommand.OpenSettings("pictures") else FindPicture(q)
    }
}

/** What she says about themes, in the turn's language. */
class ThemeReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun which(name: String) = t("This is the $name theme.", "Yeh $name theme hai.")
    fun closed() = t("The theme changes once Cockpit is open; open it and ask again.", "Cockpit khulne pe theme badlegi; kholke phir boliye.")

    /** No such theme: at most three that sound like it, and the way to the rest, never the whole list read out. */
    fun miss(said: String, close: List<String>) = if (close.isEmpty()) {
        t("There's no theme called $said. Say next theme, or see them all in Settings, Themes.",
            "$said naam ki theme nahi hai. Next theme boliye, ya Settings mein Themes dekhiye.")
    } else {
        t("There's no theme called $said. Did you mean ${either(close, "or")}?", "$said naam ki theme nahi hai. ${either(close, "ya")} chahiye thi?")
    }

    fun pictures(query: String) = t("Looking for $query pictures. Pick one, then tap Share and Cockpit.",
        "$query ki pictures dhoond rahi hoon. Ek chuniye, phir Share aur Cockpit dabaiye.")

    private fun either(n: List<String>, or: String) = if (n.size == 1) n[0] else n.dropLast(1).joinToString(", ") + " $or " + n.last()
}

internal object ThemePlan {
    /** Null when [cmd] is not about themes. */
    fun plan(cmd: MegCommand, ctx: PlanContext): Outcome? = when (cmd) {
        // The cockpit applies the theme and says which one it now is: nothing is claimed in advance.
        is StepTheme -> Outcome.Done(listOf(ThemeStepEffect(cmd.step)), "")
        is FindPicture -> Outcome.Done(listOf(PictureSearch(TaskSpecs.pictureSearch(cmd.query))), ThemeReplies(ctx.lang).pictures(cmd.query))
        else -> null
    }
}
