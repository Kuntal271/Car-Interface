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
        val spec = PrefTable.of(key)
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

    /** "What is the clock set to": the value now. */
    fun ask(key: String, s: Settings?, lang: Lang): Outcome {
        val r = PrefReplies(lang)
        val spec = PrefTable.of(key) ?: return Outcome.Say(r.unknown())
        if (s == null) return Outcome.Say(r.unknown())
        if (spec.carOnly && !s.carData) return Outcome.Say(r.carOnly(spec.say))
        return Outcome.Say(r.value(spec.say, spec.label(s)))
    }

    private fun refusal(spec: PrefSpec, id: String, s: Settings, r: PrefReplies): String? = when {
        spec.carOnly && !s.carData -> r.carOnly(spec.say)
        spec.key == "source" && id == SourceKind.ObdBluetooth.name && s.btAddress.isBlank() -> r.noAdapter()
        else -> null
    }

    /** Every setting as the chat is told it: "clock 24-hour; motion full; ...", leaving out the car's in Cockpit Lite. */
    fun facts(s: Settings): String = PrefTable.ALL.filter { s.carData || !it.carOnly }.joinToString("; ") { "${it.say} ${it.label(s)}" }
}

/** Her words about settings. */
class PrefReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    fun now(what: String, label: String) = t("${cap(what)} is now $label.", "${cap(what)} ab $label hai.")
    fun already(what: String, label: String) = t("${cap(what)} is already $label.", "${cap(what)} pehle se $label hai.")
    fun value(what: String, label: String) = t("${cap(what)} is $label.", "${cap(what)} $label hai.")
    fun carOnly(what: String) = t("Cockpit Lite doesn't read the car, so ${what.removePrefix("the ")} isn't something I can change here.",
        "Cockpit Lite gaadi ka data nahi padhta, isliye ${what.removePrefix("the ")} yahan nahi badal sakti.")
    fun noAdapter() = t("No Bluetooth adapter has been chosen yet. Pick one in Settings, under Connections.",
        "Abhi koi Bluetooth adapter chuna nahi gaya. Settings mein Connections mein chuniye.")
    fun noWake() = t("No wake phrase is on now: the steering key and the mic button still call me.",
        "Ab koi wake phrase on nahi hai: steering ka button aur mic button ab bhi mujhe bulate hain.")
    fun unknown() = t("I can't change that setting.", "Woh setting main nahi badal sakti.")
    fun didNotStick() = t("That setting didn't change. Try it in Settings.", "Setting nahi badli. Settings mein try kariye.")
}
