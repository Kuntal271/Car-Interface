package dev.kuntal.cockpit.vehicle

/**
 * Diagnostic trouble codes: what modes 03 (stored) and 07 (pending) answered, at one moment. A list is null when that read gave no
 * usable answer (adapter error, damaged reply), which is different from an empty list (the ECU answered "no codes").
 */
data class FaultReport(val stored: List<String>?, val pending: List<String>?, val readAtMs: Long) {
    /** Codes in both lists are shown once, as stored. */
    val all: List<String> get() = ((stored ?: emptyList()) + (pending ?: emptyList())).distinct()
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

    fun parse(mode: String, raw: String): List<String>? {
        val responseByte = when (mode) { CommandGuard.DTC_STORED -> 0x43; CommandGuard.DTC_PENDING -> 0x47; else -> return null }
        val blocks = blocks(raw)
        val codes = LinkedHashSet<String>()
        var valid = false
        for (b in blocks) {
            if (b.isEmpty() || b[0] != responseByte) continue
            if (b.size < 2) continue
            valid = true
            val count = b[1]
            var i = 2
            var n = 0
            while (n < count && i + 1 < b.size && codes.size < MAX_CODES) {
                if (b[i] != 0 || b[i + 1] != 0) codes += code(b[i], b[i + 1])
                i += 2; n++
            }
        }
        if (valid) return codes.toList()
        return if (raw.lineSequence().any { it.trim().equals("NO DATA", ignoreCase = true) }) emptyList() else null
    }

    /** Two bytes as the SAE J2012 code: top two bits P/C/B/U, then the digits. */
    fun code(a: Int, b: Int): String {
        val letter = "PCBU"[(a shr 6) and 3]
        return "%c%d%X%02X".format(letter, (a shr 4) and 3, a and 0xF, b and 0xFF)
    }

    /** Groups the reply into ISO-TP messages: a 3-digit byte count starts a multi-frame message, `n:` lines continue it. */
    private fun blocks(raw: String): List<IntArray> {
        val out = mutableListOf<IntArray>()
        var multi: StringBuilder? = null
        var multiLen = 0
        fun closeMulti() {
            val m = multi ?: return
            hex(m.toString())?.let { out += if (multiLen in 1..it.size) it.copyOf(multiLen) else it }
            multi = null
        }
        for (line0 in raw.lineSequence()) {
            val line = line0.trim { it.code <= 0x20 || it == '>' }.filterNot { it == ' ' || it == '\t' }
            if (line.isEmpty()) continue
            when {
                line.length == 3 && line.all(::isHex) -> { closeMulti(); multi = StringBuilder(); multiLen = line.toInt(16) }
                line.length >= 2 && line[1] == ':' && isHex(line[0]) && multi != null -> multi!!.append(line.substring(2))
                else -> { closeMulti(); hex(line)?.let { out += it } }
            }
        }
        closeMulti()
        return out
    }

    private fun isHex(c: Char) = c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'

    private fun hex(s: String): IntArray? {
        if (s.isEmpty() || s.length % 2 != 0 || !s.all(::isHex)) return null
        return IntArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16) }
    }
}
