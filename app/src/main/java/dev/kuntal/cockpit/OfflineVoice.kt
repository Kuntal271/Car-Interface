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
    /** Her last question was about mobile data: only then does a yes allow it. */
    @Volatile private var askedMobile = false

    /**
     * The question for the area on screen, or why not; null where there is no map engine. Asked while she plans, off the main thread:
     * with no map on screen the engine is not touched, as it must be started on the main thread (the map's screen does that).
     */
    fun ask(onMap: Boolean): KeepAsk? {
        if (!onMap) return KeepAsk.Refused(OfflineReplies(Lang.En).openMap())
        val k = OfflineHub.keeper() ?: return null
        return k.ask(OfflineHub.shown()).also { askedMobile = it is KeepAsk.Confirm && it.mobile }
    }

    /** The driver said yes: the area on screen now is kept, if it still can be (the same checks again: the map may have moved). */
    fun keep(onMap: Boolean): CockpitDid {
        val k = OfflineHub.keeper() ?: return CockpitDid.NotHere
        val a = if (onMap) k.ask(OfflineHub.shown()) else null
        // the Wi-Fi went between the question and the yes: that yes was not to mobile data
        if (a !is KeepAsk.Confirm || (a.mobile && !askedMobile)) return CockpitDid.Nothing
        k.keep(a, OfflineWords.name(System.currentTimeMillis(), ZoneId.systemDefault()))
        return CockpitDid.Done()
    }
}
