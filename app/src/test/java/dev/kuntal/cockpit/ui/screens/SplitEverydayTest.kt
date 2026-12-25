package dev.kuntal.cockpit.ui.screens

import android.view.inputmethod.EditorInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.SpeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * The map's everyday journeys by touch, as the driver does them (docs/teams/maps-daily.md): typed search and a pick, zoom and
 * Recentre, the location cards, Google Maps' card. What the screen shows must match what happened.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SplitEverydayTest {
    /** One method for every case: see SplitScreenBreakTest. */
    @Test fun everyday() {
        typeSearchAndPickWhileParked()
        zoomAndRecentre()
        noPermissionAsksAndLocationOffOpensSettings()
        googleMapsCardOpensGoogleMaps()
        endEndsTheDriveAndTheTopBarComesBack()
        homeIsSetFromARecentDrivenToByOneTapAndRemoved()
        theSpeedIsOnTheMapAndADashWhenUnknown()
        theWholeRouteButtonShowsItAndFollowingComesBackBySelf()
        theStopsShowAboveTheTripBarAndATouchTakesOneOff()
        theLanesShowUnderTheTurnWhereTheRouterKnowsThem()
        homeIsOneTapOnTheIdleMap()
        theSearchLocksByTheSpeedOnTheMapAndNeverRaisesTheKeyboardByItself()
        offlineTheRecentPlacesItPromisesAreThere()
        theWholeRouteEndsWithRecentreItsOwnTimeOrTheVisit()
        theRoadAheadShowsWhileTheMapIsStillBeingBuilt()
    }

    /** A tunnel at 60 with an adapter: the GPS fix grows old, the car does not stop. Slowing down gives the field back, without the keyboard. */
    private fun theSearchLocksByTheSpeedOnTheMapAndNeverRaisesTheKeyboardByItself() {
        val h = SplitHost(media = MockMediaSource())
        fun at(kmh: Double) { h.speed = SpeedRead(kmh, SpeedSource.CAR); h.speedChanged(); h.idle(300) }
        h.fix.value = SplitHost.CAR.copy(speedMps = 16f, atMs = android.os.SystemClock.elapsedRealtime())
        at(60.0)
        h.tapUntil(WHERE_X, WHERE_Y) { h.fieldFocused() != null }
        assertTrue("${h.texts()}", "Pull over to type" in h.texts())
        h.idle(20_000)                                                            // no fix in the tunnel
        assertTrue("${h.texts()}", "Pull over to type" in h.texts())
        h.tap(FIELD_X, FIELD_Y)                                                   // a tap on the locked field must not wait for the unlock
        assertEquals("the locked field took the focus", false, h.fieldFocused())
        at(5.0)
        assertTrue("${h.texts()}", "Search a place or address" in h.texts())
        assertEquals("the keyboard came up by itself", false, h.fieldFocused())
        h.tapUntil(FIELD_X, FIELD_Y) { h.fieldFocused() == true }                 // the driver's own tap
        assertEquals(true, h.fieldFocused())
        at(60.0)
        assertEquals(false, h.fieldFocused())
        h.close()
    }

    /** No internet: the places driven to before are listed under the message, a tap drives there; with none, none are promised. */
    private fun offlineTheRecentPlacesItPromisesAreThere() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        h.tapUntil(WHERE_X, WHERE_Y) { h.fieldFocused() != null }
        h.nav.search.value = PlaceSearch("Orion Mall", failed = NetFail.Offline)
        h.waitFor { "Try again" in h.texts() }
        assertTrue("${h.texts()}", "No internet connection. Search needs it." in h.texts())
        h.nav.recents.value = List(4) { Destination("Place $it", "Bengaluru", LatLon(12.93 + it * 1e-2, 77.62)) }
        h.waitFor { "Recent" in h.texts() }
        assertTrue("${h.texts()}", "No internet connection. Recent places still work." in h.texts() && "Try again" in h.texts())
        assertEquals("what fits under it", listOf("Place 0", "Place 1", "Place 2"), h.texts().filter { it.startsWith("Place ") })
        h.tapUntil(ROW_X, FAILED_RECENT_Y) { h.nav.calls.any { it.startsWith("go:") } }
        assertEquals(listOf("go:Place 0"), h.nav.calls.filter { it.startsWith("go:") })
        h.nav.search.value = PlaceSearch("Orion Mall", failed = NetFail.NotFound)
        h.tapUntil(WHERE_X, WHERE_Y) { h.fieldFocused() != null }
        h.waitFor { h.texts().any { it.startsWith("Nothing found") } }
        assertTrue("${h.texts()}", h.texts().any { it.startsWith("Nothing found") })
        assertTrue("a place not found is another matter: ${h.texts()}", h.texts().none { it.startsWith("Place ") })
        h.close()
    }

    /** Recentre ends it, its own 12 s do (not the 10 s of a dragged map), and so does leaving the map. */
    private fun theWholeRouteEndsWithRecentreItsOwnTimeOrTheVisit() {
        val h = SplitHost(media = MockMediaSource())
        val c = h.map.camera
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(SplitHost.route(), null)
        h.idle(300)
        c.showWhole(h.nav.state.value)
        h.tapUntil(RECENTRE_X, RECENTRE_Y) { c.follow }
        assertTrue("Recentre is all of it", !c.whole && c.follow)
        c.showWhole(h.nav.state.value)
        h.idle(100)
        h.idle(10_500)
        assertTrue("cut short by the dragged map's rule", c.whole && !c.follow)
        h.idle(2_000)
        assertTrue(!c.whole && c.follow)
        c.showWhole(h.nav.state.value)
        h.idle(300)
        h.activity.setContent { }                                                 // to Media
        h.idle(300)
        assertFalse("the next visit would open on the whole route", c.whole)
        h.close()
    }

    /** The map is built anew at every visit: on a guided drive the drawn road shows until it is there, and goes once it is. */
    private fun theRoadAheadShowsWhileTheMapIsStillBeingBuilt() {
        val blank = object : MapSurface {
            @Composable override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) = Unit
        }
        val h = SplitHost(media = MockMediaSource(), surface = blank)
        fun colours(): Int {
            h.idle(300)
            val v = h.activity.window.decorView
            val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
            return (0 until 300).map { b.getPixel(MAP_CLEAR_X + it, MAP_CLEAR_Y) }.distinct().size
        }
        h.fix.value = SplitHost.CAR
        h.idle(300)
        assertEquals("idle, the map just takes its moment", 1, colours())
        val r = SplitHost.route()
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        assertTrue("guided over an empty map", colours() > 1)
        h.map.camera.status = MapStatus.Ready
        assertEquals("the real map is there", 1, colours())
        h.close()
    }

    /** Night review M9: a saved Home is on the idle map itself, one tap to drive there; with nothing saved, no row. */
    private fun homeIsOneTapOnTheIdleMap() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.idle(500)
        assertTrue("${h.descriptions()}", h.descriptions().none { it.startsWith("Drive to") })
        val home = Destination("Home", "Indiranagar", LatLon(12.97, 77.64))
        h.nav.saved.value = dev.kuntal.cockpit.data.SavedPlaces(home = home)
        h.idle(500)
        h.tapUntil(24 + 16 + 16 + 340, 80 + 16 + 64 + 8 + 28) { h.nav.calls.contains("go:Home") }
        assertTrue("${h.nav.calls}", h.nav.calls.contains("go:Home"))
        h.close()
    }

    /** Item 18: 300 m before a junction with a lane not for the route, the turn card grows a row: three bright, one faint. */
    private fun theLanesShowUnderTheTurnWhereTheRouterKnowsThem() {
        val h = SplitHost(media = MockMediaSource())
        val body = requireNotNull(javaClass.classLoader!!.getResource("maps/blr/osrm_phoenix.json")).readText()
        val rec = dev.kuntal.cockpit.source.OpenRoute.parseRoute(body, Destination("Phoenix Marketcity", "", LatLon(12.9976, 77.6966)))!!
        // MADE UP from the recording: a left-turn lane the route cannot take, before the three that go its way (the router's own
        // junctions there have every lane for the route, which shows nothing)
        val spot = rec.lanes.first().let { it.copy(lanes = listOf(dev.kuntal.cockpit.data.RoadLane(listOf("left"), false)) + it.lanes) }
        val r = dev.kuntal.cockpit.data.Route(rec.points, rec.steps, rec.distanceM, rec.durationS, rec.to, rec.stops, listOf(spot))
        fun at(metres: Double) = r.points[r.along.indices.last { r.along[it] <= r.along[spot.pointIndex] - metres }]
        val near = at(300.0)
        h.fix.value = dev.kuntal.cockpit.data.GeoFix(near.lat, near.lon)
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, near))
        h.idle(500)
        h.shot(SHOTS, "lanes")
        val lanes = h.descriptions().filter { it.contains("Lane: ") }
        assertEquals("${h.descriptions()}", listOf("Other lane: left", "Lane: straight", "Lane: straight", "Lane: straight or right"),
            h.descriptions().filter { it.contains("ane: ") })
        assertEquals(3, lanes.size)
        val far = at(1_800.0)
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, far))
        h.idle(500)
        assertTrue("${h.descriptions()}", h.descriptions().none { it.contains("Lane") })
        h.close()
    }

    /** Item 14: the stops left, in order, above the trip bar; the cross on one takes that one off and the others stay. */
    private fun theStopsShowAboveTheTripBarAndATouchTakesOneOff() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        val book = FakeStops("Shell Indiranagar", "Toit")
        h.nav.book = book
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        h.idle(500)
        h.tapUntil(CROSS_X, STOPS_BOTTOM - 28) { book.removed.isNotEmpty() }                     // the second (lower) chip's cross
        assertEquals(listOf(1), book.removed)
        assertEquals(listOf("Shell Indiranagar"), book.list.value.map { it.name })
        assertTrue("the drive goes on", h.nav.state.value is NavState.Guiding)
        h.idle(300)
        h.tapUntil(CROSS_X, STOPS_BOTTOM - 28) { book.removed.size == 2 }                         // the one left moved down
        assertEquals(listOf(1, 0), book.removed)
        h.close()
    }

    /** The whole-route button while guided: one tap shows the route, another follows the car; after 12 s it follows by itself. */
    private fun theWholeRouteButtonShowsItAndFollowingComesBackBySelf() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(SplitHost.route(), null)
        h.idle(300)
        assertTrue(h.descriptions().toString(), "Whole route" in h.descriptions())
        h.tapUntil(WHOLE_X, BTN_Y) { h.map.camera.whole }
        assertTrue(h.map.camera.whole && !h.map.camera.follow)
        h.tapUntil(WHOLE_X, BTN_Y) { !h.map.camera.whole }
        assertTrue(h.map.camera.follow)
        h.map.camera.showWhole(h.nav.state.value)
        h.idle(300)
        h.idle(WHOLE_MS + 500)
        assertTrue("following again by itself", !h.map.camera.whole && h.map.camera.follow)
        h.close()
    }

    /** Item 3: the speed, large, bottom left: the GPS's or the adapter's, never the simulator's, 0 for a standstill's jitter. */
    private fun theSpeedIsOnTheMapAndADashWhenUnknown() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        fun shows(r: SpeedRead): String {
            h.speed = r
            h.speedChanged()
            h.idle(300)
            return h.descriptions().single { it.startsWith("Speed") }
        }
        assertEquals("Speed 42 km/h", shows(SpeedRead(41.6, SpeedSource.GPS)))
        assertEquals("Speed 35 km/h", shows(SpeedRead(35.0, SpeedSource.CAR)))
        assertEquals("a simulator's speed on a real map would be false", "Speed unknown", shows(SpeedRead(60.0, SpeedSource.SIMULATED)))
        assertEquals("Speed 0 km/h", shows(SpeedRead(2.2, SpeedSource.GPS)))
        assertEquals("Speed unknown", shows(SpeedRead(null, SpeedSource.NONE)))
        // an adapter's reading changes with no GPS fix: the once-a-second read still picks it up
        h.speed = SpeedRead(50.0, SpeedSource.CAR)
        // the read comes on a real-time second (kotlinx's own delay thread), so the test waits in real time too, at most 3 s
        repeat(30) { if (h.descriptions().none { it == "Speed 50 km/h" }) { Thread.sleep(100); h.idle(100) } }
        assertEquals("Speed 50 km/h", h.descriptions().single { it.startsWith("Speed") })
        h.close()
    }

    /**
     * Item 1, by touch: "Set home" the first time, a recent place tapped saves it (no drive), the Home button then drives there in one
     * tap, and Edit > Remove takes it away again.
     */
    private fun homeIsSetFromARecentDrivenToByOneTapAndRemoved() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        val flat = Destination("Koramangala 5th Block", "Bengaluru", LatLon(12.9352, 77.6245))
        h.nav.recents.value = listOf(flat)
        h.tap(WHERE_X, WHERE_Y)
        h.tap(SET_HOME_X, SAVED_Y)
        h.idle(300)
        h.tapUntil(ROW_X, FIRST_RECENT_Y) { h.nav.calls.any { it.startsWith("save:") } }
        assertEquals(listOf("save:Home:Koramangala 5th Block"), h.nav.calls.filter { it.startsWith("save:") })
        assertTrue("saving is not a drive: ${h.nav.calls}", h.nav.calls.none { it.startsWith("go:") })
        h.idle(300)
        h.tapUntil(HOME_PILL_X, SAVED_Y) { h.nav.calls.any { it.startsWith("go:") } }
        assertEquals(listOf("go:Koramangala 5th Block"), h.nav.calls.filter { it.startsWith("go:") })
        h.tap(WHERE_X, WHERE_Y)                                                    // the search again
        h.idle(300)
        h.tap(HOME_EDIT_X, SAVED_Y)
        h.idle(300)
        h.tapUntil(REMOVE_X, SAVED_Y) { h.nav.saved.value.home == null }
        assertEquals("save:Home:null", h.nav.calls.last { it.startsWith("save:") })
        h.close()
    }

    private fun SplitHost.type(text: String) {
        idle(300)
        if (activity.window.decorView.findFocus() == null) tap(FIELD_X, FIELD_Y)
        val v = requireNotNull(activity.window.decorView.findFocus()) { "nothing has focus" }
        requireNotNull(v.onCreateInputConnection(EditorInfo())).commitText(text, 1)
        idle(300)
    }

    /** Parked: Where to?, type, Search, the list, one tap: the drive starts to that place. */
    private fun typeSearchAndPickWhileParked() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        h.tap(WHERE_X, WHERE_Y)
        h.type("Orion Mall")
        h.tapUntil(SEARCH_X, SEARCH_Y) { "find:Orion Mall" in h.nav.calls }
        assertTrue(h.nav.calls.toString(), "find:Orion Mall" in h.nav.calls)
        h.nav.search.value = PlaceSearch(
            "Orion Mall",
            results = listOf(Destination("Orion Mall", "Brigade Gateway, Rajajinagar", LatLon(13.0109, 77.5552)), Destination("PVR Orion Mall", "", LatLon(13.0106, 77.5553))),
        )
        h.idle(300)
        h.tapUntil(ROW_X, FIRST_ROW_Y) { h.nav.calls.any { it.startsWith("go:") } }
        assertEquals(listOf("go:Orion Mall"), h.nav.calls.filter { it.startsWith("go:") })
        h.close()
    }

    /** The zoom buttons change the map's zoom; a drag (follow off) shows Recentre, which brings the map back to the car. */
    private fun zoomAndRecentre() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.idle(300)
        val z = h.map.camera.zoom
        h.tapUntil(PLUS_X, BTN_Y) { h.map.camera.zoom > z }
        assertEquals(z + 1, h.map.camera.zoom, 1e-9)
        h.tapUntil(MINUS_X, BTN_Y) { h.map.camera.zoom < z + 1 }
        h.tapUntil(MINUS_X, BTN_Y) { h.map.camera.zoom < z }
        assertEquals(z - 1, h.map.camera.zoom, 1e-9)
        repeat(30) { h.tap(MINUS_X, BTN_Y) }                                      // never past the far end
        assertEquals(MapMath.MIN_ZOOM, h.map.camera.zoom, 1e-9)
        h.map.camera.follow = false                                               // the driver dragged the map away
        h.idle(300)
        h.tapUntil(RECENTRE_X, RECENTRE_Y) { h.map.camera.follow }
        assertTrue(h.map.camera.follow)
        h.close()
    }

    /** No permission: one card, one button that asks. Location off for the whole phone: the card opens Android's switch. */
    private fun noPermissionAsksAndLocationOffOpensSettings() {
        val h = SplitHost(allowed = false, media = MockMediaSource())
        h.idle(300)
        h.tapUntil(CARD_BTN_X, CARD_BTN_Y) { h.asked > 0 }
        assertEquals(1, h.asked)
        assertEquals(0, h.started)                                                // no GPS without the permission
        h.close()
        val off = SplitHost(media = MockMediaSource(), enabled = false)
        off.fix.value = SplitHost.CAR
        off.idle(300)
        off.tapUntil(CARD_BTN_X, CARD_BTN_Y) { off.settingsOpened > 0 }
        assertEquals(1, off.settingsOpened)
        off.close()
    }

    /** While Google Maps navigates its card is shown; a tap on it opens Google Maps itself. */
    private fun googleMapsCardOpensGoogleMaps() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.guide.value = NavGuide("Turn left onto 100 Feet Road", "250 m", "12 min · 4.5 km · 9:41 PM")
        h.idle(300)
        h.tapUntil(CARD_X, CARD_Y) { h.opened > 0 }
        assertEquals(1, h.opened)
        h.close()
    }

    /** End on the trip bar ends the drive, and Set destination / Where to? come back. */
    private fun endEndsTheDriveAndTheTopBarComesBack() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        h.idle(500)
        h.tapUntil(END_X, END_Y) { h.nav.state.value == NavState.Idle }
        assertEquals(NavState.Idle, h.nav.state.value)
        h.tapUntil(SET_X, WHERE_Y) { h.destinationAsked > 0 }
        assertEquals(1, h.destinationAsked)
        assertFalse(h.nav.calls.any { it.startsWith("go:") })
        h.close()
    }

    private companion object {
        const val FIELD_X = 24 + 16 + 20 + 120
        const val FIELD_Y = 80 + 16 + 20 + 32
        const val SET_X = 24 + 16 + 130
        const val WHERE_X = 24 + 16 + 260 + 12 + 110
        const val WHERE_Y = 80 + 16 + 32
        const val SEARCH_X = 24 + 16 + 20 + 580 - 4 - 56
        const val SEARCH_Y = 80 + 16 + 20 + 32
        const val ROW_X = 24 + 16 + 200
        const val FIRST_ROW_Y = 80 + 16 + 236 + 36
        const val FAILED_RECENT_Y = FIRST_ROW_Y + 152 + 30              // under the message, its button and the heading
        const val MAP_CLEAR_X = 24 + 150                                // a strip of map with nothing over it, across the car
        const val MAP_CLEAR_Y = 80 + 445
        const val FIRST_RECENT_Y = FIRST_ROW_Y + 30                     // under the "Recent" heading
        const val SAVED_Y = 80 + 16 + 96 + 28
        const val SET_HOME_X = 24 + 16 + 20 + 159
        const val HOME_PILL_X = 24 + 16 + 20 + 119
        const val HOME_EDIT_X = 24 + 16 + 20 + 318 - 36
        const val REMOVE_X = 24 + 16 + 688 - 20 - 132 - 12 - 66
        const val PLUS_X = 24 + 648 + 28
        const val WHOLE_X = 24 + 512 + 28
        const val MINUS_X = 24 + 580 + 28
        const val BTN_Y = 80 + 592 + 28
        const val RECENTRE_X = 24 + 528 + 88
        const val RECENTRE_Y = 80 + 524 + 28
        const val CARD_BTN_X = 24 + 110 + 24 + 226
        const val CARD_BTN_Y = 80 + 248 + 120 + 28
        const val CARD_X = 24 + 16 + 300
        const val CARD_Y = 80 + 16 + 64
        const val END_X = 24 + 16 + 480 - 4 - 56
        const val END_Y = 80 + 592 + 28
        val SHOTS: String = System.getProperty("cockpit.shots").orEmpty()          // pictures only when asked for
        const val STOPS_BOTTOM = 80 + 696 - 48 - 56 - 4 - 16 - 96 - 8               // above the speed badge
        const val CROSS_X = 24 + 16 + 16 + 300 - 28
    }
}
