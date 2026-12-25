package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 1 fixes to the overlay queue: dismiss acts on the card that was tapped (arch #8), overlays in different places on screen show
 * together and a timed overlay's clock runs only while it is on screen (PM #6), and the live rules keep their state across a missing
 * reading (arch #4) and raise low battery once per episode (PM #7).
 */
class OverlayLanesTest {
    private val call = Overlay.IncomingCall("Aarav", "AM")

    // ---- dismiss by target (arch #8) ----

    @Test fun declineOnTheCallCardLeavesACoolantWarningThatArrivedInTheSameFrame() {
        val q = OverlayQueue()
        q.show(call, 0)
        q.show(Overlay.CoolantHigh(107), 10)                          // arrives as the driver's finger lands on Decline
        q.dismiss(call, 11)
        assertEquals(Overlay.CoolantHigh(107), q.visible(12))          // still a modal: not acknowledged unseen
        assertNull(q.banner(12))
        assertFalse(q.shown(12).contains(call))
    }

    @Test fun okOnTheCoolantCardDoesNotHangUpACallShownLater() {
        val q = OverlayQueue()
        q.show(Overlay.CoolantHigh(107), 0)
        q.clear("coolant", 5)
        q.show(call, 10)
        q.dismiss(Overlay.CoolantHigh(107), 11)
        assertEquals(call, q.visible(12))
    }

    @Test fun dismissingAReminderBannerByKindNeverClearsIt() {
        val q = OverlayQueue()
        q.show(Overlay.CoolantHigh(107), 0); q.dismiss(Overlay.CoolantHigh(107), 1)
        q.dismiss(Overlay.CoolantHigh(107), 2)                         // a second tap on the (gone) card
        assertEquals(Overlay.CoolantReminder(107), q.banner(3))
    }

    // ---- lanes and visible-only clocks (PM #6) ----

    @Test fun aVolumeToastShowsDuringALowFuelBanner() {
        val q = OverlayQueue()
        q.show(Overlay.LowFuel(9, null), 0)
        q.show(Overlay.Volume(12, 30), 1_000)
        val s = q.shown(1_100)
        assertTrue(s.contains(Overlay.LowFuel(9, null))); assertTrue(s.contains(Overlay.Volume(12, 30)))
    }

    @Test fun lowFuelBehindLowBatteryGetsItsFullEightSecondsAfterwards() {
        val q = OverlayQueue()
        q.show(Overlay.LowBattery(11.5), 0)
        q.show(Overlay.LowFuel(9, null), 0)
        assertFalse(q.shown(29_000).contains(Overlay.LowFuel(9, null)))      // behind the battery banner: its clock waits
        assertTrue(q.shown(30_000).contains(Overlay.LowFuel(9, null)))
        assertTrue(q.shown(37_900).contains(Overlay.LowFuel(9, null)))
        assertTrue(q.shown(38_001).isEmpty())
    }

    @Test fun theClockAlsoWaitsWhenTheBannerIsPushedOffHalfway() {
        val q = OverlayQueue()
        q.show(Overlay.LowFuel(9, null), 0)
        q.show(Overlay.LowBattery(11.5), 3_000)                        // fuel had 5 s left
        q.clear("battery", 10_000)
        assertTrue(q.shown(14_900).contains(Overlay.LowFuel(9, null)))
        assertTrue(q.shown(15_001).isEmpty())
    }

    @Test fun updateKeepsTheClock() {
        val q = OverlayQueue()
        q.show(Overlay.LowBattery(11.6), 0)
        assertTrue(q.update(Overlay.LowBattery(11.5), 20_000))
        assertEquals(Overlay.LowBattery(11.5), q.visible(29_000))
        assertNull(q.visible(30_001))
        assertFalse(q.update(Overlay.LowBattery(11.4), 31_000))        // gone: an update does not bring it back
        assertNull(q.visible(31_000))
    }

    @Test fun aModalBeatsANewerTransientOfTheSamePriority() {
        val q = OverlayQueue()
        q.show(Overlay.CoolantHigh(110), 0); q.show(Overlay.Reverse, 10)
        assertEquals(Overlay.CoolantHigh(110), q.visible(20))
    }

    @Test fun nextExpiryIsOnlyForWhatIsOnScreen() {
        val q = OverlayQueue()
        q.show(Overlay.LowBattery(11.5), 0); q.show(Overlay.LowFuel(9, null), 0)
        q.shown(0)
        assertEquals(30_000L, q.nextExpiry())
    }

    // ---- live rules (arch #4, PM #7, QA) ----

    @Test fun anAcknowledgedCoolantWarningStaysAcknowledgedAcrossALinkBlip() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.coolant(106.0, 0)
        assertEquals(Overlay.CoolantHigh(106), q.visible(0))
        q.dismiss(Overlay.CoolantHigh(106), 1)
        w.coolant(null, 2); w.coolant(Double.NaN, 3)                  // OBD link drops, an unreadable frame
        assertEquals(Overlay.CoolantReminder(106), q.banner(4))       // the reminder does not vanish while the link is down
        w.coolant(107.0, 5)
        assertNull("no second modal", q.visible(6))
        assertEquals(Overlay.CoolantReminder(107), q.banner(6))
        w.coolant(99.0, 7)
        assertNull(q.banner(8))
    }

    @Test fun lowBatteryIsRaisedOncePerEpisodeAndSurvivesAMissingSample() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.battery(11.7, 0.0, 0)
        w.battery(null, null, 1_000)
        assertEquals(Overlay.LowBattery(11.7), q.visible(1_000))
        w.battery(11.6, 0.0, 10_000); w.battery(11.7, 0.0, 20_000)    // a jittery reading keeps the value live...
        assertEquals(Overlay.LowBattery(11.7), q.visible(29_000))
        assertNull(q.visible(30_001))                                  // ...but does not restart the 30 s
        w.battery(11.6, 0.0, 40_000)
        assertNull("not raised again in the same episode", q.visible(40_000))
        w.battery(12.6, 0.0, 50_000); w.battery(11.6, 0.0, 60_000)    // charged, then low again: a new episode
        assertEquals(Overlay.LowBattery(11.6), q.visible(60_000))
    }

    @Test fun lowFuelFiresOnceUntilRefilled() {
        val l = FuelLatch()
        val fired = listOf(13.0, 11.9, 12.0, 11.8, Double.NaN, 11.0, 16.0, 11.0).map { l.step(it) }
        assertEquals(listOf(false, true, false, false, false, false, false, true), fired)
    }

    // ---- round 2: notices in the queue (PM N2), banner taps (PM N6) ----

    @Test fun aNoticeShowsBesideAVolumeToastAndARepeatRestartsItsClock() {
        val q = OverlayQueue()
        q.show(Overlay.Notice("Wi-Fi settings aren't available"), 0)
        q.show(Overlay.Volume(12, 30), 500)
        assertTrue(q.shown(600).contains(Overlay.Notice("Wi-Fi settings aren't available")))
        q.show(Overlay.Notice("Wi-Fi settings aren't available"), 2_000)          // tapped again
        assertTrue(q.shown(4_400).contains(Overlay.Notice("Wi-Fi settings aren't available")))
        assertTrue(q.shown(4_501).isEmpty())
    }

    @Test fun aTapOnAFreshFuelBannerIsSwallowedNotADismiss() {
        val q = OverlayQueue()
        q.show(Overlay.LowFuel(9, null), 0)
        q.dismiss(Overlay.LowFuel(9, null), 1_000)       // a finger on its way to the shortcut under it
        assertTrue(q.shown(1_000).contains(Overlay.LowFuel(9, null)))
        q.dismiss(Overlay.LowFuel(9, null), 2_000)       // read, then put away
        assertTrue(q.shown(2_000).isEmpty())
    }

    @Test fun aBannerWaitingOffScreenCannotBeDismissedUnseen() {
        val q = OverlayQueue()
        q.show(Overlay.LowBattery(11.5), 0); q.show(Overlay.LowFuel(9, null), 0)
        q.dismiss(Overlay.LowFuel(9, null), 5_000)
        q.clear("battery", 6_000)
        assertTrue(q.shown(6_000).contains(Overlay.LowFuel(9, null)))
    }

    // ---- round 3 ----

    @Test fun okOnACoolantCardWhoseTemperatureMovedStillAcknowledgesIt() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.coolant(106.0, 0)
        val drawn = q.visible(0)!!                                   // the card the driver sees and taps
        w.coolant(107.0, 10)                                         // the reading moves before the tap lands
        q.dismiss(drawn, 20)
        assertEquals(Overlay.CoolantReminder(107), q.banner(20))
    }

    @Test fun toastsHeldUnderTheQuickPanelKeepTheirTime() {
        val q = OverlayQueue()
        q.show(Overlay.Volume(5, 15), 0)
        q.hold(Lane.Toast, true, 500)                                // the panel opens over it
        assertFalse(q.shown(4_000).contains(Overlay.Volume(5, 15)))
        q.hold(Lane.Toast, false, 5_000)                             // closes: 1 s of its 1.5 s is left
        assertTrue(q.shown(5_900).contains(Overlay.Volume(5, 15)))
        assertTrue(q.shown(6_001).isEmpty())
    }

    @Test fun anAcknowledgedCoolantWarningSurvivesARecreation() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.coolant(106.0, 0); w.battery(11.5, 0.0, 0)
        q.dismiss(Overlay.CoolantHigh(106), 10)
        val saved = w.saved(20)
        val q2 = OverlayQueue(); val w2 = OverlayWatch(q2, saved)    // the activity is rebuilt (font scale, locale, process death)
        w2.coolant(106.0, 1_000); w2.battery(11.5, 0.0, 1_000)
        assertNull("no second coolant card", q2.visible(1_000))
        assertEquals(Overlay.CoolantReminder(106), q2.banner(1_000))
    }

    @Test fun anUnacknowledgedCoolantWarningComesBackAfterARecreation() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.coolant(108.0, 0)
        val q2 = OverlayQueue(); val w2 = OverlayWatch(q2, w.saved(5))
        w2.coolant(108.0, 1_000)
        assertEquals(Overlay.CoolantHigh(108), q2.visible(1_000))
    }

    /** The engine was switched off as told, and the adapter with it: the banner stayed for good, over every screen. */
    @Test fun anAcknowledgedCoolantWarningGoesAfterALongTimeWithoutAReading() {
        val q = OverlayQueue(); val w = OverlayWatch(q)
        w.coolant(116.0, 0)
        w.coolantUnknown(5)
        assertEquals("a card nobody tapped stays", Overlay.CoolantHigh(116), q.visible(5))
        q.dismiss(Overlay.CoolantHigh(116), 10)
        w.coolant(null, 20)
        assertEquals(Overlay.CoolantReminder(116), q.banner(OverlayRules.COOLANT_UNKNOWN_MS))
        w.coolantUnknown(OverlayRules.COOLANT_UNKNOWN_MS + 20)
        assertNull(q.banner(OverlayRules.COOLANT_UNKNOWN_MS + 20))
        w.coolant(106.0, OverlayRules.COOLANT_UNKNOWN_MS + 30)
        assertEquals("still hot when it answers again: a new warning", Overlay.CoolantHigh(106), q.visible(OverlayRules.COOLANT_UNKNOWN_MS + 30))
    }
}
