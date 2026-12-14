package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA breaker #2, round 1 (team home): hostile inputs for the pure Home logic (HomeLayout, HomeContent.live, OverlayQueue, OverlayRules).
 * Tests that fail here are real breaks (see the QA report); the passing ones pin attacks that did not break anything.
 */
class HomeHostileTest {

    // ---- HomeLayout: a damaged stored value must not invent a duplicate the owner never chose ----

    @Test fun aMissingTileSlotNeverRepeatsATileTheOwnerPlacedElsewhere() {
        // The owner put Radio first; slots 2 and 3 are damaged. Falling back slot-by-slot puts the default Radio in slot 2 again.
        val tiles = HomeLayout.parse("Radio,,", null, null).tiles
        assertEquals("tiles were $tiles", 3, tiles.distinct().size)
    }

    @Test fun aMissingShortcutSlotNeverRepeatsAShortcutTheOwnerPlacedElsewhere() {
        val links = HomeLayout.parse(null, "Parking", null).links       // a value cut short (older version, damaged file)
        assertEquals("links were $links", 5, links.distinct().size)
    }

    @Test fun aMissingVitalSlotNeverRepeatsTheOtherVital() {
        val vitals = HomeLayout.parse(null, null, "EngineLoad").vitals
        assertEquals("vitals were $vitals", 2, vitals.distinct().size)
    }

    @Test fun garbageAndHugeValuesStillGiveAFullLayout() {        // did not break
        val huge = "x".repeat(200_000) + ",\u0000,🚗,कार,app:,app:" + "a.b".repeat(200) + ",,,,,,,,,,,,,,"
        val l = HomeLayout.parse(huge, huge, huge)
        assertEquals(HomeLayout.DEFAULT_TILES, l.tiles); assertEquals(HomeLayout.DEFAULT_LINKS, l.links); assertEquals(HomeLayout.DEFAULT_VITALS, l.vitals)
        assertEquals(l, HomeLayout.parse(l.tilesText(), l.linksText(), l.vitalsText()))
    }

    @Test fun appShortcutEdgeCases() {                               // did not break
        assertTrue(!HomeLayout.validLink("app:"))
        assertTrue(!HomeLayout.validLink("app:com"))
        assertTrue(!HomeLayout.validLink("app:com.कार"))
        assertTrue(!HomeLayout.validLink("app:com.x,Trips"))
        assertTrue(!HomeLayout.validLink("app:a." + "b".repeat(254)))
        assertTrue(HomeLayout.validLink("app:a." + "b".repeat(253)))
        assertTrue(!HomeLayout.validLink("trips"))
        assertEquals(listOf("app:com.x.y") + HomeLayout.DEFAULT_LINKS.drop(1), HomeLayout.parse(null, " app:com.x.y ", null).links)
    }

    // ---- HomeContent.live ----

    @Test fun anUnreadableSetPointShowsNoUnitBesideTheDash() {
        val c = HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = Climate(acOn = true, setC = Double.NaN, fan = 3)))
        assertEquals(Fmt.DASH, c.climate.value)
        assertNull("a dash with a unit reads as a temperature: '${c.climate.value} ${c.climate.unit}'", c.climate.unit)
    }

    @Test fun anInfiniteSetPointShowsNoUnitBesideTheDash() {
        val c = HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = Climate(acOn = true, setC = Double.POSITIVE_INFINITY, fan = 3)))
        assertNull(c.climate.unit)
    }

    @Test fun mediaEdgeValuesPassThroughUntouched() {                 // did not break
        val t = NowPlaying("🎵 कार से घर".repeat(500), "", "", "", Int.MAX_VALUE, -5, playing = true)
        assertEquals(t, HomeContent.live(HomeContent.EMPTY, t, null).media)
        assertEquals(0.0, t.progress, 0.0)
        assertEquals(1.0, NowPlaying.progress(Int.MAX_VALUE, 1), 0.0)
        assertEquals(0.0, NowPlaying.progress(Int.MIN_VALUE, Int.MAX_VALUE), 0.0)
        assertEquals(0.0, NowPlaying.progress(0, 0), 0.0)
    }

    // ---- OverlayRules ----

    @Test fun lowFuelDoesNotFlapWhenTheGaugeHoversAtTheLimit() {
        // A fuel sender sloshing around 12 % on a bend: the banner must come once, not on every dip.
        val samples = listOf(13.0, 12.0, 11.9, 12.0, 11.9, 12.1, 11.8, 12.0, 11.7)
        // (the latch the host now uses: a pure two-sample rule cannot have hysteresis)
        val latch = FuelLatch(); var fired = 0
        for (f in samples) { if (latch.step(f)) fired++ }
        assertEquals(1, fired)
    }

    @Test fun oneUnreadableFuelSampleDoesNotSwallowTheLowFuelWarning() {
        // The host keeps any non-null sample as "prev" (OverlayHost.kt:127), NaN included: the crossing right after it is lost for good.
        assertTrue(OverlayRules.lowFuel(Double.NaN, 5.0))
    }

    @Test fun anAbsurdSpeedNeverShowsANegativeSpeedOnTheDoorBanner() {
        val o = OverlayRules.doorMoving(setOf(Door.FrontLeft), 1e12)
        assertTrue("door banner said ${o?.kmh} km/h", (o?.kmh ?: -1) > 0)
        val inf = OverlayRules.doorMoving(setOf(Door.FrontLeft), Double.POSITIVE_INFINITY)
        assertTrue("door banner said ${inf?.kmh} km/h", (inf?.kmh ?: -1) > 0)
    }

    @Test fun nanReadingsRaiseNothing() {                              // did not break
        assertTrue(!OverlayRules.coolantHigh(Double.NaN, false)); assertTrue(!OverlayRules.coolantHigh(Double.NaN, true))
        assertNull(OverlayRules.doorMoving(setOf(Door.Trunk), Double.NaN))
        assertTrue(!OverlayRules.lowBattery(Double.NaN, null))
        assertNull(OverlayRules.shiftUp(Double.NaN, 3000, 2))
        assertTrue(!OverlayRules.lowFuel(null, Double.NaN))
    }

    @Test fun coolantHoveringAtTheThresholdDoesNotFlap() {             // did not break (hysteresis holds)
        var active = false; var raised = 0
        for (t in listOf(104.9, 105.0, 104.9, 105.0, 101.0, 105.0, 100.5, 104.0, 105.0, 99.9, 100.0, 104.9, 105.0)) {
            val on = OverlayRules.coolantHigh(t, active); if (on && !active) raised++; active = on
        }
        assertEquals(2, raised)
    }

    // ---- OverlayQueue ----

    @Test fun theNewestOfTwoEqualPriorityToastsIsTheOneShown() {
        // The driver nudges the volume, then turns the temperature knob: the climate toast must show now, not after the volume
        // toast expires (by then 1.5 s of its 2 s are gone).
        val q = OverlayQueue()
        q.show(Overlay.Volume(10, 30), 0)
        q.show(Overlay.ClimateChange(22.5), 200)
        assertEquals(Overlay.ClimateChange(22.5), q.visible(250))
    }

    @Test fun aDismissMeantForACoolantCardThatAlreadyWentDoesNotHangUpACall() {
        // The OK tap on the coolant card lands just after the coolant cleared and a call came in: dismiss() acts on whatever is
        // visible now, so the call card (which must not be dismissed by a stray tap) is cleared.
        val q = OverlayQueue()
        q.show(Overlay.CoolantHigh(106), 0)
        q.clear("coolant")
        q.show(Overlay.IncomingCall("आरव", "आ"), 10)
        q.dismiss(11)
        assertEquals(Overlay.IncomingCall("आरव", "आ"), q.visible(12))
    }

    @Test fun everyOverlayAtOnceAndRapidReverseToggles() {            // did not break
        val q = OverlayQueue()
        val all = listOf(
            Overlay.Volume(3, 15), Overlay.ClimateChange(21.0), Overlay.DoorMoving("Tailgate", 9), Overlay.CoolantHigh(110),
            Overlay.LowBattery(11.2), Overlay.LowFuel(4, 20), Overlay.IncomingCall("😀", "?"), Overlay.ShiftUp(3), Overlay.Notice(""),
        )
        all.forEachIndexed { i, o -> q.show(o, i.toLong()) }
        repeat(1000) { q.show(Overlay.Reverse, 10L + it); if (it % 2 == 0) q.clear("reverse") }
        assertEquals(Overlay.CoolantHigh(110), q.visible(2000))
        assertEquals(Overlay.DoorMoving("Tailgate", 9), q.banner(2000))
        q.dismiss(2000)
        assertEquals(Overlay.Reverse, q.visible(2001))                            // the last reverse (shown at 1009) still has 0.5 s
        assertEquals(Overlay.DoorMoving("Tailgate", 9), q.banner(2001))
    }

    @Test fun anIncomingCallIsNotHiddenBehindAnOlderBatteryBanner() {
        // Engine off, battery low (30 s banner), then the phone rings: both are priority 2 and the older one wins the tie, so the
        // call card with its answer button stays hidden for up to 30 s.
        val q = OverlayQueue()
        q.show(Overlay.LowBattery(11.4), 0)
        q.show(Overlay.IncomingCall("Aarav", "AM"), 1_000)
        assertEquals(Overlay.IncomingCall("Aarav", "AM"), q.visible(1_100))
    }

    @Test fun timeGoingBackwardsOnlyDelaysExpiry() {                  // did not break (the host uses elapsedRealtime, which is monotonic)
        val q = OverlayQueue()
        q.show(Overlay.Volume(1, 15), 10_000)
        assertEquals(Overlay.Volume(1, 15), q.visible(0))
        assertNull(q.visible(11_500))
        q.show(Overlay.Notice("x"), Long.MAX_VALUE - 1)        // until overflows to a negative time: expires at once instead of crashing
        assertNull(q.visible(0))
    }
}
