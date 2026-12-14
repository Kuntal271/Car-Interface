package dev.kuntal.cockpit.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Canbox data: doors, lights, climate, parking radar, steering, tyres, behind [CanboxSource]. [MockCanbox] is the labelled demo car;
 * [FrameCanboxSource] maps decoded Raise-Ford frames (the :vehicle canbox decoder). The link from the unit to Android is still open. Every field the car
 * may never send is nullable: a null is hidden by the screens, never shown as zero.
 */

enum class Door(val label: String) {
    FrontLeft("Front left door"), FrontRight("Front right door"), RearLeft("Rear left door"), RearRight("Rear right door"),
    Trunk("Tailgate"), Bonnet("Bonnet"),
}

enum class Headlights(val label: String) { Off("Off"), Parking("Parking"), Low("Low beam"), High("High beam") }
enum class Ignition(val label: String) { Off("Off"), Accessory("Accessory"), On("On") }

/**
 * [setC] null with [lo] / [hi] = the LO / HI end stop (shown as the word, never as a temperature); null without either = unknown.
 * [fan] null = the car sent a level outside 0..[fanMax] (shown as unknown, not as the top speed).
 */
data class Climate(
    val acOn: Boolean, val setC: Double?, val fan: Int?, val fanMax: Int = 7,
    val face: Boolean = false, val feet: Boolean = false, val defrost: Boolean = false, val recirc: Boolean = false,
    val lo: Boolean = false, val hi: Boolean = false,
) {
    /** The set point as the screens print it: "LO", "HI", the number in [tu], or null (unknown: the screen shows a dash). */
    fun setText(tu: TempUnit): String? = when {
        lo -> "LO"
        hi -> "HI"
        else -> setC?.let { Fmt.dec(Units.temp(it, tu), 1) }
    }

    companion object {
        /** Lit segments of an [n]-segment fan bar: the level scaled to this car's own top speed (a 4-speed fan at 4 is full, not 4 of 7). */
        fun fanSegments(c: Climate, n: Int): Int {
            val f = c.fan ?: return 0
            if (c.fanMax <= 0) return 0
            return Fmt.lit(f.toDouble() / c.fanMax, n)
        }
    }
}

/** Tyre pressures the screens pick out: a road tyre on this car runs about 2.2 to 2.5 bar cold. */
object Tyres {
    const val LOW_BAR = 1.9
    const val HIGH_BAR = 3.0
    /** Too soft or too hard to drive on as it is; a damaged reading (NaN) is not a warning. */
    fun warn(bar: Double): Boolean = bar.isFinite() && (bar < LOW_BAR || bar > HIGH_BAR)
}

/** Parking radar: four sensors per bumper, left to right, level 0 (clear) .. 3 (closest). */
data class Radar(val front: List<Int> = List(4) { 0 }, val rear: List<Int> = List(4) { 0 }) {
    val frontMax: Int get() = front.maxOrNull() ?: 0
    val rearMax: Int get() = rear.maxOrNull() ?: 0
    val nearestFrontM: Double? get() = distanceM(frontMax)
    val nearestRearM: Double? get() = distanceM(rearMax)

    /** Where the nearest rear obstacle is: index 0..3 of the strongest sensor (first one on a tie), or null when clear. */
    val rearIndex: Int? get() = strongest(rear)
    val frontIndex: Int? get() = strongest(front)

    // Only the four places a bumper has: a frame with more entries put the Parking marker at index 8 of 4 and stopped the screen.
    private fun strongest(l: List<Int>): Int? = (0 until minOf(l.size, SENSORS)).maxByOrNull { l[it] }?.takeIf { l[it] > 0 }

    companion object {
        /** A sensor level as a distance. The Canbox sends levels, not metres, so these are the nominal band edges. */
        fun distanceM(level: Int): Double? = when (level) { 3 -> 0.6; 2 -> 1.2; 1 -> 1.8; else -> null }      // anything else: no reading
        /** A level from a source: 0..3 as is; anything else (0xFF "no reading", noise) is clear, never the closest band. */
        fun level(v: Int): Int = if (v in 0..MAX_LEVEL) v else 0
        const val MAX_LEVEL = 3
        const val SENSORS = 4
        fun place(i: Int?): String = when (i) { 0 -> "Left"; 1 -> "Centre-left"; 2 -> "Centre-right"; 3 -> "Right"; else -> "Clear" }
    }
}

data class CanboxState(
    val doorsOpen: Set<Door> = emptySet(),
    val headlights: Headlights? = null,
    val fog: Boolean? = null,
    val handbrake: Boolean? = null,
    val driverBelt: Boolean? = null,
    val ignition: Ignition? = null,
    val steeringDeg: Int? = null,                 // negative = left
    val odometerKm: Int? = null,
    val outsideC: Double? = null,
    val climate: Climate? = null,
    val tyresBar: List<Double>? = null,           // front left, front right, rear left, rear right
    val radar: Radar? = null,
    val reverse: Boolean = false,
    val batteryV: Double? = null,
    val locked: Boolean? = null,                  // central locking; null = the car does not say
    val key: KeyPress? = null,                    // the last steering-wheel key event (Meg listens on a PICKUP hold)
) {
    /** "Rear left door open", "2 doors open", or null when everything is shut. */
    val doorSummary: String?
        get() = when (doorsOpen.size) { 0 -> null; 1 -> doorsOpen.first().label + " open"; else -> "${doorsOpen.size} doors open" }
}

/** A steering-wheel key event: [code] as the Canbox sends it, [state] 0 release, 1 press, 2 hold; [seq] tells repeats apart. */
data class KeyPress(val code: Int, val state: Int, val seq: Long) {
    /** Starts a Meg turn: the first PICKUP hold. A Canbox that repeats the hold frame while the key stays down must not restart her mic. */
    fun wakesMeg(previous: KeyPress?): Boolean = startsPickupHold(previous, this)

    companion object {
        const val PICKUP = 0x52; const val HOLD = 2

        /** True when [cur] starts a PICKUP hold. A Canbox may repeat the hold frame while the key is down: that is one hold, not many. */
        fun startsPickupHold(prev: KeyPress?, cur: KeyPress?): Boolean =
            cur != null && cur.code == PICKUP && cur.state == HOLD && !(prev != null && prev.code == PICKUP && prev.state == HOLD)
    }
}

interface CanboxSource {
    /** Emits when something changes. Never completes. */
    fun states(): Flow<CanboxState>
}

/**
 * Scripted, deterministic car: a pure function of time ([at]), so JVM tests and snapshot screenshots see exactly the same car.
 * A loop of [LOOP_MS]: the rear left door opens and closes, the climate set point and fan change, the car reverses towards a wall
 * (radar sweep), the tailgate opens. [seed] only changes the tyre pressures (a few hundredths of a bar) and the odometer.
 */
class MockCanbox(private val seed: Long = 1L, private val tickMs: Long = 500L) : CanboxSource {
    companion object {
        const val LOOP_MS = 90_000L

        /** Radar frames of the reverse manoeuvre: (time in loop, rear levels). */
        private val REVERSE = listOf(
            36_000L to listOf(0, 0, 0, 0), 39_000L to listOf(0, 1, 1, 0), 42_000L to listOf(1, 2, 2, 1),
            45_000L to listOf(1, 2, 3, 1), 48_000L to listOf(0, 1, 2, 0), 50_000L to listOf(0, 0, 1, 0), 52_000L to listOf(0, 0, 0, 0),
        )
    }

    private fun jitter(i: Int): Double = ((seed * 31 + i * 17) % 7 - 3) / 100.0       // -0.03 .. +0.03 bar

    fun at(tMs: Long): CanboxState {
        val t = ((tMs % LOOP_MS) + LOOP_MS) % LOOP_MS
        val doors = buildSet {
            if (t in 6_000 until 14_000) add(Door.RearLeft)
            if (t in 60_000 until 66_000) add(Door.Trunk)
        }
        val reversing = t in 36_000 until 52_000
        val rear = if (reversing) REVERSE.lastOrNull { it.first <= t }?.second ?: List(4) { 0 } else List(4) { 0 }
        val setC = when { t in 20_000 until 32_000 -> 21.5; else -> 22.0 }
        val fan = when { t in 26_000 until 32_000 -> 4; else -> 3 }
        val base = doubleArrayOf(2.3, 2.3, 2.4, 2.2)
        return CanboxState(
            doorsOpen = doors,
            headlights = Headlights.Low, fog = false, handbrake = false, driverBelt = true, ignition = Ignition.On,
            steeringDeg = (-4 + 12 * sin(t / 4000.0)).roundToInt(),
            odometerKm = 48_213 + (seed % 100).toInt(),
            outsideC = 31.0,
            climate = Climate(acOn = true, setC = setC, fan = fan, face = true, recirc = true),
            tyresBar = List(4) { ((base[it] + jitter(it)) * 100).roundToInt() / 100.0 },
            radar = Radar(front = if (reversing) List(4) { 0 } else listOf(0, 1, 1, 0), rear = rear),
            reverse = reversing,
            batteryV = 14.2,
            locked = false,
        )
    }

    override fun states(): Flow<CanboxState> = flow {
        var t = 0L
        while (true) { emit(at(t)); delay(tickMs); t += tickMs }
    }.distinctUntilChanged()
}

/**
 * The real Canbox, from decoded frames ([dev.kuntal.cockpit.vehicle.canbox.RaiseFord]). Only what the dialect sends is filled in;
 * everything else stays null and is hidden. How the bytes reach Android (vendor service, UART bridge) is decided after recon on the
 * unit (docs/CANBOX-FRAMES.md section 6), so this takes any stream of readings.
 */
class FrameCanboxSource(private val readings: Flow<dev.kuntal.cockpit.vehicle.canbox.CanboxReading>) : CanboxSource {
    override fun states(): Flow<CanboxState> = readings.map(::toState).distinctUntilChanged()

    companion object {
        private const val FAN_STEPS = 7
        /** The signed byte spans -128..127 C; outside this window it is a filler ("not available") or noise, not weather. */
        private val OUTSIDE_PLAUSIBLE_C = -40.0..85.0

        fun toState(r: dev.kuntal.cockpit.vehicle.canbox.CanboxReading): CanboxState {
            val doors = buildSet {
                val open = listOf(
                    r.doorFrontLeft to Door.FrontLeft, r.doorFrontRight to Door.FrontRight, r.doorRearLeft to Door.RearLeft,
                    r.doorRearRight to Door.RearRight, r.tailgate to Door.Trunk,
                )
                for ((isOpen, door) in open) if (isOpen == true) add(door)
            }
            val climate = r.climate?.let { c ->
                if (!c.power) Climate(acOn = false, setC = null, fan = 0)
                else Climate(
                    acOn = c.acOn, setC = c.setC, fan = c.fan.takeIf { c.fanValid && it in 0..FAN_STEPS },
                    face = c.face, feet = c.feet, defrost = c.defrost, recirc = c.recirc, lo = c.lo, hi = c.hi,
                )
            }
            val clear = Radar().rear
            // Sensors the car has switched off give no reading: the last frame before reverse was left kept "0.6 m · Close" on screen.
            val rear = r.rearRadar.takeIf { r.rearRadarOn != false }
            val front = r.frontRadar.takeIf { r.frontRadarOn != false }
            val radar = if (rear == null && front == null) null
                else Radar(front = front?.map(Radar::level) ?: clear, rear = rear?.map(Radar::level) ?: clear)
            return CanboxState(
                doorsOpen = doors,
                outsideC = r.outsideC?.takeIf { it in OUTSIDE_PLAUSIBLE_C },
                climate = climate,
                radar = radar,
                // Unverified: on Ford Raise boxes the rear sensors switch on with reverse gear, and the dialect has no reverse bit.
                reverse = r.rearRadarOn == true,
                key = r.lastKey?.let { KeyPress(it.code, it.state, it.seq) },
            )
        }
    }
}
