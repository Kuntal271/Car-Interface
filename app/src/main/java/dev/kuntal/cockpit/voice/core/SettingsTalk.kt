package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.ScreenBlocking

/**
 * Settings and apps by voice (docs/teams/settings-daily.md): a page of Settings ("change the theme", "wake phrases"), a theme by
 * name ("switch to Midnight theme"), and any installed app ("open WhatsApp", "Spotify kholo"). These used to reach the chat model,
 * which could answer "Switched to the dark theme!" with nothing changed, or ("go to WhatsApp") became a route in Maps.
 */
object SettingsPhrases {
    /** Settings pages by what people call them; the key is the page Settings opens on (CockpitApp maps it). */
    internal val PAGES: Map<String, List<String>> = linkedMapOf(
        "ready" to listOf("ready to drive", "permissions", "app permissions", "what s left to set up", "what is left to set up", "what s missing",
            "what is missing", "is everything set up", "kya set up karna baaki hai", "kya baaki hai setup mein"),
        "driving" to listOf("driving settings", "driving page", "speed reminder settings", "break reminder settings", "driving ki settings"),
        "pictures" to listOf("pictures", "my pictures", "your pictures", "photos", "my photos", "meri photos", "meri photo", "meri pictures", "meri tasveerein",
            "wallpapers", "my wallpapers", "picture settings"),
        "themes" to listOf("theme", "themes", "theme settings", "all themes", "change the theme", "change theme"),
        "display" to listOf("display", "display settings", "screen settings", "colours", "colors",
            "change the colours", "change the colors", "night colours", "night colors", "clock format"),
        "wake" to listOf("wake phrases", "wake phrase", "wake words", "wake word", "wake word settings", "wake phrase settings",
            "change the wake word", "change the wake phrase", "change wake word"),
        "meg" to listOf("meg settings", "your settings", "voice settings", "change your voice", "change meg s voice", "change the voice",
            "meg s voice", "chat settings", "assistant settings"),
        "screen" to listOf("screen control", "screen control settings", "blocked apps settings", "accessibility", "accessibility settings"),
        "connections" to listOf("connections", "connection settings", "bluetooth settings", "obd settings", "adapter settings", "obd adapter"),
        "vehicle" to listOf("units", "change units", "change the units", "vehicle settings", "gauge settings", "redline"),
        "home" to listOf("home settings", "edit home", "edit the home screen", "change the home screen"),
        "about" to listOf("about settings", "app version"),
        // team home's page
        "maps" to listOf("maps settings", "map settings", "offline maps", "offline map settings", "kept map areas", "arrival times", "drive times"),
        "notes" to listOf("meg s notes", "notes settings", "notes page", "your notes page", "meg notes", "meg s notes page"),
    )

    private val RX_PAGE = Regex("^(?:open|show|show me|go to|take me to|switch to|launch)? ?(?:the |my )?(.+?)(?: page| screen)?$")
    private val RX_PAGE_HI = Regex("^(.+?)(?: page)? (?:kholo|khol do|dikhao|dikha do|badlo|badal do|change karo)$")
    /** "use Natsu at night", "Konkan after sunset", "raat ko Konkan lagao": the look after sunset (night round S26). */
    private val RX_NIGHT_THEME = listOf(
        Regex("^(?:use|switch to|set|put on|apply) (?:the )?(.+?)(?: theme| look)? (?:at night|after sunset|after dark|for the night|for night)$"),
        Regex("^(?:at night|after sunset|after dark) (?:use|switch to|put on) (?:the )?(.+?)(?: theme| look)?$"),
        Regex("^raat (?:ko|mein|me) (?:the )?(.+?)(?: theme| look)? (?:lagao|laga do|karo|kar do|rakho|chalao)$"),
        Regex("^(?:suraj dhalne (?:ke baad|pe)) (.+?)(?: theme| look)? (?:lagao|laga do|karo|kar do|rakho)$"),
    )
    private val RX_THEME = listOf(
        Regex("^(?:switch|change|go|set) (?:the )?theme to (.+)$"),
        Regex("^(?:switch to|use|change to|set|apply|put on|go to) (?:the )?(.+?) theme$"),
        Regex("^(.+?) theme(?: lagao| laga do| karo| kar do| on)?$"),
        Regex("^(.+?) look (?:lagao|laga do|karo|kar do|on)$"),
        Regex("^theme (.+?) (?:kar do|karo|laga do|lagao|rakho)$"),                // "theme midnight kar do"          // "midnight look laga do" (qa-voice v51)
    )
    /** Words that name no theme ("change the theme" is the page, "a new theme" nothing in particular). */
    private val NOT_A_THEME = setOf("the", "a", "new", "different", "another", "my", "this", "that", "dark", "light", "night")

    /** A page first: "change the theme" is the Display page, not a theme called "change the". */
    fun parse(s: String): MegCommand? {
        (ScreenControlPhrases.parse(s) ?: ThemePhrases.parse(s))?.let { return it }
        val said = RX_PAGE_HI.matchEntire(s)?.groupValues?.get(1) ?: RX_PAGE.matchEntire(s)?.groupValues?.get(1)
        // "driving" alone names no page: it is one with the word "page" beside it
        val page = page(s) ?: said?.let { page(it) ?: page(it.removeSuffix(" settings")) ?: page("$it page").takeIf { " page" in s } }
        return page?.let { MegCommand.OpenSettings(it) } ?: theme(s)
    }

    /** The page key for [spoken], or null. "settings" alone is the Settings screen, not a page: Screens has it. */
    fun page(spoken: String): String? = PAGES.entries.firstOrNull { (_, words) -> spoken in words }?.key

    private fun theme(s: String): MegCommand? {
        RX_NIGHT_THEME.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) }?.trim()
            ?.takeIf { it.isNotEmpty() && it !in NOT_A_THEME && it.split(' ').size <= MAX_THEME_WORDS }?.let { return MegCommand.SetTheme(it, night = true) }
        val name = RX_THEME.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1) }?.trim()?.removeSuffix(" wali")?.removeSuffix(" wala")
            ?.removeSuffix(" wale") ?: return null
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
    // not "chalao": "Arijit ke gaane chalao" is a song; the apps of [KNOWN] are opened by it too
    private val RX_OPEN_APP_HI = Regex("^(.+?)(?: app)? (?:kholo|khol do|kholiye|open karo|open kar do|start karo|start kar do|खोलो)$")
    private val KNOWN = Regex("^(spotify|netflix|hotstar|jio ?hotstar|prime video|jio ?saavn|gaana app|whatsapp|camera|chrome)(?: app)? " +
        "(?:chalao|chala do|lagao|laga do)$")

    /** Google's own app, by its whole name; "open maps" is the cockpit's map (night M15). */
    private val GOOGLE_MAPS = listOf(
        Regex("^(?:open|open up|launch|show|show me|start|go to|switch to|use) (?:the )?google maps?(?: app)?$"),
        Regex("^google maps?(?: app)? (?:kholo|khol do|kholiye|dikhao|chalao|chala do|lagao|laga do|open karo|open kar do|start karo|pe jao)$"),
    )

    /** "Spotify lagao", "Netflix chala do" (night M11): an app everyone knows by that name, not a song called so. */
    fun known(s: String): MegCommand? = if (GOOGLE_MAPS.any { it.matches(s) }) MegCommand.ShowApp(TaskSpecs.GOOGLE_MAPS)
        else KNOWN.matchEntire(s)?.let { MegCommand.OpenApp(it.groupValues[1].removeSuffix(" app")) }
    /** "go to X" / "switch to X": the app when one is called exactly X, else the place (or whatever else the sentence meant). */
    private val RX_GO_APP = Regex("^(?:go to|switch to) (?:the )?(.+?)(?: app)?$")

    /** [later]: what the rest of the grammar makes of the sentence (a place, a nearby search); it wins over an "open X" guess. */
    fun parse(s: String, later: MegCommand?): MegCommand? {
        // "go to the toilet": a guess stays one, no app is looked up
        RX_GO_APP.matchEntire(s)?.takeIf { later !is MegCommand.Loose }
            ?.let { m -> return app(m.groupValues[1])?.let { MegCommand.OpenApp(it, later, exact = true) } ?: later }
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
    fun noConnections() = t("Cockpit Lite doesn't connect to the car, so it has no Connections page. Bluetooth is in the phone's own settings.",
        "Cockpit Lite gaadi se connect nahi hota, isliye Connections page nahi hai. Bluetooth phone ki apni settings mein hai.")
    fun openingApp(label: String) = t("Opening $label.", "$label khol rahi hoon.")
    fun showing(c: MegCommand.ShowApp, r: Replies) = if (c.pkg == TaskSpecs.GOOGLE_MAPS) openingApp("Google Maps") else r.showApp(c.pkg, c.video)
    fun noApp(name: String) = t("There's no app called $name on this unit; Apps on Home shows every one there is.",
        "$name naam ka app is unit pe nahi hai; Home pe Apps mein saare apps hain.")
    fun themeSet(name: String) = ThemeWords.line(name, lang) ?: t("Switched to the $name theme.", "$name theme laga diya.")
    fun nightThemeSet(name: String) = t("After sunset it will be $name.", "Suraj dhalne ke baad $name lagega.")

    private fun pageName(page: String) = when (page) {
        "screen" -> "Screen control"
        "display" -> "Display"; "themes" -> "Themes"; "wake" -> "Meg"; "meg" -> "Meg"; "connections" -> "Connections"; "vehicle" -> "Units and gauges"
        "home" -> "Home"; "about" -> "About"; "ready" -> "Ready to drive"; "pictures" -> "Your pictures"; "notes" -> "Notes and reminders"
        else -> page.replaceFirstChar { it.uppercase() }
    }
}

/** What the planner does with the three commands above. */
internal object SettingsPlan {
    fun plan(cmd: MegCommand, ctx: PlanContext): Outcome? {
        val r = SettingsReplies(ctx.lang)
        return when (cmd) {
            // Cockpit Lite has no Connections page (no adapter to connect): not a page that is not there (the lead routes it to Android's).
            is MegCommand.OpenSettings -> if (cmd.page == "connections" && !ctx.carData) Outcome.Say(r.noConnections())
                else Outcome.Done(listOf(Effect.OpenScreen("settings/${cmd.page}")), r.openedPage(cmd.page))
            // The cockpit applies the theme and says what happened (or which themes there are): nothing is claimed in advance.
            is MegCommand.SetTheme -> Outcome.Done(listOf(Effect.SetTheme(cmd.name, cmd.night)), "")
            // screen control: the cockpit changes the setting and says what it now is (or that this build has none)
            is MegCommand.ScreenSwitch -> Outcome.Done(listOf(Effect.ScreenSwitch(cmd.on, cmd.whileMoving)), "")
            MegCommand.ScreenBlockedList -> Outcome.Done(listOf(Effect.ScreenBlockedList), "")
            is MegCommand.ScreenBlock -> {
                val known = ctx.apps() + ScreenBlocking.DEFAULT.map { AppEntry(it.name, it.pkg, "") }
                val app = ScreenControlPhrases.find(known, cmd.name)
                Outcome.Done(listOf(Effect.ScreenBlock(app?.pkg, app?.label ?: Planner.titleCase(cmd.name), cmd.block)), "")
            }
            is MegCommand.OpenApp -> openApp(cmd, ctx, r)
            else -> ThemePlan.plan(cmd, ctx)
        }
    }

    private fun openApp(cmd: MegCommand.OpenApp, ctx: PlanContext, r: SettingsReplies): Outcome? {
        val found = AppPhrases.find(ctx.apps(), cmd.name, exact = cmd.exact)
        return when {
            found != null -> Outcome.Done(listOf(Effect.OpenApp(found.pkg, found.label)), r.openingApp(found.label))
            cmd.otherwise != null -> Planner.plan(cmd.otherwise, ctx)
            // "switch to monsoon", "open highway": no such app, but a theme of that very name
            ThemeMatch.exact(cmd.name, ctx.themes()) != null -> Outcome.Done(listOf(Effect.SetTheme(cmd.name)), "")
            // not an app on the unit: the chat may still make sense of it (its claims are checked); without it, the plain line
            else -> Outcome.Pass(r.noApp(Planner.titleCase(cmd.name)))
        }
    }
}

/**
 * Screen control by voice (ADR-0016, Settings > Screen control): on and off, "while driving", and the apps she stays out of.
 * "Block PhonePe" as recognition writes it ("block phone pe", "paytm ko block karo") finds the app by its name with the spaces
 * squeezed out, among the installed apps and the default list (a payment app can be blocked before it is installed).
 */
object ScreenControlPhrases {
    private val RX_ON_OFF = listOf(
        Regex("^(?:turn|switch|put) (on|off) (?:the )?screen control$"),
        Regex("^(?:turn|switch|put) (?:the )?screen control (on|off)$"),
        Regex("^(enable|disable) (?:the )?screen control$"),
        Regex("^screen control (on|off|band|chalu)(?: karo| kar do)?$"),
    )
    private val RX_NOT_MOVING = listOf(
        Regex("^(?:don t|dont|do not|never) (?:use|touch|operate|open|control) (?:other |any )?apps (?:while|when) $WHO(?:driving|moving)$"),
        Regex("^(?:no|stop using) (?:other )?apps (?:while|when) (?:i m )?driving$"),
        Regex("^(?:only )?(?:use )?(?:other )?apps only when (?:i m |the car is )?parked$"),
        Regex("^chalate (?:hue|waqt) apps (?:mat|na) (?:chalao|chhuo)$"),
    )
    private const val WHO = "(?:i m |i am |we re |we are |the car is )?"
    private val RX_MOVING =
        Regex("^(?:you can |go ahead and )?(?:use|operate|control) (?:other )?apps (?:while|when) $WHO(?:driving|moving)(?: too| as well)?$")
    private val RX_BLOCK = listOf(
        Regex("^block (?:the )?(.+?)(?: app)?$"), Regex("^add (.+?) to (?:the )?blocked apps$"),
        Regex("^(.+?)(?: app)? (?:ko )?block (?:karo|kar do)$"),
    )
    private val RX_UNBLOCK = listOf(
        Regex("^unblock (?:the )?(.+?)(?: app)?$"), Regex("^remove (.+?) from (?:the )?blocked apps$"),
        Regex("^(.+?)(?: app)? (?:ko )?unblock (?:karo|kar do)$"),
    )
    private val LIST = setOf(
        "which apps are blocked", "what apps are blocked", "blocked apps", "list blocked apps", "list the blocked apps",
        "show blocked apps", "show the blocked apps", "which apps have you blocked", "what are the blocked apps", "which apps did i block",
        "kaunse apps blocked hain", "kaun se apps blocked hain", "kaunse apps block hain", "kaun se apps block hain",
    )

    fun parse(s: String): MegCommand? {
        val onOff = RX_ON_OFF.firstNotNullOfOrNull { it.matchEntire(s) }?.groupValues?.get(1)
        val unblock = RX_UNBLOCK.firstNotNullOfOrNull { it.matchEntire(s) }?.groupValues?.get(1)
        val block = RX_BLOCK.firstNotNullOfOrNull { it.matchEntire(s) }?.groupValues?.get(1)
        return when {
            onOff != null -> MegCommand.ScreenSwitch(on = onOff in setOf("on", "enable", "chalu"))
            RX_NOT_MOVING.any { it.matches(s) } -> MegCommand.ScreenSwitch(whileMoving = false)
            RX_MOVING.matches(s) -> MegCommand.ScreenSwitch(whileMoving = true)
            s in LIST -> MegCommand.ScreenBlockedList
            unblock != null -> named(unblock, block = false)
            block != null -> named(block, block = true)
            else -> null
        }
    }

    private fun named(raw: String, block: Boolean): MegCommand? =
        raw.trim().takeIf { it.isNotEmpty() && it.split(' ').size <= MAX_WORDS && it !in NOT_NAMES }?.let { MegCommand.ScreenBlock(it, block) }

    private val NOT_NAMES = setOf("it", "that", "this", "the", "all", "everything", "apps", "all apps", "the call", "number", "him", "her")
    private const val MAX_WORDS = 4

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** The app [name] means among [apps]: the name equal with spaces squeezed out, else one that starts with it, else contains it. */
    fun find(apps: List<AppEntry>, name: String): AppEntry? {
        val q = squash(name).takeIf { it.isNotEmpty() } ?: return null
        val keyed = apps.map { squash(it.label) to it }
        return keyed.firstOrNull { it.first == q }?.second ?: keyed.firstOrNull { it.first.startsWith(q) }?.second
            ?: keyed.firstOrNull { q.length >= MIN_INSIDE && q in it.first }?.second
    }

    private const val MIN_INSIDE = 4
}

/** What she says about screen control's settings (ADR-0016). */
class ScreenReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun noApp(name: String) = SettingsReplies(lang).noApp(name)
    fun screenNotInBuild() = t(
        "Screen control isn't in this build of Cockpit. It comes with the -media build.",
        "Screen control is build mein nahi hai. Woh -media build ke saath aata hai.",
    )
    fun screenOn(on: Boolean) = if (on) {
        t("Screen control is on. I can read and use other apps when you ask.", "Screen control on hai. Aap kahenge to main doosre apps chala sakti hoon.")
    } else {
        t("Screen control is off. I won't read or use other apps.", "Screen control band hai. Main doosre apps nahi chalaungi.")
    }
    fun whileMoving(on: Boolean) = if (on) {
        t("I can use other apps while the car moves. I'll still ask before anything final.",
            "Gaadi chalte hue bhi apps chala sakti hoon. Koi pakka kaam karne se pehle poochungi.")
    } else {
        t("I'll only use other apps while the car is parked.", "Main doosre apps sirf gaadi khadi hone par chalaungi.")
    }
    fun blocked(name: String, already: Boolean) = if (already) t("$name is already blocked.", "$name pehle se blocked hai.")
        else t("I'll stay out of $name.", "$name ko nahi chhuungi.")
    fun unblocked(name: String, already: Boolean) = if (already) t("$name wasn't blocked.", "$name blocked nahi tha.")
        else t("$name isn't blocked any more.", "$name ab blocked nahi hai.")
    fun blockedList(names: List<String>) = when {
        names.isEmpty() -> t("No apps are blocked.", "Koi app blocked nahi hai.")
        names.size <= LIST_ALL -> t("Blocked: ${and(names, "and")}.", "Blocked: ${and(names, "aur")}.")
        else -> (names.take(LIST_SOME) + "${names.size - LIST_SOME} more").let { t("Blocked: ${and(it, "and")}.", "Blocked: ${and(it, "aur")}.") }
    }
    private fun and(names: List<String>, word: String) = if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " $word " + names.last()


    private companion object {
        const val LIST_ALL = 4
        const val LIST_SOME = 3
    }
}
