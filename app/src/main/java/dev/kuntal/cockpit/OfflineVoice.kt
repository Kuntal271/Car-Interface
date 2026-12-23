package dev.kuntal.cockpit

import dev.kuntal.cockpit.data.KeepAsk
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineWords
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.OfflineReplies
import java.time.ZoneId

/**
 * Meg's "keep this area" (backlog 17), the same rules as the map's button: asked about first ([ask], while she plans), started on the
 * yes ([keep], when the act runs). Only with the map on screen: the area kept is the one the driver sees.
 */
internal object OfflineVoice {
    /** The question for the area on screen, or why not; null where there is no map engine. */
    fun ask(onMap: Boolean): KeepAsk? {
        val k = OfflineHub.keeper() ?: return null
        return if (!onMap) KeepAsk.Refused(OfflineReplies(Lang.En).openMap()) else k.ask(OfflineHub.shown())
    }

    /** The driver said yes: the area on screen now is kept, if it still can be (the same checks again: the map may have moved). */
    fun keep(onMap: Boolean): CockpitDid {
        val k = OfflineHub.keeper() ?: return CockpitDid.NotHere
        val a = if (onMap) k.ask(OfflineHub.shown()) else null
        if (a !is KeepAsk.Confirm) return CockpitDid.Nothing
        k.keep(a, OfflineWords.name(System.currentTimeMillis(), ZoneId.systemDefault()))
        return CockpitDid.Done()
    }
}
