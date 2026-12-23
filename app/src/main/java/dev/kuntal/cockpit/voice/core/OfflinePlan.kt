package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.KeepAsk

/**
 * "Keep this area" by voice (backlog 17): the same question as the map's button, the size first, then a spoken or touched yes; no,
 * or no answer, starts nothing. With no map on screen, or no map engine, she says so. Works while our own map guides, when the
 * button is hidden.
 */
internal object OfflinePlan {
    fun keep(cmd: MegCommand.Cockpit, ctx: PlanContext): Outcome {
        val r = OfflineReplies(ctx.lang)
        return when (val a = ctx.keepArea()) {
            null -> Outcome.Say(r.noEngine())
            is KeepAsk.Refused -> Outcome.Say(a.says)
            is KeepAsk.Confirm -> Outcome.Ask(a.says, Replies(ctx.lang).hintYesNo(),
                Question.Confirm(cmd.copy(confirmed = true), if (a.mobile) "Use mobile data" else "Keep it", "Not now"))
        }
    }
}

/** Her words around keeping an area that the rules (data/OfflineAreas.kt) do not already say. */
class OfflineReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    fun noEngine() = t("Keeping a map area needs the map, which this unit can't draw.", "Map area rakhne ke liye map chahiye, jo yeh unit nahi dikha sakta.")
    /** What came of the act behind her yes. */
    fun said(did: CockpitDid) = when (did) {
        is CockpitDid.Done -> t("Keeping it. The map's button shows how far it's got.", "Rakh rahi hoon. Map ka button batata hai kitna hua.")
        CockpitDid.NotHere -> noEngine()
        else -> t("The map moved or the connection changed, so I didn't start it. Ask me again.",
            "Map hil gaya ya connection badal gaya, isliye shuru nahi kiya. Phir se boliye.")
    }
    fun openMap() = t("Open the map first: I keep the area it shows.", "Pehle map kholiye: jo area dikhega wahi rakhungi.")
}
