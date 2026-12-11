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
 * A header whose frame is still incomplete does not hold back a complete, valid frame that has already arrived behind it (a stray
 * 0x2E with a plausible length byte would otherwise delay a key press until up to [MAX_LEN] more bytes came in).
 */
class CanboxFrameParser(val proto: CanboxProto) {
    /** Where things are in one frame format; [overhead] = every byte that is not data. The length byte is at index 2 in both. */
    private class Layout(val header: Int, val typeAt: Int, val dataAt: Int, val overhead: Int)
    private val layout = if (proto == CanboxProto.Raise) RAISE else HIWORLD

    // Unconsumed bytes are buf[start until end]. Consuming moves [start]; the buffer is compacted once per [feed], so a large chunk of
    // garbage costs linear time (shifting the whole buffer per dropped byte made 1 MiB of 0x2E take 13 s).
    private var buf = ByteArray(INITIAL_CAPACITY)
    private var start = 0
    private var end = 0
    private val n get() = end - start

    /** Frames dropped on a checksum or length failure. */
    var bad = 0; private set
    /** Bytes discarded while hunting for a header. */
    var skipped = 0; private set

    fun feed(chunk: ByteArray, off: Int = 0, len: Int = chunk.size): List<CanboxFrame> {
        compact()
        if (end + len > buf.size) buf = buf.copyOf(maxOf(end + len, buf.size * 2))
        System.arraycopy(chunk, off, buf, end, len); end += len
        val out = ArrayList<CanboxFrame>()
        var f = next()
        while (f != null) { out += f; f = next() }
        compact()
        if (buf.size > MAX_IDLE_CAPACITY && n <= INITIAL_CAPACITY) buf = buf.copyOf(INITIAL_CAPACITY)     // give back a one-off huge chunk
        return out
    }

    private fun at(i: Int) = buf[start + i].toInt() and BYTE
    private fun drop(k: Int) { start += k }
    private fun compact() {
        if (start == 0) return
        System.arraycopy(buf, start, buf, 0, n); end = n; start = 0
    }

    /** The next valid frame, or null when more bytes are needed. Garbage before a header and failed frames are dropped. */
    private fun next(): CanboxFrame? {
        while (alignToHeader() && n >= layout.header + 2) {
            val len = at(LEN_AT)
            val frameLen = layout.overhead + len
            val later = if (len <= MAX_LEN && n < frameLen) laterCompleteFrame() else 0
            when {
                len > MAX_LEN -> { bad++; drop(1) }
                n < frameLen && later < 0 -> return null
                n < frameLen -> { bad++; drop(later) }
                checksumOk(0, frameLen) ->
                    return CanboxFrame(proto, at(layout.typeAt), buf.copyOfRange(start + layout.dataAt, start + layout.dataAt + len)).also { drop(frameLen) }
                else -> { bad++; drop(1) }
            }
        }
        return null
    }


    /** Index of a later header that starts a complete frame with a good checksum, or -1. */
    private fun laterCompleteFrame(): Int {
        for (i in 1 until n) {
            if (!headerAt(i) || i + layout.header + 2 > n) continue
            val len = at(i + LEN_AT)
            val frameLen = layout.overhead + len
            if (len <= MAX_LEN && i + frameLen <= n && checksumOk(i, frameLen)) return i
        }
        return -1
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
    private fun checksumOk(from: Int, frameLen: Int): Boolean {
        var sum = 0
        for (k in from + layout.header until from + frameLen - 1) sum += at(k)
        val ck = if (proto == CanboxProto.Raise) (sum and BYTE) xor BYTE else (sum - 1) and BYTE
        return ck == at(from + frameLen - 1)
    }

    private fun headerAt(i: Int): Boolean =
        if (proto == CanboxProto.Raise) at(i) == RAISE_HDR else at(i) == HW0 && i + 1 < n && at(i + 1) == HW1

    private fun findHeader(): Int {
        for (i in 0 until n) if (headerAt(i)) return i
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
        private const val MAX_IDLE_CAPACITY = 4096
        private val RAISE = Layout(header = 1, typeAt = 1, dataAt = 3, overhead = 4)      // 2E type len data.. ck
        private val HIWORLD = Layout(header = 2, typeAt = 3, dataAt = 4, overhead = 5)    // 5A A5 len type data.. ck
    }
}
