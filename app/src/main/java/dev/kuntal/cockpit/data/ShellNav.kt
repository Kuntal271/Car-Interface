package dev.kuntal.cockpit.data

/**
 * Where a request for a screen ends up: the dock, Home's tiles and Meg ("Hey Meg, open the radio") all come through here, so what
 * she says can follow what really happened. Pure, so the whole chain from her words to the screen is a JVM test (CoreDailyTest).
 *
 * Screen names are the shell's destinations (`Dest` names, any case) and Meg's screen keys (`Screens.SYNONYMS`): "maps" is the
 * cockpit's own map and music screen, "phone" is the cockpit's own Phone screen where the device can call, "radio" is the device's own
 * app; the in-app stand-ins only with Demo data on a device that has none (never for a real phone).
 */
object ShellNav {
    sealed interface Route {
        /** The cockpit shows this destination (a `Dest` name). */
        data class Show(val dest: String) : Route
        /** The device's own app was opened. */
        data class App(val what: String) : Route
        /** Nothing opened: the device has no such app and there is no stand-in. [what] is said as "No $what app found". */
        data class Missing(val what: String) : Route
        /** Not a screen this build has. */
        data object Unknown : Route
    }

    /**
     * Where [name] goes. [launch] opens the device's own app for "radio" and says whether it did (it is only called for that); [phone]:
     * the device can place calls; [destinations] are the shell's destination names.
     */
    fun route(name: String, demo: Boolean, destinations: List<String>, phone: Boolean = false, launch: (String) -> Boolean): Route {
        val key = name.trim().lowercase()
        return when (key) {
            "phone" -> if (phone) Route.Show("Phone") else realOrDemo("phone", demo, "PhoneDemo") { false }
            "radio", "radiodemo" -> realOrDemo("radio", demo, "RadioDemo", launch)
            "maps", "split" -> Route.Show("Split")              // the cockpit's own map and music; Google Maps navigates behind it
            else -> destinations.firstOrNull { it.equals(key, ignoreCase = true) && it !in NOT_ASKED_FOR }?.let { Route.Show(it) }
                ?: Route.Unknown
        }
    }

    private fun realOrDemo(what: String, demo: Boolean, standIn: String, launch: (String) -> Boolean): Route = when {
        launch(what) -> Route.App(what)
        demo -> Route.Show(standIn)
        else -> Route.Missing(what)
    }

    /** States the app enters by itself, never on request: "open boot" or "open standby" opens nothing. */
    private val NOT_ASKED_FOR = setOf("Boot", "Standby")

    /**
     * Meg's "louder" / "quieter" on the unit's own scale: [step] notches of a 30-step scale, scaled to [max], at least one notch.
     * Clamped to 0..[max] from [level] (a step past the end stays at the end).
     */
    fun stepped(level: Int, step: Int, max: Int): Int {
        if (max <= 0) return 0
        val scaled = Math.round(step * max / REFERENCE_STEPS).let { if (it == 0) step.coerceIn(-1, 1) else it }
        return (level + scaled).coerceIn(0, max)
    }

    private const val REFERENCE_STEPS = 30f
}
