package dev.kuntal.cockpit.vehicle.canbox

import kotlinx.coroutines.Dispatchers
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

/** [setC] null = LO / HI or unknown. Fan 0..15 as sent. */
data class ClimateReading(
    val power: Boolean, val acOn: Boolean, val recirc: Boolean, val auto: Boolean, val dual: Boolean, val defrost: Boolean,
    val face: Boolean, val mid: Boolean, val feet: Boolean, val fan: Int, val setC: Double?, val setRightC: Double?, val lo: Boolean, val hi: Boolean,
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

    private fun bit(v: Int, n: Int) = (v shr n) and 1 == 1

    /** 0x1F..0x3B = 15.5 C .. 29.5 C in 0.5 C steps; 0x00 LO; 0x7F HI. */
    fun tempC(v: Int): Double? = if (v in 0x1F..0x3B) 15.5 + (v - 0x1F) * 0.5 else null

    /** Radar bytes as levels 0 (clear) .. 3 (closest). The dialect's exact scale is unverified, so larger values are clamped. */
    private fun radar(f: CanboxFrame): List<Int>? = if (f.data.size < 4) null else List(4) { f.u(it).coerceIn(0, 3) }

    fun apply(r: CanboxReading, f: CanboxFrame): CanboxReading {
        if (f.proto != CanboxProto.Raise) return r
        val d = f.data
        return when (f.type) {
            0x14 -> if (d.isNotEmpty()) r.copy(backlight = f.u(0)) else r
            0x20 -> if (d.size >= 2) r.copy(lastKey = SteeringKey(f.u(0), f.u(1), (r.lastKey?.seq ?: 0L) + 1)) else r
            0x21 -> if (d.size >= 6) climate(r, f) else r
            0x22 -> radar(f)?.let { r.copy(rearRadar = it) } ?: r
            0x23 -> radar(f)?.let { r.copy(frontRadar = it) } ?: r
            0x24 -> if (d.isNotEmpty()) f.u(0).let { b ->
                r.copy(doorFrontLeft = bit(b, 6), doorFrontRight = bit(b, 7), doorRearLeft = bit(b, 4), doorRearRight = bit(b, 5), tailgate = bit(b, 3))
            } else r
            0x25 -> if (d.isNotEmpty()) r.copy(frontRadarOn = bit(f.u(0), 2), rearRadarOn = bit(f.u(0), 3)) else r
            0x30 -> r.copy(version = String(d, Charsets.US_ASCII).filter { it.code in 0x20..0x7E }.take(MAX_VERSION))
            else -> r
        }
    }

    private fun climate(r: CanboxReading, f: CanboxFrame): CanboxReading {
        val d0 = f.u(0); val d1 = f.u(1); val l = f.u(2); val rr = f.u(3)
        val c = ClimateReading(
            power = bit(d0, 7), acOn = bit(d0, 6), recirc = bit(d0, 5), auto = bit(d0, 3), dual = bit(d0, 2), defrost = bit(d0, 1),
            face = bit(d1, 7), mid = bit(d1, 6), feet = bit(d1, 5), fan = d1 and 0x0F,
            setC = tempC(l), setRightC = tempC(rr), lo = l == 0x00, hi = l == 0x7F,
        )
        val out = f.data[5].toInt().toDouble()                 // signed byte, whole degrees (the sign convention is a guess)
        return r.copy(climate = c, outsideC = out)
    }

    private const val MAX_VERSION = 48

    /** Every reading, frame by frame, from a byte stream (a capture file, a UART bridge). Reads only; never writes to [open]'s stream. */
    fun readings(open: () -> InputStream, proto: CanboxProto = CanboxProto.Raise): Flow<CanboxReading> = flow {
        val p = CanboxFrameParser(proto)
        var r = CanboxReading()
        open().use { s ->
            val buf = ByteArray(256)
            while (true) {
                val k = s.read(buf)
                if (k < 0) break
                for (f in p.feed(buf, 0, k)) { r = apply(r, f); emit(r) }
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}
