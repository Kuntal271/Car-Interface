package dev.kuntal.cockpit

import android.content.Context
import dev.kuntal.cockpit.data.AlertKind
import dev.kuntal.cockpit.data.AlertQueue
import dev.kuntal.cockpit.data.CarAlert
import dev.kuntal.cockpit.data.CarAlerts
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FuelEstimate
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.SeenCodes
import dev.kuntal.cockpit.data.ServiceDue
import dev.kuntal.cockpit.data.ServiceRecord
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.ServiceStage
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** What Meg knows about the car and the fuel log, built from the app's own state (docs/VOICE.md, "Car talk"). */
object MegCar {

    /** Null when no vehicle data is coming in: she then says the adapter is not connected rather than reading stale numbers. */
    /**
     * What is playing, for her chat: "Tum Hi Ho by Arijit Singh on YouTube Music, 1:14 of 4:28, paused; next: Raabta by Arijit
     * Singh", or why there is no track (no access, nothing playing), so the model never guesses a song (data/MediaFacts.kt).
     */
    fun playing(data: CockpitData): String = dev.kuntal.cockpit.data.MediaFacts.of(data.media).line()

    /**
     * The car as Meg reads it: OBD readings while a vehicle is connected, and the tyre pressures when the Canbox sends them (a
     * phone with no adapter but the demo Canbox still knows its tyres). Null when neither is there.
     */
    fun car(s: VehicleUiState, data: CockpitData, tyresBar: List<Double>? = null): CarFacts? {
        val smp = s.sample?.takeIf { s.link == Link.Connected || s.link == Link.Simulated }
        if (smp == null) return tyresBar?.takeIf { it.isNotEmpty() }?.let { CarFacts(tyresBar = it) }
        val kmpl = stats(data).kmPerL
        return CarFacts(
            coolantC = smp.coolantC, batteryV = smp.batteryV, running = (smp.rpm ?: 0.0) >= CarAlerts.ENGINE_RUNNING_RPM,
            fuelPct = smp.fuelPct, rangeKm = FuelEstimate.range(smp.fuelPct, kmpl)?.km,
            faults = data.diag?.faults()?.map { it.code }, tyresBar = tyresBar, demoFaults = data.diag?.demo == true,
        )
    }

    fun fuel(data: CockpitData): FuelFacts = stats(data).let { FuelFacts(it.fills, it.kmPerL, it.rupeesPerKm, it.monthRupees, it.monthLitres, demo = it.demo) }

    fun stats(data: CockpitData, nowMs: Long = System.currentTimeMillis()): FuelStats = FuelStats.of(data.fuel.all(), data.trips.all(), nowMs)

    fun service(data: CockpitData, odoKm: Int?, nowMs: Long = System.currentTimeMillis()): List<ServiceLine> =
        ServiceDue.lines(data.service.all(), odoKm, data.trips.all(), nowMs, ZoneId.systemDefault())

    /** False (nothing recorded) while the unit's clock is not set yet: see [WallClock]. */
    fun markServiced(data: CockpitData, item: String, odoKm: Int?, now: Long = System.currentTimeMillis()): Boolean {
        if (!WallClock.plausible(now)) return false
        data.service.put(ServiceRecord(item, now, odoKm))
        return true
    }

    /**
     * [item] done on [date] (or, with [expiry], insurance or PUC running out on it), by the Service panel's date or a date said to Meg.
     * False (nothing recorded) while the clock is not set: "a month ago" and "never in the future" both need today.
     */
    fun markServicedOn(
        data: CockpitData, item: String, date: LocalDate, odoKm: Int?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(),
        expiry: Boolean = false,
    ): Boolean {
        if (!WallClock.plausible(now)) return false
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        data.service.put(dev.kuntal.cockpit.data.ServiceDates.record(item, date, today, zone, odoKm, expiry))
        return true
    }

    /** False (nothing logged) while the unit's clock is not set yet. */
    fun log(data: CockpitData, litres: Double, rupees: Int?, odoKm: Int?, now: Long = System.currentTimeMillis()): Boolean {
        if (!WallClock.plausible(now)) return false
        data.fuel.add(FuelFill(now, now, litres, rupees, odoKm))
        return true
    }

    /** [odoKm] from the Canbox, or null when it is the demo's invented one: no invented reading is ever written to a log. */
    fun realOdo(data: CockpitData, odoKm: Int?): Int? = odoKm.takeIf { !data.demo }

    /** Message for the screens when a record was refused because the clock is not set. */
    const val CLOCK_NOT_SET = "The unit's clock isn't set yet, so it can't be dated. Try again once it shows the right time."
}

/**
 * The car half of Meg's host (what CockpitApp registers): the live readings, the Canbox, the fuel and service logs and the trips.
 * One class, so the end-to-end tests drive the same code the app does. [now] is the wall clock.
 */
class CarHost(
    private val data: CockpitData,
    private val live: () -> VehicleUiState,
    private val canbox: () -> dev.kuntal.cockpit.data.CanboxState?,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : dev.kuntal.cockpit.voice.android.MegCarHost {
    override fun car() = MegCar.car(live(), data, canbox()?.tyresBar)
    override fun fuel() = MegCar.stats(data, now()).let {
        FuelFacts(it.fills, it.kmPerL, it.rupeesPerKm, it.monthRupees, it.monthLitres, dev.kuntal.cockpit.data.OdoRule.before(data.fuel.all(), 0.0), it.demo,
            data.fuel.all().firstNotNullOfOrNull { f -> f.perLitre })
    }
    /**
     * The odometer goes by the fuel form's rule ([OdoRule]): one said lower than the last fill's, or a jump that cannot be true, is
     * refused (the form asks about a jump; Meg cannot yet). The Canbox's own reading is only kept when the rule takes it.
     */
    override fun logFuel(litres: Double, rupees: Int?, odoKm: Int?, jumpOk: Boolean): dev.kuntal.cockpit.data.FuelLogged {
        val before = dev.kuntal.cockpit.data.OdoRule.before(data.fuel.all(), litres)
        val check = { km: Int -> dev.kuntal.cockpit.data.OdoRule.check(km, before) }
        // a jump the driver said yes to is kept, as the form keeps it ([jumpOk])
        val asked = { c: dev.kuntal.cockpit.data.OdoCheck -> c is dev.kuntal.cockpit.data.OdoCheck.Jump || c is dev.kuntal.cockpit.data.OdoCheck.BelowDoubtful }
        val said = odoKm?.let(check)?.takeUnless { jumpOk && asked(it) }
        if (said != null && said != dev.kuntal.cockpit.data.OdoCheck.Ok) return dev.kuntal.cockpit.data.FuelLogged.OdoRefused(said)
        val odo = odoKm ?: realOdo?.takeIf { check(it) == dev.kuntal.cockpit.data.OdoCheck.Ok }
        return if (MegCar.log(data, litres, rupees, odo, now())) dev.kuntal.cockpit.data.FuelLogged.Saved else dev.kuntal.cockpit.data.FuelLogged.NotSaved
    }
    override val lastDrive: (dev.kuntal.cockpit.data.SavedKind?, dev.kuntal.cockpit.data.SavedKind?) -> dev.kuntal.cockpit.voice.core.DriveTrip? =
        { to, from ->
            data.trips.all().firstOrNull { (to == null || it.ends?.to == to) && (from == null || it.ends?.from == from) }     // newest first
                ?.let { dev.kuntal.cockpit.voice.core.DriveTrip(it.ends?.label(), it.distanceKm, it.durationSec / MegCockpit.SECONDS_PER_MINUTE) }
        }
    override fun service() = MegCar.service(data, canbox()?.odometerKm, now())
    override fun markServiced(item: String): Boolean = MegCar.markServiced(data, item, realOdo, now())
    override fun markServicedOn(item: String, epochDay: Long): Boolean =
        MegCar.markServicedOn(data, item, LocalDate.ofEpochDay(epochDay), realOdo, now(), zone())

    /** The Canbox's odometer, for what is written to the driver's own logs: never the demo's invented one (qa-drive 58). */
    private val realOdo: Int? get() = MegCar.realOdo(data, canbox()?.odometerKm)
    override fun clockSet(): Boolean = WallClock.plausible(now())
    override fun drive() = dev.kuntal.cockpit.data.DriveScore.facts(data.trips.all(), now(), zone())
    override fun playing() = MegCar.playing(data)
    override fun playingFacts() = dev.kuntal.cockpit.data.MediaFacts.of(data.media)
}

/** Where the car was left when the last trip ended ([store]), and where the unit is now ([here]), for Meg (backlog item 10). */
class ParkingHost(
    private val store: dev.kuntal.cockpit.data.ParkedStore,
    private val here: () -> dev.kuntal.cockpit.data.LatLon?,
) : dev.kuntal.cockpit.voice.core.ParkedHost {
    override fun parked(): dev.kuntal.cockpit.voice.core.ParkedFacts? = store.get()?.let { s ->
        val m = here()?.takeIf { it.valid }?.let { dev.kuntal.cockpit.data.MapMath.distanceM(it, s.at).roundToInt() }
        dev.kuntal.cockpit.voice.core.ParkedFacts(s.at.lat, s.at.lon, s.atMs, m)
    }
    override fun hereNow() = here()?.takeIf { it.valid }?.let { dev.kuntal.cockpit.voice.core.HereFacts(it.lat, it.lon) }
    override fun forgetParked(): Boolean = store.get()?.let { store.clear(); true } ?: false

    companion object {
        /** Where the driver is now: a fix no older than two minutes. lastKnown() gave the spot itself, followed last ("0 metres"). */
        fun of(store: dev.kuntal.cockpit.data.ParkedStore, feed: dev.kuntal.cockpit.source.LocationFeed) =
            ParkingHost(store) { feed.fresh(dev.kuntal.cockpit.data.Parking.MAX_FIX_AGE_MS) }
    }
}

/** How far each service item had come when the start-up reminder last named it ([ServiceStages]): "puc=5:0,oil=0:1". */
class ServiceTold(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("meg_alerts", Context.MODE_PRIVATE)
    fun load(): Map<String, ServiceStage> = prefs.getString(KEY, "").orEmpty().split(',').mapNotNull { e ->
        ServiceStage.of(e.substringAfter('='))?.let { e.substringBefore('=') to it }
    }.toMap()
    fun save(told: Map<String, ServiceStage>) =
        prefs.edit().putString(KEY, told.entries.joinToString(",") { "${it.key}=${it.value.code()}" }).apply()
    private companion object { const val KEY = "serviceTold" }
}

/** The codes already announced, in the app's preferences: one comma-separated string. */
class PrefsSeenCodes(ctx: Context) : SeenCodes {
    private val prefs = ctx.applicationContext.getSharedPreferences("meg_alerts", Context.MODE_PRIVATE)
    override fun load(): Set<String> = prefs.getString(KEY, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
    override fun save(codes: Set<String>) { prefs.edit().putString(KEY, codes.sorted().joinToString(",")).apply() }
    private companion object { const val KEY = "seen" }
}

/**
 * One second of the alert loop: the readings through [CarAlerts], into the queue, and the most urgent waiting alert out when Meg
 * is free. [kmPerL] is the fuel log's mileage (for the range), refreshed by the caller. Main thread only.
 */
class AlertTicker(private val alerts: CarAlerts, private val queue: AlertQueue = AlertQueue()) {
    fun faults(codes: List<dev.kuntal.cockpit.data.Dtc>?, demo: Boolean, nowMs: Long, on: Boolean) {
        if (codes == null) return
        val a = alerts.faults(codes, if (demo) CarAlerts.DEMO_PREFIX else "", told = !on)
        // the line that waits is made again at each read: it names and counts every code not told yet, and none that has gone
        queue.retain { it.kind !in CODES }
        if (a == null || !on) return
        // a made-up code is never said as the car's own (night S11)
        queue.add(if (demo) a.copy(says = CarAlerts.demoSaid(a.says, alerts.lang)) else a, nowMs)
    }

    private var lastKind: AlertKind? = null

    /** The alert given last was cut off by a call: said again after it, while it is not too old. */
    fun cutOff() {
        queue.putBack()
        if (lastKind in CODES) alerts.codes.unsaid()
    }

    private var onServiceSaid: () -> Unit = {}

    /** The start-up service reminder: said after any car alert, like one. [said] runs when it goes out: one lost behind a call is not told. */
    fun service(says: String?, nowMs: Long, on: Boolean, said: () -> Unit = {}) {
        if (says == null || !on) return
        onServiceSaid = said
        queue.add(CarAlert(AlertKind.Service, says), nowMs)
    }

    /**
     * The alert to say now, or null. [free]: Meg is idle, there is no call and (for all but [AlertKind.EngineStop]) no turn is being
     * taken. What waited is said with today's reading, and dropped once it no longer holds (an engine that has cooled, a refill).
     */
    fun tick(s: VehicleUiState, nowMs: Long, kmPerL: Double?, on: Boolean, free: (AlertKind) -> Boolean): CarAlert? {
        val live = s.link == Link.Connected || s.link == Link.Simulated
        val fresh = if (live) alerts.check(s.sample, nowMs, kmPerL) else emptyList()
        if (!on) { queue.clear(); alerts.codes.said(); return null }           // switched off: nothing stale is said when it comes back on
        fresh.forEach { queue.add(it, nowMs) }
        if (live) queue.confirm(nowMs) { dev.kuntal.cockpit.data.AlertHolds.holds(it.kind, s.sample) }
        val best = queue.peek(nowMs) ?: return null
        if (!free(best.kind)) return null
        queue.next(nowMs)
        lastKind = best.kind
        if (best.kind == AlertKind.Service) onServiceSaid()
        if (best.kind in CODES) alerts.codes.said()
        return if (live) dev.kuntal.cockpit.data.AlertWords.again(best, s.sample, kmPerL, alerts.temp, alerts.dist, alerts.lang) else best
    }

    private companion object { val CODES = setOf(AlertKind.FaultStop, AlertKind.NewFault) }
}

/**
 * Cockpit's own screens and settings as Meg's chat is told them (ADR-0016, the part without the accessibility service), so "what's
 * on this screen?" and "which theme is on?" are answered about Cockpit itself. Readings in the units the screens show.
 */
object MegCockpit {
    /** The screen [dest] (a Dest name) with its key figures: the Drive gauges, the last trip, the car's readings, what is playing. */
    fun screen(dest: String, s: VehicleUiState, data: CockpitData, speed: dev.kuntal.cockpit.data.SpeedUnit, temp: dev.kuntal.cockpit.data.TempUnit): String {
        val smp = s.sample?.takeIf { s.link == Link.Connected || s.link == Link.Simulated }
        val figures = when (dest) {
            "Drive", "Home", "Split" -> smp?.let { gauges(it, speed, temp) }
            "Trips" -> data.trips.all().firstOrNull()?.let { lastTrip(it, speed) }
            "Car", "Diagnostics" -> smp?.let { car(it, data, temp) }
            "Media" -> "playing ${MegCar.playing(data)}"
            else -> null
        }
        val name = SCREEN_NAMES[dest] ?: dest
        return "the $name screen is open" + figures?.let { ": $it" }.orEmpty() + "."
    }

    /** Theme, units, wake words, voice and chat, as Settings shows them. */
    fun settings(st: dev.kuntal.cockpit.data.Settings, theme: String): String {
        val wake = if (st.wakeByVoice) dev.kuntal.cockpit.voice.core.WakePhrase.ALL.joinToString(", ") { it.label } else "off"
        val voice = dev.kuntal.cockpit.voice.core.CloudVoices.of(st.megVoice)?.name ?: "the phone's own voice"
        return "theme $theme; speed in ${dev.kuntal.cockpit.data.Units.label(st.speedUnit)}, temperature in " +
            "${dev.kuntal.cockpit.data.Units.label(st.tempUnit)}, pressure in ${dev.kuntal.cockpit.data.Units.label(st.pressureUnit)}; " +
            "wake words: $wake; Meg's voice: $voice; chat ${if (st.megChat) "on" else "off"}. " +
            // every other setting, from the table she changes them with (PrefTable), and Home's layout
            "Also: ${dev.kuntal.cockpit.voice.core.PrefPlan.facts(st)}; Home shows ${st.home.tiles.joinToString { it.label }} tiles, shortcuts " +
            st.home.links.joinToString { it.removePrefix(dev.kuntal.cockpit.data.HomeLayout.APP) } + "." + if (st.carData) "" else NO_CAR
    }

    private fun gauges(v: dev.kuntal.cockpit.vehicle.VehicleSample, speed: dev.kuntal.cockpit.data.SpeedUnit, temp: dev.kuntal.cockpit.data.TempUnit): String =
        listOfNotNull(
            v.speedKmh?.let { "${dev.kuntal.cockpit.data.Units.speed(it, speed).toInt()} ${dev.kuntal.cockpit.data.Units.label(speed)}" },
            v.rpm?.let { "${it.toInt()} rpm" },
            v.coolantC?.let { "coolant ${dev.kuntal.cockpit.data.Units.temp(it, temp).toInt()}${dev.kuntal.cockpit.data.Units.label(temp)}" },
            v.fuelPct?.let { "fuel ${it.toInt()}%" },
        ).joinToString(", ").ifEmpty { "no readings yet" }

    private fun lastTrip(t: dev.kuntal.cockpit.data.TripRecord, speed: dev.kuntal.cockpit.data.SpeedUnit): String {
        val unit = if (speed == dev.kuntal.cockpit.data.SpeedUnit.MPH) "miles" else "km"
        val dist = "%.1f".format(java.util.Locale.US, dev.kuntal.cockpit.data.Units.distance(t.distanceKm, speed))
        val avg = dev.kuntal.cockpit.data.Units.speed(t.avgKmh, speed).toInt()
        val top = dev.kuntal.cockpit.data.Units.speed(t.topKmh, speed).toInt()
        val name = t.ends?.label()?.let { " ($it)" }.orEmpty()
        return "the last trip$name was $dist $unit in ${t.durationSec / SECONDS_PER_MINUTE} min, average $avg and top $top " +
            dev.kuntal.cockpit.data.Units.label(speed)
    }

    private fun car(v: dev.kuntal.cockpit.vehicle.VehicleSample, data: CockpitData, temp: dev.kuntal.cockpit.data.TempUnit): String {
        val faults = data.diag?.faults()?.map { it.code }
        return listOfNotNull(
            v.batteryV?.let { "battery %.1f V".format(java.util.Locale.US, it) },
            v.coolantC?.let { "coolant ${dev.kuntal.cockpit.data.Units.temp(it, temp).toInt()}${dev.kuntal.cockpit.data.Units.label(temp)}" },
            faults?.let { if (it.isEmpty()) "no fault codes" else "fault codes ${it.joinToString()}" },
        ).joinToString(", ").ifEmpty { "no readings yet" }
    }

    /** The car's speed while vehicle data is coming in; null otherwise (no adapter: screen control cannot tell it moves). */
    fun speedKmh(s: VehicleUiState): Double? = s.sample?.speedKmh?.takeIf { s.link == Link.Connected || s.link == Link.Simulated }

    /** So the chat never invents a fuel level or offers to read a fault code in the build that cannot (Cockpit Lite). */
    private const val NO_CAR = " This version reads nothing from the car: no engine, fuel level, battery, tyre or fault readings; speed and " +
        "trips come from the GPS, and the driver logs fuel and service by voice or on screen."
    const val SECONDS_PER_MINUTE = 60
    private val SCREEN_NAMES = mapOf("Split" to "Maps and music", "PhoneDemo" to "Phone", "RadioDemo" to "Radio")
}
