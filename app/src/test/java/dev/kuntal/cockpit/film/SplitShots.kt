package dev.kuntal.cockpit.film

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.ui.screens.SplitHost
import dev.kuntal.cockpit.ui.theme.MidnightPalette
import dev.kuntal.cockpit.ui.theme.night
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Every state of the Maps & music split screen as a picture, for design review: ./gradlew :app:testDebugUnitTest
 * --tests '*SplitShots*' -PphoneShot=<dir>. The map is the sketch (Robolectric cannot run MapLibre's GPU view).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SplitShots {
    private val dir = System.getProperty("phoneShot").orEmpty()

    private fun shoot(name: String, host: SplitHost = SplitHost(media = MockMediaSource()), setup: SplitHost.() -> Unit) {
        host.setup()
        host.idle(300)
        host.shot(dir, name)
        host.close()
    }

    @Test fun shots() {
        assumeTrue(dir.isNotEmpty())
        shoot("01-no-permission", SplitHost(allowed = false)) { }
        shoot("02-idle-no-fix") { }
        shoot("03-idle-fix") { fix.value = SplitHost.CAR.copy(speedMps = 0f) }
        shoot("04-search-empty") { fix.value = SplitHost.CAR.copy(speedMps = 0f); tap(420, 128) }
        shoot("05-search-recents-driving") {
            fix.value = SplitHost.CAR
            nav.recents.value = listOf(SplitHost.TO, Destination("Home", "HSR Layout, Bengaluru", LatLon(12.91, 77.64)))
            tap(420, 128)
        }
        shoot("06-search-results") {
            fix.value = SplitHost.CAR.copy(speedMps = 0f)
            tap(420, 128)
            nav.search.value = PlaceSearch("Indiranagar", results = (1..6).map { Destination("Indiranagar $it with a very long name that goes on", "Jogpalya, Bengaluru Central City Corporation, Bengaluru", LatLon(12.97 + it * 0.01, 77.64)) })
        }
        shoot("07-planning") { fix.value = SplitHost.CAR; nav.state.value = NavState.Planning(SplitHost.TO) }
        shoot("08-failed") { fix.value = SplitHost.CAR; nav.state.value = NavState.Failed(SplitHost.TO, NetFail.Server) }
        val r = SplitHost.route()
        shoot("09-guiding") { fix.value = SplitHost.CAR; nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at)) }
        shoot("10-rerouting") { fix.value = SplitHost.CAR; nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at), rerouting = true) }
        shoot("11-offline-reroute") { fix.value = SplitHost.CAR; nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at), offline = true) }
        shoot("12-arrived") { fix.value = SplitHost.CAR.copy(speedMps = 0f); nav.state.value = NavState.Arrived(SplitHost.TO) }
        shoot("13-google") {
            fix.value = SplitHost.CAR
            guide.value = NavGuide("Turn left onto 100 Feet Road", "250 m", "12 min · 4.5 km · 21:41")
        }
        shoot("14-midnight-night-guiding", SplitHost(palette = MidnightPalette.night(), media = MockMediaSource())) {
            night.value = true
            fix.value = SplitHost.CAR; nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        }
        shoot("15-no-media", SplitHost()) { fix.value = SplitHost.CAR }
        shoot("16-google-with-our-route-paused") {
            fix.value = SplitHost.CAR
            nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
            guide.value = NavGuide("Turn left onto 100 Feet Road", "250 m", "12 min · 4.5 km · 21:41")
        }
        shoot("17-then-right") {
            // the left at point 20 is followed ~65 m later by a right: the card says so
            val close = r.let { Route(it.points, it.steps.take(2) + Step(21, Turn.Right, "Turn right onto CMH Road") + it.steps.last(), it.distanceM, it.durationS, it.to) }
            fix.value = SplitHost.CAR
            nav.state.value = NavState.Guiding(close, RouteProgress.of(close, SplitHost.CAR.at))
        }
        shoot("18-google-no-arrow-image") {
            fix.value = SplitHost.CAR
            guide.value = NavGuide("Keep right at the fork onto NH 44", "1.2 km", null)
        }
    }
}
