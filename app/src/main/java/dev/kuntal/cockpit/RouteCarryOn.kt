package dev.kuntal.cockpit

import android.app.Application
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.source.RouteNotice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A route under way when Android stopped Cockpit behind another app goes on when it brings the car-link service back, with no screen of
 * ours to do it: guided and spoken again, and said in a notice to tap, since Android may keep the GPS from an app it started behind
 * another until the driver opens it. With Cockpit in front ([inFront]) the screen takes the drive up itself (CockpitApp). Main thread.
 */
internal suspend fun carryOnRoute(app: Application, io: CoroutineDispatcher, inFront: () -> Boolean) {
    awaitClock()
    delay(SCREEN_FIRST_MS)
    // Google Maps guides: a route begun there since, or one ours could not end; either way the driver has one, and two would speak
    if (inFront() || NavWatch.route.value != 0) return
    val to = withContext(io) { OpenMaps.unfinished(app) } ?: return
    if (OpenMaps.of(app).carryOn() && !inFront()) RouteNotice.show(app, to.name, again = true)
}

/** Waits, five minutes at most, for a head unit's clock to be set after a power cut: how old a kept drive is, is told by it. */
internal suspend fun awaitClock() = repeat(CLOCK_TRIES) { if (!WallClock.plausible(System.currentTimeMillis())) delay(CLOCK_TRY_MS) }

/** Cockpit opened by hand comes to the front meanwhile, and its screen is first to take the drive up. */
private const val SCREEN_FIRST_MS = 3_000L
private const val CLOCK_TRIES = 30
private const val CLOCK_TRY_MS = 10_000L
