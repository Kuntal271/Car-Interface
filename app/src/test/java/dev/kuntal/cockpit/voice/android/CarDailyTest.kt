package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CarHost
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriveScore
import dev.kuntal.cockpit.data.CanboxSource
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryServiceLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.TripState
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.FuelReplies
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.Unfinished
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * The driver's everyday car questions and logs, end to end as far as the JVM goes: the words as speech recognition hands them over
 * -> Meg's real controller (grammar, planner, effects) -> the app's own car host ([CarHost], what CockpitApp registers) -> the real
 * stores and readings. What she says is checked against what was stored and against what the screens show for the same state.
 * docs/teams/car-daily.md lists the journeys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CarDailyTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val zone = ZoneId.of("Asia/Kolkata")
    private var now = 1_765_800_000_000L                         // Dec 2025: a set clock
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = Chat()

    /** The chat model: records what it was told, answers what the test says. */
    private class Chat : Brain {
        override var hasKey = true
        var answer: (String) -> BrainAnswer = { BrainAnswer.Unreachable }
        val asked = mutableListOf<Pair<String, BrainFacts>>()
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer { asked += said to facts; return answer(said) }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? = null
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    // the device: what the vehicle, the Canbox and the stores say
    private var live = VehicleUiState(link = Link.Off)
    private var canbox: CanboxState? = null
    private lateinit var data: CockpitData
    private val fuel = MemoryFuelLog()
    private val service = MemoryServiceLog()
    private val trips = MemoryTripStore()

    /** The cockpit's host: screens and volume as the shell does them; the car half is the app's own [CarHost]. */
    private open inner class Host(private val car: CarHost) : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += screen }
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = false
        override fun control(ctl: MediaCtl) = false
        override fun car() = car.car()
        override fun fuel() = car.fuel()
        override fun logFuel(litres: Double, rupees: Int?, odoKm: Int?, jumpOk: Boolean) = car.logFuel(litres, rupees, odoKm, jumpOk)
        override fun service() = car.service()
        override fun markServiced(item: String) = car.markServiced(item)
        override fun markServicedOn(item: String, epochDay: Long) = car.markServicedOn(item, epochDay)
        override fun clockSet() = car.clockSet()
        override fun drive() = car.drive()
        override val lastDrive get() = car.lastDrive
    }

    private lateinit var host: Host
    private lateinit var meg: MegController

    /** The phone as the owner uses it: demo data on or off, the vehicle and Canbox as given. */
    private fun device(demo: Boolean, vehicle: VehicleUiState = VehicleUiState(link = Link.Off), box: CanboxState? = null) {
        live = vehicle; canbox = box
        data = CockpitData(demo, trips, now, zone, realFuel = fuel, realService = service, canbox = box?.let { b -> object : CanboxSource { override fun states() = kotlinx.coroutines.flow.flowOf(b) } })
        host = Host(CarHost(data, { live }, { canbox }, { now }, { zone }))
        meg = MegController(app, MegParts(ears, mouth, wake, brain) { false }).also { it.host = host }
    }

    @After fun end() {
        if (::meg.isInitialized) meg.shutdown()
        SettingsStore.get(app).update { it.copy(speedUnit = SpeedUnit.KMH, tempUnit = TempUnit.C, pressureUnit = PressureUnit.BAR) }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ZERO)

    /** One spoken turn: what she says back. */
    private fun say(heard: String): String {
        val before = mouth.said.size
        meg.begin(byVoice = true)
        ears.hear(heard)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size == before && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("she said nothing to \"$heard\" (ui ${meg.ui.value})", mouth.said.size > before)
        val reply = mouth.said.last()
        mouth.finish(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(SETTLE_S))
        return reply
    }

    private fun sample(fuelPct: Double = 61.7, coolantC: Double = 92.0, volts: Double = 14.2) = VehicleUiState(
        sample = VehicleSample(25_600, rpm = 2_100.0, speedKmh = 48.0, coolantC = coolantC, intakeC = 34.0, mapKpa = 60.0, baroKpa = 100.0,
            fuelPct = fuelPct, batteryV = volts),
        link = Link.Simulated, trip = TripState(distanceKm = 12.0),
    )

    // ---- what Meg says about the car matches the screen ----------------------------------------------------------------

    @Test fun `how much fuel, said four ways, is the percent the Drive screen shows and never goes to the chat`() {
        device(demo = true, vehicle = sample(fuelPct = 61.7))
        val shown = Fmt.whole(61.7)                                         // the Drive and Cruise fuel tiles
        for (q in listOf("how much fuel", "petrol kitna hai", "umm what's my fuel level please", "Hey Meg, how much petrol do I have?")) {
            val r = say(q)
            assertTrue("\"$q\" -> \"$r\"", r.contains("$shown percent"))
        }
        assertTrue("answered on the unit, not by the chat model: ${brain.asked}", brain.asked.isEmpty())
    }

    @Test fun `on the phone with no OBD at all, fuel and car questions say the adapter is not connected`() {
        device(demo = false)
        for (q in listOf("how much fuel", "how's the car", "kitna chalegi", "battery voltage", "is the engine hot")) {
            val r = say(q)
            assertTrue("\"$q\" -> \"$r\"", r.contains("isn't connected") || r.contains("connected nahi"))
        }
        assertTrue(brain.asked.isEmpty())
    }

    @Test fun `how's the car with fillers and in Fahrenheit says the coolant the screen shows`() {
        SettingsStore.get(app).update { it.copy(tempUnit = TempUnit.F) }
        device(demo = true, vehicle = sample(coolantC = 92.0))
        val r = say("umm hey Meg how's the car please")
        val screen = Fmt.temp(92.0, TempUnit.F)                             // the Coolant tile
        assertTrue(r, r.contains("$screen degrees"))
        assertTrue(r, r.startsWith("All good"))
        assertTrue("the demo's invented codes are said as demo codes, not as a problem: $r", r.contains("3 demo fault codes"))
    }

    @Test fun `tyre pressure is read from the Canbox in the unit the Car screen shows, low ones first`() {
        SettingsStore.get(app).update { it.copy(pressureUnit = PressureUnit.PSI) }
        device(demo = true, vehicle = sample(), box = CanboxState(tyresBar = listOf(2.3, 2.3, 1.6, 2.2)))
        val r = say("check tyre pressure")
        val shown = Fmt.dec(Units.boost(1.6 * 100.0, PressureUnit.PSI), 0)       // CarScreen's tyre figure
        assertEquals("Tyre pressure is low: rear left $shown psi.", r)
    }

    @Test fun `tyre pressure with no Canbox says so, without the chat making one up`() {
        device(demo = false, vehicle = sample())
        assertEquals("The car isn't sharing its tyre pressures.", say("tyre pressure"))
        assertTrue(brain.asked.isEmpty())
    }

    @Test fun `range comes from the owner's own mileage, and without it she says what she needs`() {
        device(demo = false, vehicle = sample(fuelPct = 50.0))
        val r1 = say("what's my range")
        assertTrue(r1, r1.contains("fuel log"))
        fuel.add(FuelFill(1, now - 9 * DAY, 30.0, odoKm = 10_000)); fuel.add(FuelFill(2, now - DAY, 30.0, odoKm = 10_450))
        val r2 = say("how far can I go")
        val kmpl = FuelStats.of(fuel.all(), emptyList(), now, zone).kmPerL!!
        val left = (50.0 / 100 * dev.kuntal.cockpit.data.FuelEstimate.TANK_L * kmpl / 5).roundToInt() * 5
        assertTrue(r2, r2.contains("about $left km left"))
    }

    @Test fun `Meg's range and the Cruise face's range are one figure from the fuel log`() {
        device(demo = false, vehicle = sample(fuelPct = 50.0))
        fuel.add(FuelFill(1, now - 9 * DAY, 30.0, odoKm = 10_000)); fuel.add(FuelFill(2, now - DAY, 30.0, odoKm = 10_450))
        val kmpl = FuelStats.of(fuel.all(), emptyList(), now, zone).kmPerL
        val cruise = dev.kuntal.cockpit.data.FuelEstimate.range(50.0, kmpl, estLPer100 = 9.0)!!     // the face also has its own estimate
        assertTrue("the fuel log wins on the screen too", cruise.fromLog)
        assertEquals(cruise.km, host.car()!!.rangeKm!!, 1e-9)                                        // what Meg says it from
        assertTrue(say("range").contains("about ${(cruise.km / 5).roundToInt() * 5} km left"))
    }

    // ---- the fuel log by voice ---------------------------------------------------------------------------------------

    @Test fun `filled forty litres for four thousand, in words, is logged as 40 L and 4,000 and the mileage counts it`() {
        device(demo = false)
        val r = say("filled forty litres for four thousand")
        val f = fuel.all().single()
        assertEquals(40.0, f.litres, 0.0); assertEquals(4_000, f.rupees)
        assertTrue(r, r.startsWith("Logged 40 litres for 4,000 rupees"))
    }

    @Test fun `thirty two point five litres is 32,5 not 5`() {
        device(demo = false)
        say("filled thirty two point five litres for three thousand")
        assertEquals(32.5, fuel.all().single().litres, 0.0)
        assertEquals(3_000, fuel.all().single().rupees)
    }

    @Test fun `a Hinglish fill-up at the pump is logged and answered in Hinglish`() {
        device(demo = false)
        val r = say("petrol bharwaya 30 litre 3200 ka")
        assertEquals(30.0, fuel.all().single().litres, 0.0); assertEquals(3_200, fuel.all().single().rupees)
        assertTrue(r, r.contains("rupaye"))
    }

    @Test fun `a fill-up said with a pause after filled waits for the rest and is logged whole`() {
        assertTrue("\"filled\" alone must keep the microphone open", Unfinished.isUnfinished("filled"))
        assertTrue(Unfinished.isUnfinished("petrol bharwaya"))
        assertTrue(Unfinished.isUnfinished("filled 30 litres for"))
        device(demo = false)
        say("filled 30 litres for 3200")                                        // the two halves, as SpeechInput joins them
        assertEquals(3_200, fuel.all().single().rupees)
    }

    @Test fun `with the unit's clock not set, nothing is logged and she says why`() {
        now = 0L
        device(demo = false)
        val r = say("filled 30 litres for 3200")
        assertTrue(fuel.all().isEmpty())
        assertTrue(r, r.contains("clock"))
    }

    @Test fun `the odometer the Canbox sends is kept with a fill-up said without one`() {
        device(demo = false, box = CanboxState(odometerKm = 48_213))
        say("filled 30 litres for 3200")
        assertEquals(48_213, fuel.all().single().odoKm)
    }

    /** The fuel form's rule, by voice: an odometer said lower than the last fill's is refused, as the form refuses it. */
    @Test fun `an odometer said lower than the last fill's is refused as the form refuses it`() {
        device(demo = false)
        fuel.add(FuelFill(1, now - DAY, 30.0, 3_000, odoKm = 52_840))
        val r = say("filled 30 litres at 52000 km")
        assertEquals("nothing stored: $r", 1, fuel.all().size)
        assertEquals(dev.kuntal.cockpit.data.OdoSave.Refuse::class, dev.kuntal.cockpit.data.OdoForm.save(52_000, 52_840, null, SpeedUnit.KMH)::class)
        say("filled 30 litres at 53100 km")
        assertEquals("a reading that goes up is kept", 53_100, fuel.all().maxByOrNull { it.atMs }!!.odoKm)
    }

    /** Why, with the last reading; and a jump too big for a drive is asked about, as the form asks, and only a yes keeps it. */
    @Test fun `she says why a reading is refused and asks about a jump`() {
        device(demo = false)
        fuel.add(FuelFill(1, now - DAY, 30.0, 3_000, odoKm = 52_840))
        assertEquals("I haven't logged it: 52,000 km is lower than the last fill-up's 52,840 km, and an odometer only goes up.",
            say("filled 30 litres at 52000 km"))
        assertEquals("That's 12,160 km since the last fill-up. Log it at 65,000 km?", say("filled 30 litres at 65000 km"))
        assertEquals("nothing kept before the yes", 1, fuel.all().size)
        val before = mouth.said.size
        ears.hear("yes")
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size == before && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue(mouth.said.last(), mouth.said.last().startsWith("Logged"))
        assertEquals("a yes keeps it", 65_000, fuel.all().maxByOrNull { it.atMs }!!.odoKm)
        assertEquals("I haven't logged it: 12 km isn't an odometer reading.", FuelReplies(Lang.En).refused(dev.kuntal.cockpit.data.OdoCheck.OutOfRange, 12))
    }

    /** Trips by their names (team car's TripEnds): the latest one to Work, and the latest of all, as the trip log has them. */
    @Test fun `how long was my drive to work is the latest trip that ended at Work`() {
        device(demo = false)
        val work = dev.kuntal.cockpit.data.TripEnds(dev.kuntal.cockpit.data.SavedKind.Home, dev.kuntal.cockpit.data.SavedKind.Work)
        trips.add(dev.kuntal.cockpit.data.TripRecord(1, now - 2 * DAY, now - 2 * DAY + 34 * 60_000, 12.0, 21.0, 60.0, null, null, emptyList(), emptyList(), ends = work))
        trips.add(dev.kuntal.cockpit.data.TripRecord(2, now - DAY, now - DAY + 9 * 60_000, 3.0, 20.0, 40.0, null, null, emptyList(), emptyList()))
        assertEquals("Your drive from Home to Work: 12 km in 34 minutes.", say("how long was my drive to work"))
        assertEquals("Your last drive: 3 km in 9 minutes.", say("how long was my last drive"))
        assertEquals("I have no drive to Home on record.", say("how long was my drive to home"))
    }

    /** qa-drive 58: the demo's Canbox is invented; nothing of it reaches the driver's own fuel or service log. */
    @Test fun `the demo's odometer is never written to the driver's logs`() {
        device(demo = true, box = CanboxState(odometerKm = 48_214))
        say("filled 30 litres for 3200")
        assertEquals(listOf<Int?>(null), fuel.all().filter { !it.demo }.map { it.odoKm })
        assertEquals(null, dev.kuntal.cockpit.MegCar.realOdo(data, 48_214))
    }

    @Test fun `a Canbox reading the rule refuses is left off, and the fill-up kept`() {
        device(demo = false, box = CanboxState(odometerKm = 40_000))
        fuel.add(FuelFill(1, now - DAY, 30.0, 3_000, odoKm = 52_840))
        say("filled 30 litres for 3200")
        assertEquals(2, fuel.all().size)
        assertEquals(null, fuel.all().maxByOrNull { it.atMs }!!.odoKm)
    }

    @Test fun `what's my mileage says the figure the fuel log shows`() {
        device(demo = false)
        fuel.add(FuelFill(1, now - 9 * DAY, 30.0, 3_000, odoKm = 10_000)); fuel.add(FuelFill(2, now - DAY, 30.0, 3_100, odoKm = 10_430))
        val stats = FuelStats.of(fuel.all(), emptyList(), now, zone)
        val r = say("mileage kitna hai")
        assertTrue(r, r.contains(Fmt.dec(stats.kmPerL!!, 1)))             // FuelPanel's Mileage card
    }

    // ---- service reminders ---------------------------------------------------------------------------------------------

    @Test fun `oil change done is recorded today at the Canbox odometer, and what's due then agrees`() {
        device(demo = false, box = CanboxState(odometerKm = 48_213))          // a real Canbox: the demo's reading is never stored (qa-drive 58)
        val r = say("oil change ho gaya")
        val rec = service.all().single { it.item == ServiceItems.OIL }
        assertEquals(now, rec.doneMs); assertEquals(48_213, rec.odoKm)
        assertTrue(r, r.isNotBlank())
        val due = say("what's due")
        assertFalse("oil was just done: \"$due\"", due.lowercase().contains("oil change is due") || due.lowercase().contains("oil is due"))
    }

    @Test fun `insurance renewed last month is stored on that day, her reply names it, and what's due follows it`() {
        now = System.currentTimeMillis()                    // the planner dates "last month" by the phone's own clock, as the host does
        device(demo = false)
        val r = say("insurance renewed last month")
        val day = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().minusMonths(1)      // the planner's zone
        val rec = service.all().single { it.item == ServiceItems.INSURANCE }
        assertEquals(day, java.time.Instant.ofEpochMilli(rec.doneMs).atZone(zone).toLocalDate())
        assertTrue(r, r.contains(day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH))))
        val due = say("what's due")
        assertFalse("insurance is on record now: $due", due.contains("Insurance not recorded"))
    }

    @Test fun `a service date she cannot read stores nothing, not today`() {
        device(demo = false)
        val r = say("oil change done some time back")
        assertTrue("nothing recorded: ${service.all()}", service.all().isEmpty())
        assertTrue(r, r.contains("Service screen"))
    }

    // ---- where you parked (item 10) ----------------------------------------------------------------------------------------

    @Test fun `where did I park after a trip ended, with no word said about parking, and forget it`() {
        now = System.currentTimeMillis()                    // "25 minutes ago" is counted by the phone's own clock
        device(demo = false)
        val store = dev.kuntal.cockpit.data.MemoryParkedStore()
        val spot = dev.kuntal.cockpit.data.LatLon(12.9716, 77.5946)
        dev.kuntal.cockpit.data.Parking.tripEnded(store, spot, now - 25 * 60_000L)          // what the vehicle hub does when a trip is saved
        val here = dev.kuntal.cockpit.data.LatLon(12.9740, 77.5946)                         // about 270 m north
        val parking = dev.kuntal.cockpit.ParkingHost(store) { here }
        meg.host = object : Host(CarHost(data, { live }, { canbox }, { now }, { zone })), dev.kuntal.cockpit.voice.core.ParkedHost by parking {}
        val r = say("Hey Meg, where did I park?")
        assertTrue(r, r.startsWith("You parked 25 minutes ago, 270 metres from here."))
        say("forget where I parked")
        assertNull(store.get())
        assertTrue(say("where did I park").startsWith("You haven't told me where you parked"))
    }

    // ---- drives ---------------------------------------------------------------------------------------------------------

    @Test fun `how was my drive is the score on the Trips pill`() {
        device(demo = true)
        val shown = DriveScore.of(data.trips.all().first { DriveScore.of(it) != null })!!.total
        val r = say("how was my drive")
        assertTrue(r, r.contains("$shown"))
    }

    // ---- when the grammar misses: the chat model -------------------------------------------------------------------------

    @Test fun `a question the grammar does not know goes to the chat with the same readings the screen shows`() {
        device(demo = true, vehicle = sample(fuelPct = 35.0))
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Calm, "You're at 35 percent, enough for the office."), emptyList()), emptyList()) }
        val r = say("can I reach Mysore without stopping for petrol")
        assertEquals(35.0, brain.asked.single().second.car!!.fuelPct!!, 0.0)
        assertTrue(r, r.contains("35"))
    }

    @Test fun `the chat claiming a fill-up it never logged is not taken as done`() {
        device(demo = false)
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Calm, "Logged 25 litres."), emptyList()), emptyList()) }
        say("put in twenty five worth of petrol earlier today i think")
        assertTrue("nothing reached the fuel log", fuel.all().isEmpty())
        // What she says here is the model's own "Logged 25 litres." (a chat reply with no command is spoken as it is): reported to
        // the Meg team in docs/teams/car.md. The grammar now takes the fill-ups people say, so far fewer reach the chat at all.
    }

    @Test fun `the chat logging a fill-up through act stores it`() {
        device(demo = false)
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Calm, "Done."), listOf("filled 25 litres for 2500")), emptyList()) }
        say("I put twenty five litres in the car for twenty five hundred bucks earlier")
        assertEquals(25.0, fuel.all().single().litres, 0.0)
    }

    @Test fun `no chat key and offline, a car question still has its answer on the unit`() {
        brain.hasKey = false
        device(demo = true, vehicle = sample(fuelPct = 61.7))
        assertTrue(say("fuel kitna hai").contains("62 percent"))
    }

    @Test fun `the grammar reads every daily car phrase as its command`() {
        val expect = mapOf(
            "how much fuel is left" to "CarQuery(topic=Fuel)", "kitna petrol bacha hai" to "CarQuery(topic=Fuel)", "range" to "CarQuery(topic=Range)",
            "how many km left" to "CarQuery(topic=Range)", "tyre pressure" to "CarQuery(topic=Tyres)", "any fault codes" to "CarQuery(topic=Faults)",
            "check engine light" to "CarQuery(topic=Faults)", "how's the battery" to "CarQuery(topic=Battery)", "engine temperature" to "CarQuery(topic=Engine)",
            "find a petrol pump" to "FindNearby(query=petrol pump)", "petrol pump kitni door hai" to null,
        )
        for ((q, c) in expect) {
            val got = LocalGrammar.parse(q)?.command?.toString()
            if (c == null) assertFalse("\"$q\" must not be a car reading: $got", got?.startsWith("CarQuery") == true)
            else assertEquals(q, c, got)
        }
    }

    // ---- proactive alerts: once, not nagging, not again after a restart ------------------------------------------------------

    @Test fun `a fault code is announced once, and not again after the app restarts the next morning`() {
        val code = listOf(dev.kuntal.cockpit.data.Dtc("P0299", "Turbo underboost", dev.kuntal.cockpit.data.DtcStatus.Stored, "", null))
        val day1 = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts(dev.kuntal.cockpit.PrefsSeenCodes(app)))
        day1.faults(code, demo = false, nowMs = 0, on = true)
        assertNotNull(day1.tick(sample(), 1_000, null, on = true) { true })
        val day2 = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts(dev.kuntal.cockpit.PrefsSeenCodes(app)))   // a new process
        day2.faults(code, demo = false, nowMs = 0, on = true)
        assertNull("the same stored code is not news the next morning", day2.tick(sample(), 1_000, null, on = true) { true })
    }

    @Test fun `the service reminder is told once it is said, not when a call hides it`() {
        val puc = mapOf(ServiceItems.PUC to dev.kuntal.cockpit.voice.core.ServiceStage(5, 0))
        val t = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts())
        t.service("Service reminder: PUC certificate due today.", 0, on = true) { dev.kuntal.cockpit.ServiceTold(app).save(puc) }
        assertNull("on a call", t.tick(sample(), 1_000, null, on = true) { false })
        assertTrue("not said, so not told", dev.kuntal.cockpit.ServiceTold(app).load().isEmpty())
        assertNotNull(t.tick(sample(), 2_000, null, on = true) { true })
        assertEquals("the next start knows it", puc, dev.kuntal.cockpit.ServiceTold(app).load())
    }

    @Test fun `low fuel with a flaky fuel reading is said once in an hour of driving, not every quarter`() {
        val t = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts())
        var said = 0
        for (sec in 0 until 3_600) {
            val f = if (sec % 7 == 0) null else 9.0                                // the adapter misses the fuel PID now and then
            if (t.tick(sample(fuelPct = 9.0).let { it.copy(sample = it.sample!!.copy(fuelPct = f)) }, sec * 1_000L, null, on = true) { true } != null) said++
        }
        assertEquals(1, said)
    }

    @Test fun `no alert is said about a car that is not connected`() {
        val t = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts())
        val stale = sample(fuelPct = 3.0).copy(link = Link.Lost)
        for (sec in 0 until 120) assertNull(t.tick(stale, sec * 1_000L, null, on = true) { true })
    }

    // ---- the architect's review of parking (docs/teams/plans/review-car-guard.md on claude/team-arch) ----
    private val spot = dev.kuntal.cockpit.data.LatLon(12.9716, 77.5946)

    /** Her notes: "remember I parked on level 3", said as the driver gets out; the trip is saved only after three minutes at rest. */
    @Test fun theLevelSaidOnGettingOutIsStillTold() {
        val core = dev.kuntal.cockpit.CockpitCore.get(app)
        val f = java.io.File(app.filesDir, dev.kuntal.cockpit.data.Parking.FILE)
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setLastKnownLocation("gps", loc(spot, 0))
        val saved = System.currentTimeMillis(); val stopped = saved - 180_000L
        @Suppress("UNCHECKED_CAST")
        val hook = dev.kuntal.cockpit.data.VehicleHub::class.java.getDeclaredField("onTripSaved").apply { isAccessible = true }.get(core.hub) as (dev.kuntal.cockpit.data.TripRecord) -> Unit
        hook(dev.kuntal.cockpit.data.TripRecord(1, stopped - 1_200_000, stopped, 9.0, 30.0, 60.0, null, null, emptyList(), emptyList()))
        val got = dev.kuntal.cockpit.data.FileParkedStore(f).get()
        val note = dev.kuntal.cockpit.voice.core.Memo(1, stopped + 20_000, "I parked on level 3")
        fun told(atMs: Long) = dev.kuntal.cockpit.voice.core.Planner.plan(
            dev.kuntal.cockpit.voice.core.MegCommand.Recall(dev.kuntal.cockpit.voice.core.MemoryPhrases.PARK),
            dev.kuntal.cockpit.voice.core.PlanContext(dev.kuntal.cockpit.voice.core.Lang.En, parked = { dev.kuntal.cockpit.voice.core.ParkedFacts(spot.lat, spot.lon, atMs, 270) }, memos = { listOf(note) }, nowMs = { saved + 1_500_000 }),
        ).toString()
        assertTrue("control", "evel 3" in told(stopped))
        assertTrue(told(got!!.atMs), "evel 3" in told(got!!.atMs))
    }

    private fun loc(p: dev.kuntal.cockpit.data.LatLon, ageMs: Long) = android.location.Location("gps").apply {
        latitude = p.lat; longitude = p.lon; time = System.currentTimeMillis() - ageMs
        elapsedRealtimeNanos = (android.os.SystemClock.elapsedRealtime() - ageMs) * 1_000_000
    }

    /** The driver walked off with the phone; the GPS had stopped at the car. */
    @Test fun howFarIsFromWhereTheyAreNow() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(lm).setLocationEnabled(true); shadowOf(lm).setProviderEnabled("gps", true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(60))
        val feed = dev.kuntal.cockpit.source.LocationFeed(app)
        feed.hold("nav"); shadowOf(lm).simulateLocation(loc(spot, 0)); idle()
        assertEquals("control: the feed follows", spot.lat, feed.fix.value!!.lat, 1e-6)
        feed.release("nav")
        val store = dev.kuntal.cockpit.data.MemoryParkedStore(); dev.kuntal.cockpit.data.Parking.tripEnded(store, spot, System.currentTimeMillis())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(25))
        shadowOf(lm).setLastKnownLocation("gps", loc(dev.kuntal.cockpit.data.LatLon(12.9740, 77.5946), 1_000))     // 270 m north
        val asWired = dev.kuntal.cockpit.ParkingHost.of(store, feed).parked()!!.metres          // as CockpitApp wires it
        val fresh = dev.kuntal.cockpit.ParkingHost(store) { feed.fresh(dev.kuntal.cockpit.data.Parking.MAX_FIX_AGE_MS) }.parked()!!.metres
        assertEquals("control", 267.0, fresh!!.toDouble(), 5.0)
        assertEquals(267.0, asWired!!.toDouble(), 5.0)
    }

    /** No screen hosts her (Android destroyed the activity): nothing can be forgotten, so she must not say it was. */
    @Test fun forgottenIsOnlySaidWhenItIs() {
        device(demo = false)
        val store = dev.kuntal.cockpit.data.MemoryParkedStore(dev.kuntal.cockpit.data.ParkedSpot(spot, 1_000))
        val parking = dev.kuntal.cockpit.ParkingHost(store) { null }
        meg.host = object : Host(CarHost(data, { live }, { canbox }, { now }, { zone })), dev.kuntal.cockpit.voice.core.ParkedHost by parking {}
        meg.host = null
        val s = say("forget where I parked")
        assertTrue(s, store.get() == null || "forgotten" !in s)
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
        const val SETTLE_S = 3L
        const val DAY = 86_400_000L
    }

    // ---- production audit: a fault code is told when it was said, not when it was read ----
    private fun dtc(code: String) = dev.kuntal.cockpit.data.Dtc(code, "Something $code", dev.kuntal.cockpit.data.DtcStatus.Stored, "", null)
    private fun ticker() = dev.kuntal.cockpit.AlertTicker(dev.kuntal.cockpit.data.CarAlerts(dev.kuntal.cockpit.PrefsSeenCodes(app)))
    private fun dev.kuntal.cockpit.AlertTicker.read(at: Long, vararg codes: String, on: Boolean = true) = faults(codes.map(::dtc), demo = false, nowMs = at, on = on)
    private fun dev.kuntal.cockpit.AlertTicker.say(at: Long, free: Boolean = true, on: Boolean = true) = tick(sample(), at, null, on = on) { free }?.says

    @Test fun `a code read during a call that never got out is said at the next start, once`() {
        ticker().run { read(0, "P0299"); assertNull(say(1_000, free = false)) }           // and the unit loses power
        ticker().run { read(0, "P0299"); assertTrue(say(1_000).orEmpty().contains("P0299")) }
        ticker().run { read(0, "P0299"); assertNull(say(1_000)) }
    }

    @Test fun `two codes read one after the other during a call are one line that counts both`() {
        val t = ticker()
        t.read(0, "P0299"); t.say(1_000, free = false)
        t.read(300_000, "P0299", "P0420"); t.say(301_000, free = false)
        val said = t.say(302_000).orEmpty()
        assertTrue(said, "2 new fault codes" in said)
        assertNull(t.say(303_000))
    }

    @Test fun `a stop code waits through a long call, and one that has gone is not said`() {
        val t = ticker()
        for (m in 0..14) { if (m % 5 == 0) t.read(m * 60_000L, "P0524"); assertNull(t.say(m * 60_000L + 1, free = false)) }
        assertTrue(t.say(900_000).orEmpty().contains("P0524"))
        val gone = ticker()
        gone.read(0, "P0299", "P0524"); gone.say(1_000, free = false)
        gone.read(300_000)
        assertNull(gone.say(301_000))
    }

    @Test fun `a code whose line a call cut off is said again, also after a restart`() {
        val t = ticker()
        t.read(0, "P0299")
        assertNotNull(t.say(1_000)); t.cutOff()
        t.read(300_000, "P0299")
        assertNull(t.say(301_000, free = false))
        val next = ticker()
        next.read(0, "P0299")
        assertNotNull(next.say(1_000))
    }

    @Test fun `with car alerts off the codes count as told`() {
        ticker().read(0, "P0299", on = false)
        ticker().run { read(0, "P0299"); assertNull(say(1_000)) }
        ticker().run { read(0, "P0299", "P0420"); say(1_000, free = false); say(2_000, on = false) }      // switched off while it waits
        ticker().run { read(0, "P0299", "P0420"); assertNull(say(1_000)) }
    }
}
