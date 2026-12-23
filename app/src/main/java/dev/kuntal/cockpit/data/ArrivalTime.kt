package dev.kuntal.cockpit.data

/**
 * The one door every arrival time the map shows or says goes through: the router's seconds left and the wall-clock time now in, the
 * seconds to show out. Today it is the router's own number ([ROUTER]); team home puts learned arrival times behind it in its own
 * files by setting [Navigator.arrival] (OpenNav's is a var), with no change to the screens or Meg's words.
 */
fun interface ArrivalTime {
    fun shown(routerS: Double, nowMs: Long): Double

    companion object {
        /** The router's seconds, as they are. */
        val ROUTER = ArrivalTime { routerS, _ -> routerS }
    }
}

/**
 * A guided trip that reached its destination ([Navigator.finished]), for learning how long trips really take. [routerS] is what the
 * router said at the start, [drivenS] the real seconds from that route to arriving, [startMs] the wall-clock start. The flags mark a
 * trip whose two numbers do not compare cleanly: [rerouted] (a new route on the way, a stop added or taken off, or a restart in the
 * middle), [stoppedLong] (the car stood still five minutes or more at once) and [simulated] (a fix came from a mock
 * location provider, or a test drive).
 */
data class GuidedTrip(
    val routerS: Double,
    val drivenS: Double,
    val startMs: Long,
    val rerouted: Boolean,
    val stoppedLong: Boolean,
    val simulated: Boolean,
)
