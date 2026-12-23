package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SavedKind

/*
 * "Set this as home", "save this place as office", "isko ghar set karo", "yahi mera office hai": where the car stands becomes the
 * map's saved Home or Work. Every form says "this", "here" or "yahi" (the place), so "take me home", the launcher's Home ("go
 * home", "home screen") and the Home layout ("put Spotify on home", "reset home") never land here. Pure: the phrases are JVM tests.
 */
object SavePlacePhrases {
    fun parse(s: String): MegCommand? {
        val m = FORMS.firstNotNullOfOrNull { it.matchEntire(s) } ?: return null
        val kind = m.groups["kind"]?.value?.let(::kind) ?: return null
        return MegCommand.SaveHere(kind)
    }

    private fun kind(w: String): SavedKind? = when (w) {
        "home", "house", "ghar" -> SavedKind.Home
        "office", "work", "workplace", "daftar" -> SavedKind.Work
        else -> null
    }

    private const val KIND = "(?<kind>home|house|ghar|office|work|workplace|daftar)"
    private const val MY = "(?:my |the |mera |apna |meri )?"
    private const val HERE_EN = "(?:this|this place|this spot|this location|here|right here|where i am|where we are|" +
        "my current location|current location|my location|the current location)"
    private const val SET_EN = "(?:set|save|make|mark|keep|store)"
    private const val PLEASE = "(?:please |can you |could you |hey meg |meg )?"
    private const val END = "(?: please| now| for me)?"
    private const val HERE_HI = "(?:isko|ise|isse|is jagah ko|is jagah|yeh jagah|ye jagah|yeh|ye|yahan|yaha|yahin|yahi|" +
        "is location ko|yeh location|current location)"
    private const val TO_HERE = "(?:here|right here|(?:to|as) (?:here|this place|this location|my current location|current location)|to where i am)"
    private const val KARO = "(?:karo|kar do|kardo|kar dijiye|kijiye|karna|kar de|kar)"

    private val FORMS = listOf(
        // "set this as home", "save this place as my office", "make here my home", "mark my current location as work"
        Regex("^$PLEASE$SET_EN $HERE_EN (?:as |to be )?$MY$KIND$END$"),
        // "save my home here", "set office to this place", "set home as current location"
        Regex("^$PLEASE$SET_EN $MY$KIND $TO_HERE$END$"),
        // "this is my home", "this place is my office now", "here is my office", "my home is here"
        Regex("^(?:this|this place|this spot|here) is $MY(?:new )?$KIND$END$"),
        Regex("^$MY$KIND is (?:here|right here|this place)$END$"),
        // "isko ghar set karo", "yahan office save kar do", "is jagah ko mera ghar bana do"
        Regex("^$HERE_HI $MY$KIND (?:set|save|bana|banao|bana do|mark) ?$KARO?$"),
        Regex("^$HERE_HI ko $MY$KIND (?:set|save|bana|mark) ?$KARO?$"),
        // "yahi mera office hai", "ye mera ghar hai", "mera ghar yahi hai", "ghar yahan hai"
        Regex("^$HERE_HI $MY$KIND hai$"),
        Regex("^$MY$KIND (?:yahi|yahin|yahan|yaha|ye|yeh) hai$"),
        // "ghar yahan set karo", "office ko yahan save karo"
        Regex("^$MY$KIND (?:ko )?(?:yahan|yaha|yahin|yahi|is jagah|is location) (?:pe |par )?(?:set|save|mark) ?$KARO?$"),
    )
}

/** "Set this as home" planned: with a place saved there already she asks first; else the map saves where the car stands. */
object SavePlacePlan {
    fun plan(cmd: MegCommand.SaveHere, ctx: PlanContext): Outcome {
        val r = SaveHereReplies(ctx.lang)
        if (!ctx.inAppNav) return Outcome.Say(r.say(dev.kuntal.cockpit.data.SaveHere.NotHere, cmd.kind).orEmpty())
        val now = ctx.saved(cmd.kind)?.takeUnless { cmd.replace }
            ?: return Outcome.Done(listOf(Effect.SaveHere(cmd.kind, cmd.replace)), r.saved(cmd.kind))
        val (q, yes, no) = r.replaceAsk(cmd.kind, now)
        return Outcome.Ask(q, Replies(ctx.lang).hintYesNo(), Question.Confirm(cmd.copy(replace = true), yes, no))
    }
}

/** Her words for saving where the car stands, and for each reason the map gives for not saving it. No fix is said as numbers. */
class SaveHereReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private fun name(k: SavedKind) = when (k) { SavedKind.Home -> t("Home", "Ghar"); SavedKind.Work -> t("Office", "Office") }

    /** The GPS is finding where the car stands (up to about 10 s); what came of it is said after. */
    fun finding() = t("One moment, finding where we are.", "Ek second, dekh rahi hoon hum kahan hain.")

    fun saved(k: SavedKind) = t("Done, this place is saved as ${name(k)}.", "Ho gaya, yeh jagah ${name(k)} ke roop mein save ho gayi.")

    fun replaceAsk(k: SavedKind, now: String): Triple<String, String, String> = Triple(
        t("${name(k)} is saved as $now. Replace it with this place?", "${name(k)} abhi $now pe save hai. Ise yahan se badal doon?"),
        t("Replace", "Haan, badlo"),
        t("Keep $now", "Rehne do"),
    )

    /** What to say instead of [saved] when the map did not save it; null when it did. */
    fun say(out: dev.kuntal.cockpit.data.SaveHere, k: SavedKind): String? = when (out) {
        is dev.kuntal.cockpit.data.SaveHere.Saved -> null
        is dev.kuntal.cockpit.data.SaveHere.Taken -> t(
            "${name(k)} is already saved as ${out.current.name}. I haven't changed it.",
            "${name(k)} pehle se ${out.current.name} pe save hai. Maine use nahi badla.",
        )
        dev.kuntal.cockpit.data.SaveHere.NoFix -> t(
            "I can't tell where we are right now, so I haven't saved ${name(k)}. Check that location is on.",
            "Abhi pata nahi chal raha ki hum kahan hain, isliye ${name(k)} save nahi kiya. Location on hai, dekh lijiye.",
        )
        dev.kuntal.cockpit.data.SaveHere.Stale -> t(
            "I haven't had a fresh location for a while, so I haven't saved ${name(k)}. Ask me again once we're in the open.",
            "Kaafi der se nayi location nahi mili, isliye ${name(k)} save nahi kiya. Khule mein pahunch kar phir boliye.",
        )
        is dev.kuntal.cockpit.data.SaveHere.Rough -> t(
            "The location isn't precise enough yet to save ${name(k)}. Ask me again in a minute.",
            "Location abhi itni sahi nahi hai ki ${name(k)} save karoon. Ek minute mein phir boliye.",
        )
        dev.kuntal.cockpit.data.SaveHere.Moving -> t(
            "I save Home and Office while we're parked, not on the move. Ask me again once we've stopped.",
            "Ghar aur Office main gaadi rukne par save karti hoon, chalte hue nahi. Rukne ke baad phir boliye.",
        )
        dev.kuntal.cockpit.data.SaveHere.Imprecise -> t(
            "Cockpit only has your rough location, so I can't save ${name(k)}. Allow precise location for Cockpit in Android's settings.",
            "Cockpit ke paas sirf andaazan location hai, isliye ${name(k)} save nahi kar sakti. Android settings mein Cockpit ko precise location dijiye.",
        )
        dev.kuntal.cockpit.data.SaveHere.NotHere -> t(
            "Saving a place needs Cockpit's own map, and it can't save one here. You can save ${name(k)} in Google Maps.",
            "Jagah save karne ke liye Cockpit ka apna map chahiye, jo yahan save nahi kar sakta. ${name(k)} Google Maps mein save kar sakte hain.",
        )
    }
}
