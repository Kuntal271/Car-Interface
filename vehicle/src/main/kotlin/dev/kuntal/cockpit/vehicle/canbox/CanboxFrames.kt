package dev.kuntal.cockpit.vehicle.canbox

/*
 * Canbox -> head-unit UART frames (docs/CANBOX-FRAMES.md). A Kotlin port of tools/canbox_decode.py's FrameParser: same framing, same
 * checksums, same resync rules, tested against the same golden frames (tools/canbox_golden.tsv).
 *
 * READ-ONLY by design: nothing in this package can produce a frame for the Canbox. Head-unit -> Canbox frames can change vehicle
 * settings on some cars (ADR-0003, ADR-0012).
 */

enum class CanboxProto { Raise, Hiworld }

private const val BYTE = 0xFF

class CanboxFrame(val proto: CanboxProto, val type: Int, val data: ByteArray) {
    fun u(i: Int): Int = data[i].toInt() and BYTE
    override fun equals(other: Any?) = other is CanboxFrame && other.proto == proto && other.type == type && other.data.contentEquals(data)
    override fun hashCode() = java.util.Objects.hash(proto, type, data.contentHashCode())
    override fun toString() = "%s 0x%02X %s".format(proto, type, data.joinToString(" ") { "%02X".format(it.toInt() and BYTE) })
}

/**
 * Streaming frame parser with checksum resync: feed bytes in any chunking, get complete valid frames.
 *  - Raise   : 2E | type | len | data | ck,   ck = ((type + len + sum(data)) & 0xFF) ^ 0xFF        (verified on real captures)
 *  - Hiworld : 5A A5 | len | type | data | ck, ck = (len + type + sum(data) - 1) & 0xFF           (from open-source firmware)
 * A bad checksum or an impossible length drops one byte and hunts again, so garbage and the head unit's 0xFF acks never stall it.
 */
class CanboxFrameParser(val proto: CanboxProto) {
    /** Where things are in one frame format; [overhead] = every byte that is not data. The length byte is at index 2 in both. */
    private class Layout(val header: Int, val typeAt: Int, val dataAt: Int, val overhead: Int)
    private val layout = if (proto == CanboxProto.Raise) RAISE else HIWORLD

    private var buf = ByteArray(INITIAL_CAPACITY)
    private var n = 0

    /** Frames dropped on a checksum or length failure. */
    var bad = 0; private set
    /** Bytes discarded while hunting for a header. */
    var skipped = 0; private set

    fun feed(chunk: ByteArray, off: Int = 0, len: Int = chunk.size): List<CanboxFrame> {
        if (n + len > buf.size) buf = buf.copyOf(maxOf(n + len, buf.size * 2))
        System.arraycopy(chunk, off, buf, n, len); n += len
        val out = ArrayList<CanboxFrame>()
        var f = next()
        while (f != null) { out += f; f = next() }
        return out
    }

    private fun at(i: Int) = buf[i].toInt() and BYTE
    private fun drop(k: Int) { System.arraycopy(buf, k, buf, 0, n - k); n -= k }

    /** The next valid frame, or null when more bytes are needed. Garbage before a header and failed frames are dropped. */
    private fun next(): CanboxFrame? {
        while (true) {
            if (!alignToHeader() || n < layout.header + 2) return null
            val len = at(LEN_AT)
            if (len > MAX_LEN) { bad++; drop(1); continue }
            val frameLen = layout.overhead + len
            if (n < frameLen) return null
            if (checksumOk(frameLen)) {
                val f = CanboxFrame(proto, at(layout.typeAt), buf.copyOfRange(layout.dataAt, layout.dataAt + len))
                drop(frameLen)
                return f
            }
            bad++; drop(1)
        }
    }

    /** Moves a header to the front; false (after discarding what cannot start a frame) when there is none yet. */
    private fun alignToHeader(): Boolean {
        val i = findHeader()
        if (i < 0) {
            val keep = if (proto == CanboxProto.Hiworld && n > 0 && at(n - 1) == HW0) 1 else 0      // half of a split 5A A5
            skipped += n - keep; drop(n - keep)
            return false
        }
        if (i > 0) { skipped += i; drop(i) }
        return true
    }

    /** Raise: ((type + len + sum(data)) & FF) ^ FF. Hiworld: (len + type + sum(data) - 1) & FF. Both sum from just after the header. */
    private fun checksumOk(frameLen: Int): Boolean {
        var sum = 0
        for (k in layout.header until frameLen - 1) sum += at(k)
        val ck = if (proto == CanboxProto.Raise) (sum and BYTE) xor BYTE else (sum - 1) and BYTE
        return ck == at(frameLen - 1)
    }

    private fun findHeader(): Int {
        for (i in 0 until n) {
            val hit = if (proto == CanboxProto.Raise) at(i) == RAISE_HDR else at(i) == HW0 && i + 1 < n && at(i + 1) == HW1
            if (hit) return i
        }
        return -1
    }

    companion object {
        const val RAISE_HDR = 0x2E
        const val HW0 = 0x5A
        const val HW1 = 0xA5
        /** Sanity cap so a garbage length byte cannot stall the parser (the same as the Python tool). */
        const val MAX_LEN = 0x60
        private const val LEN_AT = 2
        private const val INITIAL_CAPACITY = 256
        private val RAISE = Layout(header = 1, typeAt = 1, dataAt = 3, overhead = 4)      // 2E type len data.. ck
        private val HIWORLD = Layout(header = 2, typeAt = 3, dataAt = 4, overhead = 5)    // 5A A5 len type data.. ck
    }
}
