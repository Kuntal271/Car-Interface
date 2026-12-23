package dev.kuntal.cockpit.data

/**
 * The one door every arrival time the map shows or says goes through: the router's seconds left and the wall-clock time now in, the
 * seconds to show out. [ROUTER] is the router's own number; the app sets the driver's own drive times
 * ([DriveTimes]) as [Navigator.arrival], so the screen, Meg and the spoken directions always give the same time.
 */
fun interface ArrivalTime {
    fun shown(routerS: Double, nowMs: Long): Double

    companion object {
        /** The router's seconds, as they are. */
        val ROUTER = ArrivalTime { routerS, _ -> routerS }
    }
}
