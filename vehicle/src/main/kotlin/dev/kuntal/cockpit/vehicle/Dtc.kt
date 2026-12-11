package dev.kuntal.cockpit.vehicle

/**
 * Diagnostic trouble codes: what modes 03 (stored) and 07 (pending) answered, at one moment. A list is null when that read gave no
 * usable answer (adapter error, damaged reply), which is different from an empty list (the ECU answered "no codes").
 */
data class FaultReport(val stored: List<String>?, val pending: List<String>?, val readAtMs: Long) {
    /** Codes in both lists are shown once, as stored. */
    val all: List<String> get() = (stored.orEmpty() + pending.orEmpty()).distinct()
    val answered: Boolean get() = stored != null || pending != null
}

/**
 * Parses an ELM327 reply to `03` / `07` on ISO 15765-4 CAN with headers and spaces off (the session's ATH0 ATS0, CAF1). Handles:
 *  - single frame:   `43 02 01 33 01 71`                 (response byte, count, then two bytes per code)
 *  - multi frame:    `00A` then `0: 43 04 01 33 01 71` / `1: 02 34 03 00 00 00 00`   (ISO-TP, byte count first, padded)
 *  - several ECUs:   one response line each
 *  - headers on:     `7E8 06 43 02 01 33 01 71`, `7E8 10 0A 43 04 ..` / `7E8 21 ..`: reassembled per sender (see [blocks])
 *  - no codes:       `43 00`, or `NO DATA` from adapters that report it that way
 * The adapter is untrusted input: anything that is not well-formed hex is skipped, and a reply with no valid response block and no
 * `NO DATA` is null, never an invented empty list.
 */
object DtcParser {
    private const val MAX_CODES = 64
    private const val STORED_REPLY = 0x43
    private const val PENDING_REPLY = 0x47
    private const val FIRST_CODE_AT = 2               // after the reply byte and the count
    private const val COUNT_HEADER_DIGITS = 3         // ISO-TP: "00A" = 10 bytes follow
    private const val HEX = 16
    private const val LETTER_SHIFT = 6
    private const val DIGIT_SHIFT = 4
    private const val TWO_BITS = 3
    private const val NIBBLE = 0xF
    private const val BYTE = 0xFF
    private const val LETTERS = "PCBU"
    private const val PCI_SHIFT = 4
    private const val PCI_SINGLE = 0
    private const val PCI_FIRST = 1
    private const val PCI_CONSECUTIVE = 2
    private const val BITS_PER_BYTE = 8
    private const val SHORT_ID = 3                    // "7E8"
    private const val LONG_ID = 8                     // "18DAF110"

    fun parse(mode: String, raw: String): List<String>? {
        val reply = when (mode) { CommandGuard.DTC_STORED -> STORED_REPLY; CommandGuard.DTC_PENDING -> PENDING_REPLY; else -> return null }
        val answers = blocks(raw).filter { it.size >= FIRST_CODE_AT && it[0] == reply }
        if (answers.isEmpty()) return if (raw.lineSequence().any { it.trim().equals("NO DATA", ignoreCase = true) }) emptyList() else null
        val codes = LinkedHashSet<String>()
        for (b in answers) codes += codesIn(b)
        return codes.take(MAX_CODES)
    }

    /** One ECU's answer: the count byte, then two bytes per code; zero pairs are padding. A short payload yields what is there. */
    private fun codesIn(b: IntArray): List<String> {
        val pairs = minOf(b[1], (b.size - FIRST_CODE_AT) / 2)
        return (0 until pairs).map { FIRST_CODE_AT + it * 2 }.filter { b[it] != 0 || b[it + 1] != 0 }.map { code(b[it], b[it + 1]) }
    }

    /** Two bytes as the SAE J2012 code: top two bits P/C/B/U, then the digits. */
    fun code(a: Int, b: Int): String {
        val letter = LETTERS[(a shr LETTER_SHIFT) and TWO_BITS]
        return "%c%d%X%02X".format(letter, (a shr DIGIT_SHIFT) and TWO_BITS, a and NIBBLE, b and BYTE)
    }

    /**
     * Groups the reply into ISO-TP messages.
     *
     * With headers on (`7E8 10 0A 43 04 ..` / `7E8 21 02 34 ..`, what [ElmClient.readFaults] asks for) every frame names its sender, so
     * each ECU's message is reassembled on its own, however the frames of two ECUs interleave. A consecutive frame out of sequence drops
     * that sender's message (a gap would shift every later code); a new first frame from the same sender restarts it.
     *
     * With headers off (`00A` / `0: ..` / `1: ..`) frames carry no sender. A message is checked the same way (each `n:` must be the next
     * index, mod 16), and when a byte-count line arrives while another message is still incomplete, the two ECUs' frames are interleaved
     * and cannot be told apart: every multi-frame message from that point on is dropped rather than stitched together from both.
     */
    private fun blocks(raw: String): List<IntArray> {
        val out = mutableListOf<IntArray>()
        val bySender = LinkedHashMap<String, Multi>()
        val plain = Headerless(out)
        for (line in raw.lineSequence().map(::clean).filter { it.isNotEmpty() }) {
            val framed = withHeader(line)
            if (framed != null) frame(framed.first, framed.second, bySender, out) else plain.line(line)
        }
        plain.close()
        bySender.values.forEach { if (!it.broken) out += it.bytes() }           // cut short: what arrived, as with headers off
        return out.filter { it.isNotEmpty() }
    }

    /** Headers-off lines: `00A` starts a message, `n:` continues it, anything else is a single-frame answer. */
    private class Headerless(private val out: MutableList<IntArray>) {
        private var multi: Multi? = null
        private var interleaved = false

        fun line(line: String) {
            val m = multi
            when {
                line.length == COUNT_HEADER_DIGITS && line.all(::isHex) -> {
                    if (m != null && !m.complete) interleaved = true
                    close(); multi = Multi(line.toInt(HEX))
                }
                isContinuation(line) -> m?.add(line[0].digitToInt(HEX), hex(line.substring(2)))     // of nothing (a repeat after the end): ignored
                else -> { close(); hex(line)?.let { out += it } }
            }
        }

        fun close() { multi?.let { if (!interleaved && !it.broken) out += it.bytes() }; multi = null }
    }

    /** One CAN frame with its sender: single frame, first frame (starts / restarts the sender's message) or consecutive frame. */
    private fun frame(sender: String, b: IntArray, bySender: MutableMap<String, Multi>, out: MutableList<IntArray>) {
        if (b.isEmpty()) return
        val pci = b[0] shr PCI_SHIFT
        when (pci) {
            PCI_SINGLE -> { val n = b[0] and NIBBLE; if (n in 1..b.size - 1) out += b.copyOfRange(1, 1 + n) }
            PCI_FIRST -> if (b.size >= 2) {
                bySender[sender] = Multi(((b[0] and NIBBLE) shl BITS_PER_BYTE) or b[1], firstIndex = 1).also { it.seed(b.copyOfRange(2, b.size)) }
            }
            PCI_CONSECUTIVE -> bySender[sender]?.let { m ->
                m.add(b[0] and NIBBLE, b.copyOfRange(1, b.size))
                if (m.complete && !m.broken) { out += m.bytes(); bySender.remove(sender) }
            }
            else -> Unit                                                // flow control or garbage: no payload
        }
    }

    /** A headers-on line as (sender, frame bytes), or null: 11-bit OBD response IDs 7E8..7EF, or 29-bit 18 DA F1 xx. */
    private fun withHeader(line: String): Pair<String, IntArray>? {
        val headerLen = when {
            line.length % 2 == 1 && line.length > SHORT_ID && line.startsWith("7E") && line[2] in '8'..'F' -> SHORT_ID
            line.length % 2 == 0 && line.length > LONG_ID && line.startsWith("18DA", ignoreCase = true) -> LONG_ID
            else -> return null
        }
        return hex(line.substring(headerLen))?.let { line.substring(0, headerLen).uppercase() to it }
    }

    /**
     * One multi-frame message: [length] payload bytes, filled frame by frame. [add] takes the frame's sequence index; anything but
     * the expected next index (mod 16) marks the message [broken], and a broken message is never turned into codes.
     */
    private class Multi(val length: Int, firstIndex: Int = 0) {
        private val data = ArrayList<Int>()
        private var expected = firstIndex
        var broken = false; private set
        val complete: Boolean get() = length in 1..data.size

        fun add(index: Int, payload: IntArray?) {
            if (broken || complete) return                  // a repeat after the end changes nothing
            if (payload == null || index != expected) { broken = true; return }
            payload.forEach { data += it }
            expected = (expected + 1) and NIBBLE
        }

        /** The payload a first frame carries itself (it has no sequence index). */
        fun seed(payload: IntArray) { payload.forEach { data += it } }

        fun bytes(): IntArray = data.toIntArray().let { if (length in 1..it.size) it.copyOf(length) else it }
    }

    private fun clean(line: String) = line.trim { it.isWhitespace() || it.isISOControl() || it == '>' }.filterNot { it == ' ' || it == '\t' }
    private fun isContinuation(line: String) = line.length >= 2 && line[1] == ':' && isHex(line[0])
    private fun isHex(c: Char) = c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'

    private fun hex(s: String): IntArray? {
        if (s.isEmpty() || s.length % 2 != 0 || !s.all(::isHex)) return null
        return IntArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(HEX) }
    }
}
