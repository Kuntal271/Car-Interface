package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind

/**
 * What a setting asked for by voice comes to, worked out from the settings as they are ([PrefTable]): the change and what she says,
 * read back from the settings it makes ("The clock is now 12-hour."), "it's already ..." when nothing changes, or why it cannot be:
 * a car setting in Cockpit Lite, the Bluetooth adapter with none chosen. Pure: the change itself is [Effect.SetPref].
 */
object PrefPlan {
    fun plan(key: String, id: String, s: Settings?, lang: Lang): Outcome {
        val r = PrefReplies(lang)
        val spec = PrefTable.of(key)?.takeIf { it.shown() }
        // "louder with speed on" from Low: already on, not a level of her choosing (the lead's rule)
        if (id == ANY_ON && spec != null && s != null) {
            return if (spec.read(s) == spec.offId) plan(key, spec.onId ?: return Outcome.Say(r.unknown()), s, lang)
                else Outcome.Say(r.already(spec.say, spec.label(s)))
        }
        if (spec == null || spec.option(id) == null || s == null) return Outcome.Say(r.unknown())
        val refused = refusal(spec, id, s, r)
        val after = spec.write(s, id).sanitized()
        val now = spec.label(after)
        val note = if (key.startsWith("wake:") && after.wakePhrases.isEmpty()) " " + r.noWake() else ""
        return when {
            refused != null -> Outcome.Say(refused)
            // nothing changes: already so, or clamped back to what it was ("redline 8000" with the tach's top at 7000)
            spec.read(after) == spec.read(s) -> Outcome.Say(r.already(spec.say, spec.label(s)))
            else -> Outcome.Done(listOf(Effect.SetPref(key, id)), r.now(spec.say, now) + note)
        }
    }

    /**
     * "Raise the redline a bit", "engine sound thoda kam karo": [by] steps of the setting's own ([PrefSpec.step]) from where it is now,
     * as far as its choices go; past the end it is "already" the end.
     */
    fun step(key: String, by: Int, s: Settings?, lang: Lang): Outcome {
        val spec = PrefTable.of(key)?.takeIf { it.shown() && it.step > 0 }
        if (spec == null || s == null) return Outcome.Say(PrefReplies(lang).unknown())
        val i = spec.options.indexOfFirst { it.id == spec.read(s) }
        val next = if (i < 0) nearest(spec, spec.read(s), by) else spec.options[(i + by * spec.step).coerceIn(0, spec.options.lastIndex)]
        return plan(key, next?.id ?: spec.read(s), s, lang)
    }

    /** A value between the choices (set in another way): the next choice up or down from it. */
    private fun nearest(spec: PrefSpec, now: String, by: Int): PrefOption? {
        val v = now.toIntOrNull() ?: return null
        return if (by > 0) spec.options.firstOrNull { (it.id.toIntOrNull() ?: Int.MIN_VALUE) > v }
            else spec.options.lastOrNull { (it.id.toIntOrNull() ?: Int.MAX_VALUE) < v }
    }

    /** "What is the clock set to": the value now. */
    fun ask(key: String, s: Settings?, lang: Lang): Outcome {
        val r = PrefReplies(lang)
        val spec = PrefTable.of(key)?.takeIf { it.shown() } ?: return Outcome.Say(r.unknown())
        if (s == null) return Outcome.Say(r.unknown())
        if (spec.carOnly && !s.carData) return Outcome.Say(r.carOnly(spec.say))
        return Outcome.Say(r.value(spec.say, spec.label(s)))
    }

    private fun refusal(spec: PrefSpec, id: String, s: Settings, r: PrefReplies): String? = when {
        spec.carOnly && !s.carData -> r.carOnly(spec.say)
        spec.key == "source" && s.btAddress.isBlank() &&
            (id == SourceKind.ObdBluetooth.name || id == ADAPTER && s.lastObd == SourceKind.ObdBluetooth) -> r.noAdapter()
        else -> null
    }

    /** Every setting as the chat is told it: "clock 24-hour; motion full; ...", leaving out the car's in Cockpit Lite. */
    fun facts(s: Settings): String = PrefTable.ALL.filter { it.shown() && (s.carData || !it.carOnly) }.joinToString("; ") { "${it.say} ${it.label(s)}" }
}

/** Her words about settings. */
class PrefReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    fun now(what: String, label: String) = t("${cap(what)} ${be(what)} now $label.", "${cap(what)} ab $label ${hai(what)}.")
    fun already(what: String, label: String) = t("${cap(what)} ${be(what)} already $label.", "${cap(what)} pehle se $label ${hai(what)}.")
    fun value(what: String, label: String) = t("${cap(what)} ${be(what)} $label.", "${cap(what)} $label ${hai(what)}.")
    fun carOnly(what: String) = t("Cockpit Lite doesn't read the car, so ${what.removePrefix("the ")} stays as it is; units, the clock and my voice " +
        "are yours to change.", "Cockpit Lite gaadi ka data nahi padhta, isliye ${what.removePrefix("the ")} waisa hi rahega; units, clock aur meri " +
        "awaaz badal sakte hain.")
    fun noAdapter() = t("No Bluetooth adapter has been chosen yet. Pick one in Settings, under Connections.",
        "Abhi koi Bluetooth adapter chuna nahi gaya. Settings mein Connections mein chuniye.")
    fun noWake() = t("No wake phrase is on now: the steering key and the mic button still call me.",
        "Ab koi wake phrase on nahi hai: steering ka button aur mic button ab bhi mujhe bulate hain.")
    fun unknown() = t("That one isn't a setting of mine; ask \"open settings\" and it's on the screen.", "Woh setting mere paas nahi hai; " +
        "\"settings kholo\" boliye, screen pe mil jayegi.")
    fun didNotStick() = t("That setting didn't change. Try it in Settings.", "Setting nahi badli. Settings mein try kariye.")

    private companion object {
        // "Spoken alerts are", "usual trips are": the settings named in the plural
        val PLURAL = setOf("spoken alerts", "usual trips", "night colours")
        fun be(what: String) = if (what in PLURAL) "are" else "is"
        fun hai(what: String) = if (what in PLURAL) "hain" else "hai"
    }
}
