package dev.kuntal.cockpit.data

/**
 * The next turn as the status bar shows it on every screen but Maps (night findings S12, S15): it used to disappear as soon as the
 * driver left the map. Google Maps' own turn while it guides, else our map's. Null with no route. Pure.
 * With our own route and no GPS for a while (a tunnel) the last distance is old, so "GPS lost" stands in its place.
 */
data class TurnLine(val turn: Turn?, val distance: String?, val words: String) {
    companion object {
        fun of(nav: NavState?, guide: NavGuide?, miles: Boolean, lost: Boolean = false): TurnLine? {
            if (guide != null) return TurnLine(guide.turn, guide.distance, guide.instruction)
            val g = nav as? NavState.Guiding ?: return null
            val p = g.progress
            val next = p?.next
            fun far(m: Double) = if (lost) GPS_LOST else RouteWords.distance(m, miles)
            return when {
                p == null -> TurnLine(null, null, "To ${g.route.to.name}")
                next == null -> TurnLine(Turn.Arrive, far(p.leftM), g.route.to.name)
                else -> TurnLine(next.turn, far(p.toNextM), next.instruction)
            }
        }

        const val GPS_LOST = "GPS lost"
    }
}
