package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital

/** What the driver wants done to Home's layout. */
enum class HomeOp { Put, Remove, Replace, Reset }

/**
 * Home's layout by voice: "put WhatsApp on Home", "remove Trips from Home", "replace Radio with Last trip on Home", "Spotify ko
 * home pe daal do", "reset Home". Home has fixed slots (3 tiles, 5 shortcuts, 2 readings), so something put on Home takes a slot and
 * she says what it replaced.
 */
object HomePhrases {
    private const val HOME = "(?:the |my )?home(?: screen| page)?"
    private const val KIND = "(?: tile| shortcut| app| reading| ka shortcut| ki tile| ka tile| wala tile| wala shortcut| wali tile| wala)?"
    private const val HI_PUT = "(?:daal do|dalo|daalo|lagao|laga do|rakho|rakh do|add karo|add kar do|dikhao|chahiye)"
    private const val HI_OFF = "(?:hatao|hata do|nikalo|nikal do|remove karo|remove kar do)"
    private const val NTH = "(first|second|third|fourth|fifth|1st|2nd|3rd|4th|5th|pehla|pehli|pahla|pahli|dusra|doosra|dusri|doosri|teesra|teesri)"
    private val PUT = listOf(
        Regex("^(?:put|add|pin|show|place|keep|i want) (.+?)$KIND (?:on|to|onto|in) $HOME$"),
        Regex("^(?:add|pin|put|create)(?: a| an| the)? (.+?) (?:tile|shortcut)$"),
        Regex("^(.+?)$KIND (?:ko )?home(?: screen)? (?:pe|par|mein|me) $HI_PUT$"),
        Regex("^home(?: screen)? (?:pe|par|mein|me) (.+?)$KIND $HI_PUT$"),
        // "drive score on home please": no verb, so only one of Home's own items ([HomeNames])
        Regex("^(?:the )?(.+?)$KIND (?:on|to) $HOME(?: please)?$"),
    )
    private val REMOVE = listOf(
        Regex("^(?:remove|take|delete|hide|drop|get) (.+?)$KIND (?:from|off|off of) $HOME$"),
        Regex("^(?:remove|delete|hide|drop)(?: the)? (.+?) (?:tile|shortcut)$"),
        Regex("^(.+?)$KIND (?:ko )?home(?: screen)? se $HI_OFF$"),
        Regex("^home(?: screen)? se (.+?)$KIND $HI_OFF$"),
    )
    private val REPLACE = Regex("^(?:replace|swap|change) (.+?) (?:with|for|to|and) (.+?) on $HOME$")
    private val INSTEAD = Regex("^(?:put|show) (.+?) (?:instead of|in place of) (.+?)(?: on $HOME)?$")
    /** "Home pe coolant ki jagah oil temperature dikhao": Y in X's place. */
    private val JAGAH = listOf(
        Regex("^home(?: screen)? (?:pe|par|mein) (.+?) (?:ki|ke) jagah (.+?)$KIND $HI_PUT$"),
        Regex("^(.+?) (?:ki|ke) jagah (.+?)$KIND (?:ko )?home(?: screen)? (?:pe|par|mein) $HI_PUT$"),
        Regex("^(.+?) (?:ki|ke) jagah (.+?)$KIND $HI_PUT home(?: screen)? (?:pe|par|mein)$"),
    )
    /** "Change the first tile to Last trip", "make the second shortcut Phone": a slot by its place. */
    private val SLOT = Regex("^(?:change|make|set|replace|switch)(?: the)? $NTH (tile|shortcut)(?: on $HOME)?(?: to| with| into| as)? (.+)$")
    private val RESET = setOf(
        "reset home", "reset the home screen", "reset home screen", "reset my home screen", "home screen reset karo", "home reset karo",
        "original home layout", "put home back", "home layout reset", "default home screen", "restore home", "restore the home screen",
    )
    private val RESET_RX = Regex("^(?:put |set |make )?$HOME (?:back )?(?:to )?(?:the |its )?(?:default|original|normal)(?: layout)?$|" +
        "^$HOME (?:ko )?(?:wapas )?(?:pehle|original) jaisa (?:kar do|karo|kar dijiye)$|^(?:reset|restore) $HOME(?: layout)?(?: to default)?$|" +
        "^$HOME(?: layout)? reset (?:kar do|karo|kar dijiye)$|^(?:the )?(?:default|original) $HOME(?: layout)?(?: please)?$")

    fun parse(text: String): MegCommand? {
        val s = PrefWords.norm(HindiWords.latin(text))
        return if (s in RESET || RESET_RX.matches(s)) MegCommand.EditHome(HomeOp.Reset) else edit(s)
    }

    private fun edit(s: String): MegCommand? =
        INSTEAD.matchEntire(s)?.let { MegCommand.EditHome(HomeOp.Replace, it.groupValues[2], it.groupValues[1]) }
            ?: JAGAH.firstNotNullOfOrNull { it.matchEntire(s) }?.let { MegCommand.EditHome(HomeOp.Replace, it.groupValues[1], it.groupValues[2]) }
            ?: SLOT.matchEntire(s)?.let { m -> m.destructured.let { (nth, kind, with) -> slot(nth, kind, with) } }
            // Only "replace ... on Home": a bare "replace X with Y" is not Home's to take.
            ?: REPLACE.matchEntire(s)?.let { MegCommand.EditHome(HomeOp.Replace, it.groupValues[1], it.groupValues[2]) }
            ?: put(s)
            ?: REMOVE.firstNotNullOfOrNull { it.matchEntire(s) }?.let { MegCommand.EditHome(HomeOp.Remove, it.groupValues[1]) }

    /** Something put on Home; a verbless "X on home" only for Home's own items, and never a trip home. */
    private fun put(s: String): MegCommand? = PUT.firstNotNullOfOrNull { rx ->
        rx.matchEntire(s)?.groupValues?.get(1)?.takeIf { (rx !== PUT.last() || HomeNames.own(it)) && !route(it) }
    }?.let { MegCommand.EditHome(HomeOp.Put, it) }

    /** "Show me the way to home", "add a stop to home": a trip home, not a tile (qa-monkey 20). */
    private fun route(what: String) = what.split(' ').any { it in ROUTE }
    private val ROUTE = setOf("way", "route", "traffic", "stop", "directions", "direction", "rasta", "raasta", "path", "eta")

    private fun slot(nth: String, kind: String, with: String): MegCommand =
        MegCommand.EditHome(HomeOp.Replace, "${HomePlan.SLOT}$kind:${ORDINAL.indexOfFirst { nth in it }}", with)

    private val ORDINAL = listOf(
        setOf("first", "1st", "pehla", "pehli", "pahla", "pahli"), setOf("second", "2nd", "dusra", "doosra", "dusri", "doosri"),
        setOf("third", "3rd", "teesra", "teesri"), setOf("fourth", "4th"), setOf("fifth", "5th"),
    )
}

/** The names of Home's own items (tiles, screen shortcuts, readings), whatever the build: a verbless "X on home" must be one. */
internal object HomeNames {
    private val ALL: Set<String> by lazy {
        (HomeTile.entries.flatMap { listOf(it.label, it.name) } + HomeLink.entries.flatMap { listOf(it.label(true), it.label(false), it.name) } +
            HomeVital.entries.map { it.label }).map { PrefWords.norm(it) }.toSet()
    }

    fun own(said: String): Boolean = PrefWords.norm(said).removePrefix("the ") in ALL
}

/** One thing Home can show: a big [tile], a [link] (a screen or an app), or a [vital] reading; [name] as she says it. */
data class HomeItem(val name: String, val tile: HomeTile? = null, val link: String? = null, val vital: HomeVital? = null)

/** What a Home layout change comes to, worked out from the layout as it is. Pure: the change itself is [Effect.SetHome]. */
object HomePlan {
    /** What a slot by its place is said as ([HomePhrases]): "#tile:0", the first tile. */
    const val SLOT = "#"

    fun plan(cmd: MegCommand.EditHome, home: HomeLayout?, car: Boolean, apps: List<AppEntry>, lang: Lang): Outcome {
        val r = HomeReplies(lang)
        val now = home?.normalised(car) ?: return Outcome.Say(r.cannot())
        val names = Names(apps, car)
        return when (cmd.op) {
            HomeOp.Reset -> reset(cmd, now, car, lang, r)
            // what Home shows first: Lite's "Service" shortcut is already there, not a Service tile to add
            HomeOp.Put -> put(names.find(cmd.what.orEmpty(), now), cmd.what.orEmpty(), now, names, r)
            HomeOp.Remove -> remove(names.find(cmd.what.orEmpty(), now), cmd.what.orEmpty(), now, car, names, r)
            HomeOp.Replace -> replace(cmd, now, names, r)
        }
    }

    // the driver's own layout goes: asked first, whoever said it (the lead's decision)
    private fun reset(cmd: MegCommand.EditHome, now: HomeLayout, car: Boolean, lang: Lang, r: HomeReplies): Outcome {
        val d = HomeLayout.defaultFor(car)
        if (now == d) return Outcome.Say(r.alreadyOriginal())
        if (cmd.confirmed) return Outcome.Done(listOf(Effect.SetHome(d)), r.reset())
        val (q, yes, no) = homeResetAsk(lang)
        return Outcome.Ask(q, Replies(lang).hintYesNo(), Question.Confirm(cmd.copy(confirmed = true), yes, no))
    }

    private fun put(item: HomeItem?, said: String, now: HomeLayout, names: Names, r: HomeReplies): Outcome {
        if (item == null) return Outcome.Say(r.unknown(said))
        if (names.on(item, now)) return Outcome.Say(r.already(item.name))
        // The last slot of its kind takes it: the first ones are the most used (Maps, Trips).
        val (next, old) = names.into(now, item, null) ?: return Outcome.Say(r.unknown(said))
        return Outcome.Done(listOf(Effect.SetHome(next)), r.put(item.name, old))
    }

    private fun remove(item: HomeItem?, said: String, now: HomeLayout, car: Boolean, names: Names, r: HomeReplies): Outcome {
        if (item == null || !names.on(item, now)) return Outcome.Say(r.notOn(item?.name ?: said))
        val d = HomeLayout.defaultFor(car)
        val next = when {
            item.tile != null -> now.withTile(now.tiles.indexOf(item.tile), (d.tiles + HomeTile.choices(car)).first { it !in now.tiles })
            // only an app that is on this unit: Lite's default YouTube Music may not be (qa-monkey 19)
            item.link != null -> now.withLink(now.links.indexOf(item.link), (d.links + HomeLink.choices(car).map { it.name })
                .first { it !in now.links && names.installed(it) })
            else -> now.withVital(now.vitals.indexOf(item.vital), (d.vitals + HomeVital.entries).first { it !in now.vitals })
        }
        return Outcome.Done(listOf(Effect.SetHome(next)), r.removed(item.name, names.diff(now, next)))
    }

    private fun replace(cmd: MegCommand.EditHome, now: HomeLayout, names: Names, r: HomeReplies): Outcome {
        val a = names.find(cmd.what.orEmpty(), now)?.takeIf { names.on(it, now) }
        // "swap Service and Radio": whichever of the two is on Home gives way to the other
        // (a slot past the last one is on Home nowhere: "make the fourth tile Maps" with three)
        val noSlot = a == null && cmd.what.orEmpty().startsWith(SLOT)
        val b = if (a == null && !noSlot) names.find(cmd.with.orEmpty(), now)?.takeIf { names.on(it, now) } else null
        val (old, newSaid) = when {
            a != null -> a to cmd.with.orEmpty()
            b != null -> b to cmd.what.orEmpty()
            else -> return Outcome.Say(r.notOn(cmd.what.orEmpty().takeUnless { it.startsWith(SLOT) } ?: "that"))
        }
        val new = names.find(newSaid) ?: return Outcome.Say(r.unknown(newSaid))
        if (new == old) return Outcome.Say(r.already(new.name))                // "make the first tile Maps" when it is Maps (v57)
        val next = names.into(now, new, old)?.first?.takeIf { names.kind(old) == names.kind(new) }
        return if (next == null) Outcome.Say(r.otherKind(old.name, new.name, names.kind(new)))
            // both on Home already: they change places, and she says so (qa-monkey 21)
            else Outcome.Done(listOf(Effect.SetHome(next)), r.put(new.name, old.name, swapped = names.on(new, now)))
    }

    /** Names of what Home can show: its own tiles, screens and readings, and the installed apps. */
    private class Names(private val apps: List<AppEntry>, private val car: Boolean) {
        fun kind(i: HomeItem) = when { i.tile != null -> "tile"; i.link != null -> "shortcut"; else -> "reading" }

        /** [said] as one of Home's items; with [now], what Home shows first (a name both a tile and a shortcut have). */
        fun find(said: String, now: HomeLayout? = null): HomeItem? {
            if (said.startsWith(SLOT)) return now?.let { slot(said.removePrefix(SLOT), it) }
            val w = PrefWords.norm(said).removePrefix("the ").removePrefix("a ").removePrefix("an ").removeSuffix(" tile").removeSuffix(" shortcut")
                .removeSuffix(" app").replace("dashcam", "dash cam")
            val tile = HomeTile.choices(car).firstOrNull { PrefWords.norm(it.label) == w || PrefWords.norm(it.name) == w }
            val link = HomeLink.choices(car).firstOrNull { PrefWords.norm(it.label(car)) == w || PrefWords.norm(it.name) == w }
            val vital = HomeVital.entries.firstOrNull { PrefWords.norm(it.label) == w }
            val items = listOfNotNull(
                tile?.let { HomeItem(it.label, tile = it) }, link?.let { HomeItem(it.label(car), link = it.name) }, vital?.let { HomeItem(it.label,
                    vital = it) },
            )
            return items.firstOrNull { now != null && on(it, now) } ?: items.firstOrNull() ?: app(w, now) ?: inside(w, now)
        }

        /** "Radio kaam ka nahi", "battery ka reading": one of Home's own items named inside a few more words (qa-voice v61). */
        private fun inside(w: String, now: HomeLayout?): HomeItem? {
            val words = w.split(' ').filter { it !in AROUND }
            return (words.size downTo 1).asSequence().flatMap { n -> words.windowed(n).asSequence() }.map { it.joinToString(" ") }
                .firstNotNullOfOrNull { part -> part.takeIf { it != w && HomeNames.own(it) }?.let { find(it, now) } }
        }

        /** "tile:0": what the first tile is now. */
        private fun slot(at: String, now: HomeLayout): HomeItem? {
            val i = at.substringAfter(':').toIntOrNull() ?: return null
            return if (at.startsWith("tile")) now.tiles.getOrNull(i)?.let { HomeItem(it.label, tile = it) }
                else now.links.getOrNull(i)?.let { HomeItem(label(it), link = it) }
        }

        private fun app(w: String, now: HomeLayout?): HomeItem? {
            if (w.isBlank()) return null
            val shown = now?.links?.filter { it.startsWith(HomeLayout.APP) }?.firstOrNull { PrefWords.norm(label(it)) == w }
            if (shown != null) return HomeItem(label(shown), link = shown)
            return AppIndex.best(apps, w)?.let { HomeItem(it.label, link = HomeLayout.APP + it.pkg) }
        }

        fun label(link: String): String = if (link.startsWith(HomeLayout.APP)) {
            val pkg = link.removePrefix(HomeLayout.APP)
            apps.firstOrNull { it.pkg == pkg }?.label ?: pkg
        } else HomeLink.entries.firstOrNull { it.name == link }?.label(car) ?: link

        /** A screen shortcut, or an app link whose app is on this unit. */
        fun installed(link: String) = !link.startsWith(HomeLayout.APP) || apps.any { HomeLayout.APP + it.pkg == link }

        fun on(i: HomeItem, now: HomeLayout) = i.tile in now.tiles || i.link in now.links || i.vital in now.vitals

        /** [now] with [item] in [old]'s slot, or the last slot of its kind; and the name of what was there. */
        fun into(now: HomeLayout, item: HomeItem, old: HomeItem?): Pair<HomeLayout, String>? = when {
            item.tile != null -> (old?.tile?.let { now.tiles.indexOf(it) } ?: now.tiles.lastIndex).let { i -> now.withTile(i, item.tile) to now.tiles[i].label }
            item.link != null -> (old?.link?.let { now.links.indexOf(it) } ?: now.links.lastIndex).let { i -> now.withLink(i,
                item.link) to label(now.links[i]) }
            item.vital != null -> (old?.vital?.let { now.vitals.indexOf(it) } ?: now.vitals.lastIndex).let { i -> now.withVital(i,
                item.vital) to now.vitals[i].label }
            else -> null
        }

        /** What [next] shows that [now] did not: what took the freed slot. */
        fun diff(now: HomeLayout, next: HomeLayout): String =
            (next.tiles - now.tiles.toSet()).map { it.label }.firstOrNull() ?: (next.links - now.links.toSet()).map { label(it) }.firstOrNull()
                ?: (next.vitals - now.vitals.toSet()).map { it.label }.firstOrNull().orEmpty()
    }
}

private val AROUND = setOf("ka", "ki", "ke", "wala", "wali", "wale", "reading", "tile", "shortcut", "the", "a", "my")

/** Her words about Home's layout. */
class HomeReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    /** [swapped]: both were on Home, and they changed places (qa-monkey 21). */
    fun put(name: String, old: String, swapped: Boolean = false) = if (swapped) t("$name and $old have changed places on Home.",
        "$name aur $old ne Home pe jagah badal li.") else t("$name is on Home now, in place of $old.", "$name ab Home pe hai, $old ki jagah.")
    fun removed(name: String, now: String) = t("$name is off Home; $now is in its place.", "$name Home se hat gaya; uski jagah $now hai.")
    fun already(name: String) = t("$name is already on Home.", "$name pehle se Home pe hai.")
    fun notOn(name: String) = t("${name.replaceFirstChar { it.uppercase() }} isn't on Home.", "$name Home pe nahi hai.")
    fun unknown(name: String) = t("Home has no ${name.removePrefix("the ")}; it can show tiles like Mileage or Last trip, and any app as a shortcut.",
        "Home pe $name nahi aa sakta; Mileage ya Last trip jaise tiles, aur koi bhi app shortcut ban sakta hai.")
    fun otherKind(old: String, new: String, kind: String) = t("$old is a different kind of slot; $new can only go on Home as a $kind.",
        "$old alag tarah ka slot hai; $new Home pe sirf $kind ban sakta hai.")
    fun reset() = t("Home is back to its original layout.", "Home wapas original layout pe hai.")
    fun alreadyOriginal() = t("Home already has its original layout.", "Home pehle se original layout mein hai.")
    fun cannot() = t("Home's layout changes once Cockpit is open; open it and ask again.", "Cockpit khulne pe Home badal jayega; kholke phir boliye.")
}

/** The question before Home goes back to its original layout, and its two answers. */
internal fun homeResetAsk(lang: Lang): Triple<String, String, String> = if (lang == Lang.En) {
    Triple("Put Home back to its original layout? Your changes to it go.", "Reset", "Keep it")
} else {
    Triple("Home ko original layout pe kar doon? Aapke badlaav hat jayenge.", "Haan", "Rehne do")
}
