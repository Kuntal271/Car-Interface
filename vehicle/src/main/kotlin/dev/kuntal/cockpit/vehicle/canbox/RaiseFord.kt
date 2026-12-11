package dev.kuntal.cockpit.vehicle.canbox

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.InputStream

/**
 * What the Canbox has told us so far. Every field is null until a frame has said something about it: a Canbox that never sends
 * climate frames leaves [climate] null, and the screens hide it instead of showing zeros.
 */
data class CanboxReading(
    val doorFrontLeft: Boolean? = null, val doorFrontRight: Boolean? = null,
    val doorRearLeft: Boolean? = null, val doorRearRight: Boolean? = null, val tailgate: Boolean? = null,
    val climate: ClimateReading? = null,
    val outsideC: Double? = null,
    val rearRadar: List<Int>? = null, val frontRadar: List<Int>? = null,
    val rearRadarOn: Boolean? = null, val frontRadarOn: Boolean? = null,
    val backlight: Int? = null,
    val version: String? = null,
    val lastKey: SteeringKey? = null,
)

/**
 * The A/C frame. [setC] / [setRightC] are always Celsius (a set point the car sends in Fahrenheit is converted, unrounded); null = LO,
 * HI or a code outside the table. [lo] / [hi] (left) and [loRight] / [hiRight] say which special code it was, so LO / HI is never
 * mistaken for a temperature. [fahrenheit] = the car's own display unit bit (d4 b6). [fan] is the 4-bit field as sent (0..15);
 * [fanValid] is false when it is above [RaiseFord.FAN_MAX], which the dialect never sends for a real level: show it as unknown, not as max.
 */
data class ClimateReading(
    val power: Boolean, val acOn: Boolean, val recirc: Boolean, val auto: Boolean, val dual: Boolean, val defrost: Boolean,
    val face: Boolean, val mid: Boolean, val feet: Boolean, val fan: Int, val setC: Double?, val setRightC: Double?, val lo: Boolean, val hi: Boolean,
    val loRight: Boolean = false, val hiRight: Boolean = false, val fahrenheit: Boolean = false, val fanValid: Boolean = true,
)

/** A steering-wheel key event; [code] as sent (names in [RaiseFord.KEY_NAMES]); [state] 0 release, 1 press, 2 hold. */
data class SteeringKey(val code: Int, val state: Int, val seq: Long) { val name: String get() = RaiseFord.KEY_NAMES[code] ?: "0x%02X".format(code) }

/**
 * The Raise (RZC) Ford dialect, from the decompiled head-unit service (docs/CANBOX-FRAMES.md section 3). Bit layouts are [S] (from
 * source code), not yet verified on this car; anything ambiguous is noted. Frame types this dialect does not define are ignored.
 */
object RaiseFord {
    val KEY_NAMES = mapOf(
        0x01 to "VOL+", 0x02 to "VOL-", 0x03 to "FF", 0x04 to "FR", 0x07 to "SRC", 0x0E to "UP", 0x0F to "DOWN", 0x10 to "LEFT",
        0x11 to "RIGHT", 0x12 to "OK", 0x34 to "RADIO", 0x37 to "MENU", 0x39 to "PHONE", 0x52 to "PICKUP", 0x53 to "HANGUP",
        0x5A to "MUTE", 0x66 to "PLAY/PAUSE", 0x67 to "MEDIA", 0x70 to "TUNE+", 0x71 to "TUNE-", 0xF0 to "VOL+", 0xF1 to "VOL-",
    )

    // ---- frame types (canbox -> head unit) ----
    private const val T_BACKLIGHT = 0x14
    private const val T_KEY = 0x20
    private const val T_CLIMATE = 0x21
    private const val T_RADAR_REAR = 0x22
    private const val T_RADAR_FRONT = 0x23
    private const val T_DOORS = 0x24
    private const val T_PARK = 0x25
    private const val T_VERSION = 0x30

    // ---- bit layouts, Ford dialect ----
    private const val DOOR_FL = 6
    private const val DOOR_FR = 7
    private const val DOOR_RL = 4
    private const val DOOR_RR = 5
    private const val DOOR_TAILGATE = 3
    private const val PARK_FRONT_ON = 2
    private const val PARK_REAR_ON = 3
    private const val AC_POWER = 7
    private const val AC_COMPRESSOR = 6
    private const val AC_RECIRC = 5
    private const val AC_AUTO = 3
    private const val AC_DUAL = 2
    private const val AC_DEFROST = 1
    private const val AIR_FACE = 7
    private const val AIR_MID = 6
    private const val AIR_FEET = 5
    private const val FAN_MASK = 0x0F
    private const val UNIT_F = 6
    private const val UNIT_BYTE = 4
    private const val CLIMATE_BYTES = 6
    private const val STATUS_BYTE = 0
    private const val AIR_BYTE = 1
    private const val LEFT_TEMP_BYTE = 2
    private const val RIGHT_TEMP_BYTE = 3
    private const val OUTSIDE_BYTE = 5

    // ---- set-point encoding: 0x1F..0x3B = 15.5 C .. 29.5 C in 0.5 C steps; 0x00 LO; 0x7F HI ----
    private const val TEMP_MIN_CODE = 0x1F
    private const val TEMP_MAX_CODE = 0x3B
    private const val TEMP_MIN_C = 15.5
    private const val TEMP_STEP_C = 0.5
    const val TEMP_LO = 0x00
    const val TEMP_HI = 0x7F
    // ---- with the unit bit set: whole degrees F, 0x3C..0x5A = 60 F .. 90 F (docs/CANBOX-FRAMES.md: an assumption until a capture) ----
    private const val TEMP_MIN_F = 60
    private const val TEMP_MAX_F = 90
    private const val F_OFFSET = 32.0
    private const val F_PER_C = 1.8

    /** Highest fan level the Ford dialect sends; the 4-bit field can carry more, which is not a level. */
    const val FAN_MAX = 7
    /** Highest radar level (closest). Any other byte (0xFF is the usual "no sensor / no reading" filler) means no obstacle seen. */
    const val RADAR_MAX_LEVEL = 3

    private const val RADAR_SENSORS = 4
    private const val MAX_VERSION = 48
    private const val READ_CHUNK = 256
    private const val EMPTY_READ_FIRST_MS = 5L
    private const val EMPTY_READ_MAX_MS = 200L
    private val PRINTABLE = 0x20..0x7E

    private fun bit(v: Int, n: Int) = (v shr n) and 1 == 1

    fun tempC(v: Int): Double? = if (v in TEMP_MIN_CODE..TEMP_MAX_CODE) TEMP_MIN_C + (v - TEMP_MIN_CODE) * TEMP_STEP_C else null

    /** A set-point byte sent while the car displays Fahrenheit, as Celsius (not rounded, so it converts back to the same whole F). */
    fun tempFtoC(v: Int): Double? = if (v in TEMP_MIN_F..TEMP_MAX_F) (v - F_OFFSET) / F_PER_C else null

    /**
     * Radar bytes as levels 0 (clear) .. 3 (closest). A byte outside 0..3 is not a distance the dialect defines: 0xFF in particular is
     * the "no obstacle / sensor not fitted" filler. It used to be clamped to 3 and drawn as the closest band (0.6 m); it is clear now.
     */
    private fun radar(f: CanboxFrame): List<Int>? =
        if (f.data.size < RADAR_SENSORS) null else List(RADAR_SENSORS) { f.u(it).takeIf { v -> v <= RADAR_MAX_LEVEL } ?: 0 }

    /** One handler per frame type this dialect defines; each gets a frame with at least one data byte. */
    private val HANDLERS: Map<Int, (CanboxReading, CanboxFrame) -> CanboxReading> = mapOf(
        T_BACKLIGHT to { r, f -> r.copy(backlight = f.u(0)) },
        T_KEY to ::key,
        T_CLIMATE to { r, f -> if (f.data.size >= CLIMATE_BYTES) climate(r, f) else r },
        T_RADAR_REAR to { r, f -> radar(f)?.let { r.copy(rearRadar = it) } ?: r },
        T_RADAR_FRONT to { r, f -> radar(f)?.let { r.copy(frontRadar = it) } ?: r },
        T_DOORS to { r, f -> doors(r, f.u(0)) },
        T_PARK to { r, f -> r.copy(frontRadarOn = bit(f.u(0), PARK_FRONT_ON), rearRadarOn = bit(f.u(0), PARK_REAR_ON)) },
        T_VERSION to { r, f -> r.copy(version = String(f.data, Charsets.US_ASCII).filter { it.code in PRINTABLE }.take(MAX_VERSION)) },
    )

    fun apply(r: CanboxReading, f: CanboxFrame): CanboxReading =
        if (f.proto != CanboxProto.Raise || f.data.isEmpty()) r else HANDLERS[f.type]?.invoke(r, f) ?: r

    private fun key(r: CanboxReading, f: CanboxFrame): CanboxReading =
        if (f.data.size < 2) r else r.copy(lastKey = SteeringKey(f.u(0), f.u(1), (r.lastKey?.seq ?: 0L) + 1))

    private fun doors(r: CanboxReading, b: Int) = r.copy(
        doorFrontLeft = bit(b, DOOR_FL), doorFrontRight = bit(b, DOOR_FR), doorRearLeft = bit(b, DOOR_RL), doorRearRight = bit(b, DOOR_RR),
        tailgate = bit(b, DOOR_TAILGATE),
    )

    private fun climate(r: CanboxReading, f: CanboxFrame): CanboxReading {
        val d0 = f.u(STATUS_BYTE); val d1 = f.u(AIR_BYTE); val l = f.u(LEFT_TEMP_BYTE); val rr = f.u(RIGHT_TEMP_BYTE)
        val fahrenheit = bit(f.u(UNIT_BYTE), UNIT_F)
        val set = if (fahrenheit) ::tempFtoC else ::tempC
        val fan = d1 and FAN_MASK
        val c = ClimateReading(
            power = bit(d0, AC_POWER), acOn = bit(d0, AC_COMPRESSOR), recirc = bit(d0, AC_RECIRC), auto = bit(d0, AC_AUTO),
            dual = bit(d0, AC_DUAL), defrost = bit(d0, AC_DEFROST),
            face = bit(d1, AIR_FACE), mid = bit(d1, AIR_MID), feet = bit(d1, AIR_FEET), fan = fan,
            setC = set(l), setRightC = set(rr), lo = l == TEMP_LO, hi = l == TEMP_HI, loRight = rr == TEMP_LO, hiRight = rr == TEMP_HI,
            fahrenheit = fahrenheit, fanValid = fan <= FAN_MAX,
        )
        val out = f.data[OUTSIDE_BYTE].toInt().toDouble()       // signed byte, whole degrees (the sign convention is a guess)
        return r.copy(climate = c, outsideC = out)
    }

    /**
     * Every reading, frame by frame, from a byte stream (a capture file, a UART bridge). Reads only; never writes to [open]'s stream.
     * A stream that returns 0 bytes (some serial drivers do on a read timeout, a few do forever once the device is gone) is not the
     * end of the stream: it is waited out with a growing pause (5 ms doubling to 200 ms, reset by the next byte), so it can no longer
     * spin a core, and collection stays cancellable. -1 is still the end.
     */
    fun readings(
        open: () -> InputStream,
        proto: CanboxProto = CanboxProto.Raise,
        io: CoroutineDispatcher = Dispatchers.IO,
    ): Flow<CanboxReading> = flow {
        val p = CanboxFrameParser(proto)
        var r = CanboxReading()
        open().use { s ->
            val buf = ByteArray(READ_CHUNK)
            var idleMs = 0L
            var k = s.read(buf)
            while (k >= 0) {
                if (k == 0) {
                    idleMs = (idleMs * 2).coerceIn(EMPTY_READ_FIRST_MS, EMPTY_READ_MAX_MS)
                    delay(idleMs)
                } else {
                    idleMs = 0L
                    for (f in p.feed(buf, 0, k)) { r = apply(r, f); emit(r) }
                }
                k = s.read(buf)
            }
        }
    }.distinctUntilChanged().flowOn(io)
}
