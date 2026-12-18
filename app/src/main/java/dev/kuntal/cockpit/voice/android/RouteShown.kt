package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Replies

/**
 * The route to [place] is ready (team maps): when Android kept Cockpit behind another app ([MegEffects.behind]), the map shows a notice
 * to tap and she says so, or with notifications off, to open Cockpit, instead of "Starting navigation" over YouTube Music. Null: the
 * route is on screen and her planned reply stands.
 */
internal fun MegEffects.shown(place: String, r: Replies): String? {
    if (behind != place) return null
    behind = null
    val h = hostNow
    if (h == null || h.inFront) return null
    val title = Planner.titleCase(place)
    return if (h.navigator?.ready(place) == true) r.routeReadyTap(title) else r.routeReadyBehind(title)
}
