package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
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
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import kotlin.random.Random

/** QA breaks for the Maps & music split screen: nonsense from the GPS, odd routes, and taps everywhere in every state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SplitScreenBreakTest {
    /**
     * One test running every case in turn: Compose's main-thread dispatcher outlives a Robolectric test, so a second test method in
     * the same class sees a screen that no longer recomposes (the film tests are one method each for the same reason).
     */
    @Test fun breaks() {
        nonsenseFixesDoNotHangOrCrashTheMap()
        oddRoutesDrawAndTapSafely()
        aDriveStartedElsewhereClosesTheSearch()
        aTapStormInEveryStateNeverThrowsAndEndAlwaysEnds()
        setDestinationAsksMegAndShowsWhereTheDriveGoes()
    }

    /** The owner's Set destination: one tap hands over to Meg; the drive she starts shows its destination and arrival time. */
    private fun setDestinationAsksMegAndShowsWhereTheDriveGoes() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.tap(24 + 16 + 130, 80 + 48)
        assertEquals(1, h.destinationAsked)
        // Meg heard a name with several matches: the list opens for a pick
        h.nav.search.value = PlaceSearch("toit", results = List(3) { SplitHost.TO.copy(name = "Toit $it") })
        h.idle(400)
        h.tap(24 + 16 + 200, 80 + 16 + 172 + 36)                              // the first place in the list
        assertEquals(listOf("go:Toit 0"), h.nav.calls.filter { it.startsWith("go:") })
        h.close()
    }

    private fun SplitHost.draw() {
        idle(100)
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
    }

    /** Fixes a broken GPS or a mock-location app can hand over: not places on the earth. The map must not hang or throw. */
    private fun nonsenseFixesDoNotHangOrCrashTheMap() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        for (f in listOf(
            GeoFix(12.97, 1e15, 90f, 10f), GeoFix(1e15, 77.6), GeoFix(Double.NaN, Double.NaN, Float.NaN, Float.NaN),
            GeoFix(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY), GeoFix(-1e300, 1e300, Float.POSITIVE_INFINITY, 1e30f),
        )) {
            h.fix.value = f
            h.draw()
            h.tap(420, 128)
            h.tap(700, 120)
        }
        h.close()
    }

    private fun oddRoutesDrawAndTapSafely() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        val one = Route(listOf(SplitHost.CAR.at), listOf(Step(5, Turn.Arrive, "")), 0.0, 0.0, SplitHost.TO)
        val none = Route(emptyList(), emptyList(), Double.NaN, Double.NaN, SplitHost.TO)
        val same = Route(List(5) { SplitHost.CAR.at }, listOf(Step(-3, Turn.UTurn, "x".repeat(5_000)), Step(99, Turn.Roundabout, "")), -1.0, 1e300, SplitHost.TO)
        val r = SplitHost.route()
        val alien = RouteProgress(segment = 400, alongM = Double.NaN, offM = -5.0, next = Step(400, Turn.SharpLeft, "🚗 इंदिरानगर"), toNextM = Double.POSITIVE_INFINITY, leftM = -1.0, leftS = 1e300)
        for (g in listOf(NavState.Guiding(one, null), NavState.Guiding(none, null, rerouting = true), NavState.Guiding(same, RouteProgress.of(same, SplitHost.CAR.at)), NavState.Guiding(r, alien, offline = true))) {
            h.nav.state.value = g
            h.draw()
            h.tap(60, 610)
        }
        h.close()
    }

    /** The search is open when Meg starts a drive by voice: the panel must give way to the drive, or End cannot be reached. */
    private fun aDriveStartedElsewhereClosesTheSearch() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        h.tap(420, 128)                                                          // Where to?
        assertEquals(listOf<String>(), h.nav.calls)
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        h.idle(1_000)
        h.idle(400)
        h.tapEnd()
        assertEquals(NavState.Idle, h.nav.state.value)
        h.close()
    }

    /**
     * End on the trip bar. Under a full parallel test run Robolectric's frames can lag the state change by more than any fixed idle,
     * so the tap is given a few chances, as a driver would tap again; the state must still end Idle.
     */
    private fun SplitHost.tapEnd() {
        repeat(END_TRIES) { if (nav.state.value != NavState.Idle) { idle(500); tap(END_X, END_Y) } }
    }

    private companion object {
        const val END_TRIES = 4
        const val END_X = 24 + 16 + 480 - 4 - 56                                 // the End button, at the right end of the trip bar
        const val END_Y = 80 + 592 + 28
    }

    private fun aTapStormInEveryStateNeverThrowsAndEndAlwaysEnds() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        val rnd = Random(11)
        val far = Destination("इंदिरानगर 🍺 ${"long ".repeat(60)}", "\n\t", LatLon(-33.9, 151.2))
        val states = listOf(
            NavState.Idle, NavState.Planning(SplitHost.TO), NavState.Planning(far, waitingForGps = true), NavState.Failed(far, NetFail.Offline),
            NavState.Failed(SplitHost.TO, NetFail.NotFound), NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at)),
            NavState.Guiding(r, null, rerouting = true), NavState.Arrived(far),
        )
        h.nav.recents.value = listOf(SplitHost.TO, far)
        for (s in states) {
            for (round in 0 until 40) {
                if (rnd.nextInt(6) == 0) h.nav.state.value = s
                when (rnd.nextInt(8)) {
                    0 -> h.fix.value = null
                    1 -> h.fix.value = SplitHost.CAR.copy(speedMps = rnd.nextFloat() * 30f)
                    2 -> h.night.value = !h.night.value
                    3 -> h.guide.value = if (h.guide.value == null) NavGuide("Turn left", "250 m", "12 min") else null
                    4 -> h.nav.search.value = PlaceSearch("x", results = List(rnd.nextInt(10)) { far })
                    else -> Unit
                }
                h.tap(rnd.nextInt(0, 1280), rnd.nextInt(0, 800))
            }
            h.draw()
        }
        // whatever the storm left, End on the trip pill ends the drive
        h.guide.value = null
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        h.idle(1_000)
        h.tapEnd()
        assertEquals(NavState.Idle, h.nav.state.value)
        h.close()
    }
}
