package dev.kuntal.cockpit.testing

import dev.kuntal.cockpit.data.RouteRunning
import dev.kuntal.cockpit.ui.theme.OwnPictures

/**
 * What a device keeps for its one process but a JVM test run keeps across every test's Application, put back to a new process's
 * state (everyday "Five days", the two flakes of a long run):
 *  - [RouteRunning]: a route an earlier test guided held the car-link service in a later one ("without location nothing is held").
 *  - [OwnPictures]: read "once per process", so an earlier test's own picture stayed on a later test's Home (a white pixel at
 *    (8, 792) on Daylight). Reset to "not read yet", it reads the current Application's files again.
 * Called by [FreshViewModels.reset], which every host calls before it builds MainActivity.
 */
object FreshProcess {
    fun reset() {
        RouteRunning.on.value = false
        OwnPictures::class.java.getDeclaredField("held").apply { isAccessible = true }
            .let { f -> (f.get(OwnPictures) as kotlinx.coroutines.flow.MutableStateFlow<Any?>).value = null }
        dev.kuntal.cockpit.ui.theme.OwnLook.from(null)
    }
}
