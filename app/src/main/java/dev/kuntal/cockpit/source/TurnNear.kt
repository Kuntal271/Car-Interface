package dev.kuntal.cockpit.source

import android.content.Context
import dev.kuntal.cockpit.data.DriveReminders
import dev.kuntal.cockpit.data.NavState

/**
 * A turn is near: our own map's next turn or Google Maps' (its notification), within [DriveReminders.TURN_NEAR_M], whether the
 * directions are spoken or muted. Whatever Cockpit says on its own (car alerts, the speed and break reminders, Meg's timed reminders)
 * waits for it to be done. Never starts the map engine: with no map built, only Google Maps' turn counts.
 */
object TurnNear {
    fun now(ctx: Context): Boolean = ours(ctx) || google()

    /** Our own map, guiding, with its next turn this close (a muted voice changes nothing: the turn is the same). */
    fun ours(ctx: Context): Boolean {
        val g = OpenMaps.running(ctx)?.nav?.state?.value as? NavState.Guiding ?: return false
        return g.progress?.let { DriveReminders.nearTurnM(it.toNextM) } == true
    }

    /** Google Maps' next turn, as its navigation notification gives the distance. */
    fun google(): Boolean = DriveReminders.nearTurn(NavWatch.guide.value?.distance)
}
