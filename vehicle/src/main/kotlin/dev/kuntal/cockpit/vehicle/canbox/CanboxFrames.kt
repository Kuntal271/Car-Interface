package dev.kuntal.cockpit.vehicle.canbox

/*
 * Canbox -> head-unit UART frames (docs/CANBOX-FRAMES.md). A Kotlin port of tools/canbox_decode.py's FrameParser: same framing, same
 * checksums, same resync rules, tested against the same golden frames (tools/canbox_golden.tsv).
 *
 * READ-ONLY by design: nothing in this package can produce a frame for the Canbox. Head-unit -> Canbox frames can change vehicle
 * settings on some cars (ADR-0003, ADR-0012).
 */

enum class CanboxProto { Raise, Hiworld }

class CanboxFrame(val proto: CanboxProto, val type: Int, val data: ByteArray) {
    fun u(i: Int): Int = data[i].toInt() and 0xFF
    override fun equals(other: Any?) = other is CanboxFrame && other.proto == proto && other.type == type && other.data.contentEquals(data)
    override fun hashCode() = (proto.hashCode() * 31 + type) * 31 + data.contentHashCode()
    override fun toString() = "%s 0x%02X %s".format(proto, type, data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) })
}

/**
 * Streaming frame parser with checksum resync: feed bytes in any chunking, get complete valid frames.
 *  - Raise   : 2E | type | len | data | ck,   ck = ((type + len + sum(data)) & 0xFF) ^ 0xFF        (verified on real captures)
 *  - Hiworld : 5A A5 | len | type | data | ck, ck = (len + type + sum(data) - 1) & 0xFF           (from open-source firmware)
 * A bad checksum or an impossible length drops one byte and hunts again, so garbage and the head unit's 0xFF acks never stall it.
 */
class CanboxFrameParser(val proto: CanboxProto) {
    private var buf = ByteArray(256)
    private var n = 0

    /** Frames dropped on a checksum or length failure. */
    var bad = 0; private set
    /** Bytes discarded while hunting for a header. */
    var skipped = 0; private set

    fun feed(chunk: ByteArray, off: Int = 0, len: Int = chunk.size): List<CanboxFrame> {
        ensure(n + len)
        System.arraycopy(chunk, off, buf, n, len); n += len
        val out = ArrayList<CanboxFrame>()
        while (true) out += next() ?: return out
    }

    private fun ensure(cap: Int) { if (cap > buf.size) buf = buf.copyOf(maxOf(cap, buf.size * 2)) }
    private fun at(i: Int) = buf[i].toInt() and 0xFF
    private fun drop(k: Int) { System.arraycopy(buf, k, buf, 0, n - k); n -= k }

    private fun next(): CanboxFrame? {
        while (true) {
            val hdr = if (proto == CanboxProto.Raise) 1 else 2
            val i = findHeader()
            if (i < 0) {
                val keep = if (proto == CanboxProto.Hiworld && n > 0 && at(n - 1) == HW0) 1 else 0
                skipped += n - keep; drop(n - keep); return null
            }
            if (i > 0) { skipped += i; drop(i) }
            if (n < hdr + 2) return null
            val len = at(2)                                  // both formats: raise 2E,type,LEN; hiworld 5A,A5,LEN
            if (len > MAX_LEN) { bad++; drop(1); continue }
            val frameLen = if (proto == CanboxProto.Raise) 4 + len else 5 + len
            if (n < frameLen) return null
            var sum = 0
            for (k in hdr until frameLen - 1) sum += at(k)          // the checksummed body: raise type,len,data; hiworld len,type,data
            val ck = if (proto == CanboxProto.Raise) (sum and 0xFF) xor 0xFF else (sum - 1) and 0xFF
            if (ck == at(frameLen - 1)) {
                val type = if (proto == CanboxProto.Raise) at(1) else at(3)
                val dataFrom = if (proto == CanboxProto.Raise) 3 else 4
                val f = CanboxFrame(proto, type, buf.copyOfRange(dataFrom, dataFrom + len))
                drop(frameLen)
                return f
            }
            bad++; drop(1)
        }
    }

    private fun findHeader(): Int {
        for (i in 0 until n) {
            if (proto == CanboxProto.Raise) { if (at(i) == RAISE_HDR) return i }
            else if (at(i) == HW0 && i + 1 < n && at(i + 1) == HW1) return i
        }
        return -1
    }

    companion object {
        const val RAISE_HDR = 0x2E
        const val HW0 = 0x5A
        const val HW1 = 0xA5
        /** Sanity cap so a garbage length byte cannot stall the parser (the same as the Python tool). */
        const val MAX_LEN = 0x60
    }
}
