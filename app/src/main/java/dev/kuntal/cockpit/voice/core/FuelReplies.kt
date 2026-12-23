package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.FuelLogged
import dev.kuntal.cockpit.data.OdoBefore
import dev.kuntal.cockpit.data.OdoCheck
import dev.kuntal.cockpit.data.OdoRule
import java.util.Locale

/**
 * A fill-up by voice with an odometer reading, by the fuel form's own rule ([OdoRule]): a reading lower than the last fill's, or no
 * reading at all, is refused and she says why, with the last one; a jump too big to be a drive is asked about, as the form asks, and
 * a yes keeps it. What the log then answers ([FuelLogged]) is said as it is.
 */
class FuelReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    private fun km(n: Int) = String.format(Locale.US, "%,d km", n)

    fun plan(cmd: MegCommand.LogFuel, ctx: PlanContext): Outcome {
        val logged = Outcome.Done(
            listOf(Effect.LogFuel(cmd.litres, cmd.rupees, cmd.odoKm, cmd.jumpOk)), CarReplies(lang).logged(cmd.litres, cmd.rupees),
        )
        val odo = cmd.odoKm ?: return logged
        // the fuel form's rule with the fuel logged since the last reading, this fill's litres included (team car's OdoRule.before)
        val before = ctx.fuel()?.odo?.let { it.copy(litresSince = it.litresSince + cmd.litres) } ?: OdoBefore(null, 0.0, doubtful = false)
        val c = OdoRule.check(odo, before)
        val ask = when (c) {
            is OdoCheck.Jump -> t("That's ${km(c.byKm)} since the last fill-up. Log it at ${km(odo)}?",
                "Pichhle fill-up se ${km(c.byKm)} zyada hai. ${km(odo)} pe log karoon?")
            is OdoCheck.BelowDoubtful -> t("That's lower than the last fill-up's ${km(c.lastKm)}, but that one looked wrong. Log it at ${km(odo)}?",
                "Yeh pichhle fill-up ke ${km(c.lastKm)} se kam hai, par woh reading galat lag rahi thi. ${km(odo)} pe log karoon?")
            else -> null
        }
        return when {
            c == OdoCheck.Ok || cmd.jumpOk && ask != null -> logged
            ask != null -> Outcome.Ask(
                ask, Replies(lang).hintYesNo(), Question.Confirm(cmd.copy(jumpOk = true), t("Log it", "Haan, log karo"), t("Don't", "Rehne do")),
            )
            else -> Outcome.Say(refused(c, odo))
        }
    }

    /** Why a reading was refused; nothing is logged. */
    fun refused(c: OdoCheck, odo: Int?): String = when (c) {
        is OdoCheck.Lower -> t(
            "I haven't logged it: ${odo?.let(::km) ?: "that reading"} is lower than the last fill-up's ${km(c.lastKm)}, and an odometer only goes up.",
            "Log nahi kiya: ${odo?.let(::km) ?: "yeh reading"} pichhle fill-up ke ${km(c.lastKm)} se kam hai, aur odometer sirf badhta hai.",
        )
        is OdoCheck.Jump -> t(
            "I haven't logged it: that's ${km(c.byKm)} since the last fill-up. If it's right, say it again and I'll ask.",
            "Log nahi kiya: pichhle fill-up se ${km(c.byKm)} zyada hai. Sahi hai to phir boliye, main poochhungi.",
        )
        OdoCheck.OutOfRange -> t(
            "I haven't logged it: ${odo?.let(::km) ?: "that"} isn't an odometer reading.",
            "Log nahi kiya: ${odo?.let(::km) ?: "yeh"} odometer ki reading nahi hai.",
        )
        is OdoCheck.BelowDoubtful -> t(
            "I haven't logged it: that's lower than the last fill-up's ${km(c.lastKm)}. If it's right, say it again and I'll ask.",
            "Log nahi kiya: yeh pichhle fill-up ke ${km(c.lastKm)} se kam hai. Sahi hai to phir boliye, main poochhungi.",
        )
        OdoCheck.Ok -> ""
    }

    /** What to say instead of "Logged" when the log did not keep it; null when it did. */
    fun after(out: FuelLogged, odo: Int?, r: Replies): String? = when (out) {
        FuelLogged.Saved -> null
        FuelLogged.NotSaved -> r.failed("the fuel log")
        is FuelLogged.OdoRefused -> refused(out.check, odo)
    }
}
