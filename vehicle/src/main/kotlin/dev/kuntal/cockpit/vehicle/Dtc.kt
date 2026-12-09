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

    /** Groups the reply into ISO-TP messages: a 3-digit byte count starts a multi-frame message, `n:` lines continue it. */
    private fun blocks(raw: String): List<IntArray> {
        val out = mutableListOf<IntArray>()
        var multi: Multi? = null
        for (line in raw.lineSequence().map(::clean).filter { it.isNotEmpty() }) {
            val m = multi
            when {
                line.length == COUNT_HEADER_DIGITS && line.all(::isHex) -> { m?.let { out += it.bytes() }; multi = Multi(line.toInt(HEX)) }
                m != null && isContinuation(line) -> m.text.append(line.substring(2))
                else -> { m?.let { out += it.bytes() }; multi = null; hex(line)?.let { out += it } }
            }
        }
        multi?.let { out += it.bytes() }
        return out.filter { it.isNotEmpty() }
    }

    private class Multi(val length: Int) {
        val text = StringBuilder()
        fun bytes(): IntArray = hex(text.toString())?.let { if (length in 1..it.size) it.copyOf(length) else it } ?: IntArray(0)
    }

    private fun clean(line: String) = line.trim { it.isWhitespace() || it.isISOControl() || it == '>' }.filterNot { it == ' ' || it == '\t' }
    private fun isContinuation(line: String) = line.length >= 2 && line[1] == ':' && isHex(line[0])
    private fun isHex(c: Char) = c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'

    private fun hex(s: String): IntArray? {
        if (s.isEmpty() || s.length % 2 != 0 || !s.all(::isHex)) return null
        return IntArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(HEX) }
    }
}
