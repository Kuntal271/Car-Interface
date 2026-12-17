package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.FakeHands
import dev.kuntal.cockpit.voice.core.ScreenFixtures
import dev.kuntal.cockpit.voice.core.ScreenLoop
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import dev.kuntal.cockpit.voice.core.ScreenWhy
import dev.kuntal.cockpit.voice.core.ScriptBrain
import dev.kuntal.cockpit.voice.core.ScriptDriver
import dev.kuntal.cockpit.voice.core.StepChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Screen control's "parked only" speed: the adapter's when fresh, else the GPS's when fresh, else the simulator's, else none. */
class SpeedPickTest {
    private fun pick(car: Double? = null, carAge: Long? = null, gps: Double? = null, gpsAge: Long? = null, sim: Double? = null) =
        SpeedPick.pick(car, carAge, gps, gpsAge, sim)

    @Test fun theAdapterWinsWhenFreshThenTheGpsThenTheSimulator() {
        assertEquals(SpeedRead(42.0, SpeedSource.CAR), pick(car = 42.0, carAge = 300, gps = 10.0, gpsAge = 200, sim = 80.0))
        assertEquals(SpeedRead(36.0, SpeedSource.GPS), pick(gps = 10.0, gpsAge = 900, sim = 80.0))
        assertEquals(SpeedRead(80.0, SpeedSource.SIMULATED), pick(sim = 80.0))
        assertEquals(SpeedRead(null, SpeedSource.NONE), pick())
    }

    @Test fun aStaleReadingSaysNothingAboutNow() {
        // the adapter stopped answering 8 s ago (ignition off, a dropout the link has not noticed yet): the GPS goes by
        assertEquals(SpeedSource.GPS, pick(car = 60.0, carAge = 8_000, gps = 0.0, gpsAge = 1_000).source)
        assertEquals(SpeedSource.CAR, pick(car = 60.0, carAge = SpeedPick.FRESH_MS, gps = 0.0, gpsAge = 1_000).source)
        // the last GPS fix is from before a basement car park: no speed at all
        assertEquals(SpeedRead(null, SpeedSource.NONE), pick(gps = 11.0, gpsAge = SpeedPick.FRESH_MS + 1))
        // a clock that went backwards is no age to trust
        assertEquals(SpeedSource.NONE, pick(gps = 11.0, gpsAge = -5).source)
    }

    @Test fun nonsenseIsNoSpeed() {
        assertEquals(SpeedSource.NONE, pick(gps = Double.NaN, gpsAge = 100).source)
        assertEquals(SpeedSource.NONE, pick(car = -3.0, carAge = 100).source)
        assertEquals(SpeedSource.NONE, pick(gps = 200.0, gpsAge = 100).source)          // 720 km/h: a GPS jump, not the car
        assertEquals(SpeedSource.GPS, pick(car = Double.POSITIVE_INFINITY, carAge = 100, gps = 5.0, gpsAge = 100).source)
        assertNull(pick(sim = Double.NaN).kmh)
    }

    @Test fun gpsJitterAtAStandstillIsNotMoving() {
        // parked under a clear sky the GPS reads 0.3 to 0.8 m/s (1 to 3 km/h): below the 5 km/h a run counts as moving from
        val jitter = listOf(0.28, 0.55, 0.83).map { pick(gps = it, gpsAge = 500).kmh!! }
        jitter.forEach { assertEquals(true, it < ScreenLoop.MOVING_KMH) }
        val chats = ScreenFixtures.look("whatsapp_chats")
        for (kmh in jitter) {
            val end = ScreenLoop(FakeHands(chats), ScriptBrain { StepChoice.Done("Your chats.") }, ScriptDriver(speed = kmh), {
                ScreenPrefs(whileMoving = false)
            }).run("what is on the screen")
            assertEquals("at $kmh km/h", ScreenWhy.ANSWERED, end.why)
        }
    }

    @Test fun parkedOnlyWithNoSpeedAtAllDoesNotStartAndSaysWhatIsMissing() {
        val hands = FakeHands(ScreenFixtures.look("whatsapp_chats"))
        val brain = ScriptBrain { StepChoice.Done("x") }
        val end = ScreenLoop(hands, brain, ScriptDriver(speed = null), { ScreenPrefs(whileMoving = false) }).run("what is on the screen")
        assertEquals(ScreenWhy.NO_SPEED, end.why)
        assertEquals(0, hands.looks)
        // with moving allowed the speed is never needed: an unknown one changes nothing
        val allowed = ScreenLoop(FakeHands(ScreenFixtures.look("whatsapp_chats")), ScriptBrain { StepChoice.Done("Your chats.") },
            ScriptDriver(speed = null)).run("what is on the screen")
        assertEquals(ScreenWhy.ANSWERED, allowed.why)
    }
}
