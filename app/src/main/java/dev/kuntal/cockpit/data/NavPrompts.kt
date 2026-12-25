package dev.kuntal.cockpit.data

import kotlin.math.max

/**
 * What the open navigation says out loud, and when: fed every [NavState] the navigator publishes (with the car's speed), it answers
 * the line to speak now, or null for silence. Pure and stateful: one per voice.
 *
 * Each manoeuvre is announced in up to three bands (far, near, now), each said at most once. The bands are distances that grow with
 * speed, so the driver always gets about the same number of seconds of warning. A band is only ever said going forward: GPS jitter
 * that moves the car a few metres back, or back onto a step it already passed, never repeats a line. A GPS gap that skips a band or a
 * whole step just says the band the car is in now; stale lines about a turn already behind are worse than none.
 *
 * Rerouting is not narrated (the card shows it, and off the route the old instructions are wrong): the voice goes quiet and says
 * "New route" once the router answers. Planning and failures stay silent, apart from one line when guiding starts.
 */
class NavPrompts {
    /** The time left that is said, from the router's seconds: the navigator's [ArrivalTime] at the time now (NavVoice sets it). */
    var arrival: (Double) -> Double = { it }

    /** Whether to speak in Hinglish now ([NavHinglish]): the driver's language and a Hindi voice on the unit (NavVoice decides). */
    var hinglish: () -> Boolean = { false }

    private enum class Band { None, Far, Near, Now }

    private var route: Route? = null
    private var stepAt = -1                 // the point index of the step being announced: steps before it are done
    private var said = Band.None
    private var arrived = false
    /** "A new route needs a signal" was said for this time off the route with no network; said again only after it ended. */
    private var toldSignal = false
    /** The last line was the "now" band (the turn is seconds away): it may cut into Meg (data/AudioArbiter.kt). */
    var lastWasNow = false
        private set
    /** The step being announced (its point index; -1 before any): a waiting prompt whose step has moved on is stale. */
    val step: Int get() = stepAt

    /** The line to say for [state], or null. [speedMps] is the GPS speed (null when unknown); [miles] says feet and miles. */
    fun on(state: NavState, speedMps: Double?, miles: Boolean = false): String? {
        // Only a turn line in the "now" band is urgent: an arrival or "New route" after one must not cut into Meg as well.
        lastWasNow = false
        return when (state) {
            is NavState.Guiding -> guiding(state, speedMps, miles)
            is NavState.Arrived -> if (arrived) null else { forget(); arrived = true; if (hinglish()) NavHinglish.ARRIVED else ARRIVED }
            else -> { forget(); null }
        }
    }

    private fun forget() { route = null; stepAt = -1; said = Band.None; arrived = false; toldSignal = false }

    private fun guiding(s: NavState.Guiding, speedMps: Double?, miles: Boolean): String? {
        arrived = false
        val opening = when {
            s.route === route -> null
            route == null -> start(s)
            else -> if (hinglish()) NavHinglish.NEW_ROUTE else NEW_ROUTE     // a reroute came back: the old route's bands mean nothing now
        }
        if (s.route !== route) { route = s.route; stepAt = -1; said = Band.None }
        val p = s.progress
        // Off the road (before the navigator notices, or while it asks for a new route) the old turns would send the driver wrong.
        val turn = if (s.rerouting || p == null || !(p.offM <= RouteProgress.OFF_ROUTE_M)) null else turn(s.route, p, speedMps, miles)
        return listOfNotNull(opening, signal(s, p) ?: turn).joinToString(". ").ifEmpty { null }
    }

    /** Off the route with no network (item 17: a route kept across a restart, or a tunnel): once, that a new route needs a signal. */
    private fun signal(s: NavState.Guiding, p: RouteProgress?): String? {
        val lost = s.offline && p != null && p.offM > RouteProgress.OFF_ROUTE_M
        val say = lost && !toldSignal
        if (s.offline) toldSignal = toldSignal || lost else toldSignal = false     // back on the network: may be said again later
        return (if (hinglish()) NavHinglish.NEEDS_SIGNAL else NEEDS_SIGNAL).takeIf { say }
    }

    private fun start(s: NavState.Guiding): String {
        val secs = arrival(s.progress?.leftS ?: s.route.durationS)
        if (hinglish()) return NavHinglish.start(s.route.to.name, NavHinglish.duration(secs))
        val left = spokenDuration(secs)
        return "Starting route to ${s.route.to.name.trim()}" + if (left.isEmpty()) "" else ", $left"
    }

    private fun turn(r: Route, p: RouteProgress, speedMps: Double?, miles: Boolean): String? {
        val step = p.next ?: return null
        if (step.pointIndex < stepAt) return null          // jitter back onto a step already passed: it was said
        if (step.pointIndex > stepAt) { stepAt = step.pointIndex; said = Band.None }
        val band = band(step, p.toNextM, speedMps)
        if (band <= said) return null
        said = band
        lastWasNow = band == Band.Now
        val h = hinglish()
        val line = say(r, step)
        val what = when {
            band == Band.Now -> line
            h -> NavHinglish.inDistance(NavHinglish.distance(p.toNextM, miles), line)
            else -> "In ${spokenDistance(p.toNextM, miles)}, ${lowerFirst(line)}"
        }
        return what + then(r, step)?.let { if (h) NavHinglish.then(say(r, it)) else ", then ${lowerFirst(say(r, it))}" }.orEmpty()
    }

    /** The band the car is in, [d] metres before [step], at [speedMps]. */
    private fun band(step: Step, d: Double, speedMps: Double?): Band {
        val v = speedMps?.takeIf { it.isFinite() && it > 0 } ?: TOWN_MPS
        val now = max(NOW_MIN_M, v * NOW_S)
        val near = max(NEAR_MIN_M, v * NEAR_S)
        val far = if (v >= HIGHWAY_MPS) FAR_HIGHWAY_M else FAR_TOWN_M
        val b = when {
            d <= now -> Band.Now
            d <= near -> Band.Near
            // Just outside the near band the far line would be followed by the near one seconds later: wait for the near one.
            d <= far && d > near * FAR_GAP -> Band.Far
            else -> Band.None
        }
        return when (step.turn) {
            Turn.Arrive -> minOf(b, Band.Near)               // arriving itself is said by the Arrived state
            Turn.Straight -> if (b == Band.Far) Band.None else minOf(b, Band.Near)   // carrying on needs one reminder, not three
            else -> b
        }
    }

    /** The step right after [step], when it comes so soon that the driver must know it before the first turn. */
    private fun then(r: Route, step: Step): Step? {
        val after = r.steps.getOrNull(r.steps.indexOf(step) + 1) ?: return null
        val gap = alongAt(r, after) - alongAt(r, step)
        return after.takeIf { gap in 0.0..THEN_M }
    }

    private fun alongAt(r: Route, s: Step) = r.along.getOrElse(s.pointIndex.coerceIn(0, r.along.size - 1)) { 0.0 }

    /** The instruction as a sentence of its own. An arrival says where the destination is, not "You have arrived" too early. */
    private fun say(r: Route, s: Step): String {
        if (hinglish()) return NavHinglish.say(s, r.stops.firstOrNull { it.pointIndex == s.pointIndex }?.let { r.arrivalName(s) })
        if (s.turn != Turn.Arrive) return s.instruction
        // a stop on the way is named: "HP Petrol is ahead", never the destination 2 km early (drive finding 51)
        if (r.stops.any { it.pointIndex == s.pointIndex }) return "${r.arrivalName(s)} is ahead"
        return if (s.instruction.startsWith(DESTINATION)) s.instruction else "$DESTINATION is ahead"
    }

    companion object {
        const val ARRIVED = "You have arrived"
        const val NEW_ROUTE = "New route"
        const val NEEDS_SIGNAL = "Off the route. A new route needs a signal"
        /** Our route started, but Google Maps' own could not be ended from here. */
        const val GOOGLE_TOO = "Google Maps is still guiding too. End its route in Google Maps"
        private const val DESTINATION = "Your destination"
        private const val TOWN_MPS = 13.9               // 50 km/h when the GPS gives no speed
        private const val HIGHWAY_MPS = 19.4            // 70 km/h and faster: the far line comes a full kilometre ahead
        private const val FAR_TOWN_M = 500.0
        private const val FAR_HIGHWAY_M = 1000.0
        private const val FAR_GAP = 1.5
        private const val NEAR_S = 11.0                 // about eleven seconds of warning before the turn
        private const val NEAR_MIN_M = 150.0
        private const val NOW_S = 4.0                   // GPS fixes come once a second: the "now" line must not fall between two
        private const val NOW_MIN_M = 40.0
        private const val THEN_M = 100.0

        /** "300 metres", "1.2 kilometres", "1 kilometre", "400 feet", "half a mile", "12 miles": [RouteWords.distance] read aloud. */
        fun spokenDistance(m: Double, miles: Boolean = false): String {
            val parts = RouteWords.distance(m, miles).split(' ')
            val num = parts[0].removeSuffix(".0")
            val unit = parts.getOrElse(1) { "" }
            if (unit == "mi" && num == "0.5") return "half a mile"
            val one = num == "1"
            val word = when (unit) {
                "km" -> if (one) "kilometre" else "kilometres"
                "mi" -> if (one) "mile" else "miles"
                "ft" -> "feet"
                else -> "metres"
            }
            return "$num $word"
        }

        /** "23 minutes", "1 hour 5 minutes", "2 hours": [RouteWords.duration] read aloud; empty for nonsense. */
        /** "Shell Indiranagar reached. On to 100 Feet Road." */
        fun reached(n: StopNote.Reached): String = "${n.place.name.trim()} reached. On to ${n.next.trim()}."

        fun spokenDuration(s: Double): String = RouteWords.duration(s).split(' ').chunked(2).filter { it.size == 2 }.joinToString(" ") { (n, u) ->
            val word = if (u == "h") "hour" else "minute"
            if (n == "1") "$n $word" else "$n ${word}s"
        }
    }
}

private fun lowerFirst(s: String) = s.replaceFirstChar { it.lowercaseChar() }
