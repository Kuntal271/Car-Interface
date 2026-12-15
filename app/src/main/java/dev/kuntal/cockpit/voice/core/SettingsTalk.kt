package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex

/**
 * Settings and apps by voice (docs/teams/settings-daily.md): a page of Settings ("change the theme", "wake phrases"), a theme by
 * name ("switch to Midnight theme"), and any installed app ("open WhatsApp", "Spotify kholo"). These used to reach the chat model,
 * which could answer "Switched to the dark theme!" with nothing changed, or ("go to WhatsApp") became a route in Maps.
 */
object SettingsPhrases {
    /** Settings pages by what people call them; the key is the page Settings opens on (CockpitApp maps it). */
    private val PAGES: Map<String, List<String>> = linkedMapOf(
        "display" to listOf("display", "display settings", "theme", "themes", "theme settings", "screen settings", "colours", "colors",
            "change the theme", "change theme", "change the colours", "change the colors", "night colours", "night colors", "clock format"),
        "wake" to listOf("wake phrases", "wake phrase", "wake words", "wake word", "wake word settings", "wake phrase settings",
            "change the wake word", "change the wake phrase", "change wake word"),
        "meg" to listOf("meg settings", "your settings", "voice settings", "change your voice", "change meg s voice", "change the voice",
            "meg s voice", "chat settings", "assistant settings"),
        "connections" to listOf("connections", "connection settings", "bluetooth settings", "obd settings", "adapter settings", "obd adapter"),
        "vehicle" to listOf("units", "change units", "change the units", "vehicle settings", "gauge settings", "redline"),
        "home" to listOf("home settings", "edit home", "edit the home screen", "change the home screen"),
        "about" to listOf("about settings", "app version"),
    )

    private val RX_PAGE = Regex("^(?:open|show|show me|go to|take me to|switch to|launch)? ?(?:the |my )?(.+?)(?: page| screen)?$")
    private val RX_PAGE_HI = Regex("^(.+?)(?: page)? (?:kholo|khol do|dikhao|dikha do|badlo|badal do|change karo)$")
    private val RX_THEME = listOf(
        Regex("^(?:switch|change|go|set) (?:the )?theme to (.+)$"),
        Regex("^(?:switch to|use|change to|set|apply|put on|go to) (?:the )?(.+?) theme$"),
        Regex("^(.+?) theme(?: lagao| laga do| karo| kar do| on)?$"),
    )
    /** Words that name no theme ("change the theme" is the page, "a new theme" nothing in particular). */
    private val NOT_A_THEME = setOf("the", "a", "new", "different", "another", "my", "this", "that", "dark", "light", "night")

    /** A page first: "change the theme" is the Display page, not a theme called "change the". */
    fun parse(s: String): MegCommand? {
        val said = RX_PAGE_HI.matchEntire(s)?.groupValues?.get(1) ?: RX_PAGE.matchEntire(s)?.groupValues?.get(1)
        val page = said?.let { page(it) ?: page(it.removeSuffix(" settings")) }
        return page?.let { MegCommand.OpenSettings(it) } ?: theme(s)
    }

    /** The page key for [spoken], or null. "settings" alone is the Settings screen, not a page: Screens has it. */
    fun page(spoken: String): String? = PAGES.entries.firstOrNull { (_, words) -> spoken in words }?.key

    private fun theme(s: String): MegCommand? {
        val name = RX_THEME.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) }?.trim() ?: return null
        val words = name.split(' ')
        val noName = name.isEmpty() || name in NOT_A_THEME
        return if (noName || words.size > MAX_THEME_WORDS || words.first() in VERBS) null else MegCommand.SetTheme(name)
    }

    private const val MAX_THEME_WORDS = 3
    private val VERBS = setOf("change", "open", "show", "switch", "set", "use", "pick", "choose", "select", "apply")
}

/** "open WhatsApp", "launch Spotify", "WhatsApp kholo": an installed app that is not one of the cockpit's own screens. */
object AppPhrases {
    private val RX_OPEN_APP = Regex("^(?:open|launch|open up) (?:the |my )?(.+?)(?: app)?$")
    // not "chalao": "Arijit ke gaane chalao" is a song
    private val RX_OPEN_APP_HI = Regex("^(.+?)(?: app)? (?:kholo|khol do|kholiye|खोलो)$")
    /** "go to X" / "switch to X": the app when one is called exactly X, else the place (or whatever else the sentence meant). */
    private val RX_GO_APP = Regex("^(?:go to|switch to) (?:the )?(.+?)(?: app)?$")

    /** [later]: what the rest of the grammar makes of the sentence (a place, a nearby search); it wins over an "open X" guess. */
    fun parse(s: String, later: MegCommand?): MegCommand? {
        RX_GO_APP.matchEntire(s)?.let { m -> return app(m.groupValues[1])?.let { MegCommand.OpenApp(it, later, exact = true) } ?: later }
        if (later != null) return later
        val name = RX_OPEN_APP.matchEntire(s)?.groupValues?.get(1) ?: RX_OPEN_APP_HI.matchEntire(s)?.groupValues?.get(1) ?: return null
        return app(name)?.let { MegCommand.OpenApp(it) }
    }

    /** A name worth looking up: not a screen, not a part of the car ("open the window" is not an app), not cut off. */
    private fun app(raw: String): String? {
        val n = raw.trim()
        val words = n.split(' ')
        val notAName = n.isEmpty() || n in NOT_APPS || words.size > MAX_APP_WORDS
        // a screen of the cockpit's own ("open settings menu" is the chat's to make sense of), a part of the car
        val other = Screens.find(n) != null || n.removePrefix("google ").split(' ').any { it in SCREEN_WORDS || it in CAR_PARTS }
        return if (notAName || other) null else n
    }

    private val NOT_APPS = setOf("it", "that", "this", "the", "a", "an")
    /** "open the door while driving", "khidki kholo": a part of the car, which she cannot move; the chat says so. */
    private val CAR_PARTS = setOf(
        "door", "doors", "window", "windows", "sunroof", "boot", "trunk", "bonnet", "hood", "lid", "tank", "glovebox", "ac", "darwaza",
        "khidki", "dikki", "gaadi", "car", "roof", "mirror", "mirrors",
    )
    private const val MAX_APP_WORDS = 4
    private val SCREEN_WORDS = Screens.SYNONYMS.values.flatten().filter { ' ' !in it }.toSet()

    /**
     * The installed app [name] means: the label that equals it, else one that starts with it or contains it (AppIndex.best), also
     * without a leading "google" ("open google maps" is the app called Maps). With [exact], only a label equal to the name: "go to
     * Starbucks" is a place even when a Starbucks app is installed, unless its name is all that was said.
     */
    fun find(apps: List<AppEntry>, name: String, exact: Boolean): AppEntry? {
        val tries = listOf(name, name.removePrefix("google ").trim()).distinct().filter { it.isNotEmpty() }
        return if (exact) tries.firstNotNullOfOrNull { t -> apps.firstOrNull { it.label.equals(t, ignoreCase = true) } }
        else tries.firstNotNullOfOrNull { AppIndex.best(apps, it) }
    }
}

class SettingsReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun openedPage(page: String) = pageName(page).let { t("Opening Settings, $it.", "Settings mein $it khol diya.") }
    fun openingApp(label: String) = t("Opening $label.", "$label khol rahi hoon.")
    fun noApp(name: String) = t("I couldn't find an app called $name on this unit.", "$name naam ka app is unit pe nahi mila.")
    fun themeSet(name: String) = t("Switched to the $name theme.", "$name theme laga diya.")
    fun noTheme(name: String, have: List<String>) = if (have.isEmpty()) t("I can't change the theme from here.", "Yahan se theme nahi badal sakti.") else
        t("There's no theme called $name. I have ${have.joinToString(" and ")}.", "$name naam ki theme nahi hai. ${have.joinToString(" aur ")} hain.")

    private fun pageName(page: String) = when (page) {
        "display" -> "Display"; "wake" -> "Wake phrases"; "meg" -> "Meg"; "connections" -> "Connections"; "vehicle" -> "Vehicle"
        "home" -> "Home"; "about" -> "About"; else -> page.replaceFirstChar { it.uppercase() }
    }
}

/** What the planner does with the three commands above. */
internal object SettingsPlan {
    fun plan(cmd: MegCommand, ctx: PlanContext): Outcome? {
        val r = SettingsReplies(ctx.lang)
        return when (cmd) {
            is MegCommand.OpenSettings -> Outcome.Done(listOf(Effect.OpenScreen("settings/${cmd.page}")), r.openedPage(cmd.page))
            // The cockpit applies the theme and says what happened (or which themes there are): nothing is claimed in advance.
            is MegCommand.SetTheme -> Outcome.Done(listOf(Effect.SetTheme(cmd.name)), "")
            is MegCommand.OpenApp -> {
                val found = AppPhrases.find(ctx.apps(), cmd.name, exact = cmd.exact)
                when {
                    found != null -> Outcome.Done(listOf(Effect.OpenApp(found.pkg, found.label)), r.openingApp(found.label))
                    cmd.otherwise != null -> Planner.plan(cmd.otherwise, ctx)
                    // not an app on the unit: the chat may still make sense of it (its claims are checked); without it, the plain line
                    else -> Outcome.Pass(r.noApp(Planner.titleCase(cmd.name)))
                }
            }
            else -> null
        }
    }
}
