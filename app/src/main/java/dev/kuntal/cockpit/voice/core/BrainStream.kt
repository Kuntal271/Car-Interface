package dev.kuntal.cockpit.voice.core

/*
 * Meg's chat as it streams (docs/VOICE.md 2.5a): OpenRouter's server-sent events cut into data payloads ([SseLines]), and the reply's
 * text cut into whole sentences as it grows ([SentenceSplitter]), so she can start speaking at the first one. Pure: JVM tests.
 */

/**
 * Server-sent events, fed as the bytes arrive (any split, even mid-line): each complete event's `data:` payload, several `data:` lines
 * joined by newlines. Comment lines (": OPENROUTER PROCESSING") and other fields are skipped. "[DONE]" comes out like any payload.
 */
class SseLines {
    private val line = StringBuilder()
    private val data = StringBuilder()
    private var hasData = false

    /** The payloads completed by [chunk]. */
    fun feed(chunk: String): List<String> {
        val out = ArrayList<String>()
        for (ch in chunk) {
            if (ch == '\n') endLine(out) else if (ch != '\r') line.append(ch)
        }
        return out
    }

    /** The stream ended: an event without its closing blank line still counts. */
    fun end(): List<String> {
        val out = ArrayList<String>()
        if (line.isNotEmpty()) endLine(out)
        endLine(out)
        return out
    }

    private fun endLine(out: MutableList<String>) {
        val l = line.toString()
        line.setLength(0)
        when {
            l.isEmpty() -> if (hasData) { out += data.toString(); data.setLength(0); hasData = false }
            l.startsWith(":") -> Unit
            l.startsWith("data:") -> {
                if (hasData) data.append('\n')
                data.append(l.removePrefix("data:").removePrefix(" "))
                hasData = true
            }
        }
    }

    companion object {
        const val DONE = "[DONE]"
    }
}

/**
 * Cuts a growing text into sentences. A sentence ends at . ! ? or the Hindi danda (with any closing quote or bracket after it),
 * followed by a space and the next word, or at a blank line. Not at "2.5 km" (no space after the point), "Dr. Rao", "e.g. this",
 * "7 p.m. tomorrow" or "wait... what" (a lower-case word after a point continues the sentence). The end of a sentence is known only
 * once the next word has begun, so the last one comes from [rest].
 */
class SentenceSplitter {
    private val buf = StringBuilder()

    /** Adds [text]; the sentences it completed, in order, each with its spaces trimmed. */
    fun feed(text: String): List<String> {
        buf.append(text)
        val out = ArrayList<String>()
        var cut = boundary()
        while (cut > 0) {
            buf.substring(0, cut).trim().takeIf { it.isNotEmpty() }?.let(out::add)
            buf.delete(0, cut)
            cut = boundary()
        }
        return out
    }

    /** What is left after the last complete sentence: the end of the reply. */
    fun rest(): String = buf.toString().trim().also { buf.setLength(0) }

    /** Where the first complete sentence in [buf] ends (exclusive), or 0 when none is complete yet. */
    private fun boundary(): Int {
        var i = 0
        while (i < buf.length) {
            cutAt(i)?.let { return it }
            i++
        }
        return 0
    }

    /** At [i]: null when no sentence ends there (scan on), the end when one does, 0 when it cannot tell until more text comes. */
    private fun cutAt(i: Int): Int? = when {
        buf[i] == '\n' && i + 1 < buf.length && buf[i + 1] == '\n' -> if (buf.substring(0, i).isNotBlank()) i + 2 else null
        buf[i] !in ENDS -> null
        else -> {
            var j = i + 1
            while (j < buf.length && buf[j] in CLOSERS) j++
            when (endsHere(i, j)) { true -> j; false -> null; null -> 0 }
        }
    }

    /** At the punctuation [i] (closers up to [j]): true when a sentence ends, false when it does not, null when it cannot tell yet. */
    private fun endsHere(i: Int, j: Int): Boolean? {
        if (j >= buf.length) return null
        if (!buf[j].isWhitespace()) return false
        val k = (j until buf.length).firstOrNull { !buf[it].isWhitespace() } ?: return null
        // A lower-case word after it goes on with the sentence ("wait... what", '"Hi!" she said'), as does a point after "Dr".
        return !(buf[k].isLowerCase() || (buf[i] == '.' && abbreviation(i)))
    }

    /** The word before the point at [i] is one that takes a point and goes on ("Dr", "Mr", "St", "vs", "No"). */
    private fun abbreviation(i: Int): Boolean {
        var s = i
        while (s > 0 && (buf[s - 1].isLetter() || buf[s - 1] == '.')) s--
        return buf.substring(s, i).lowercase() in ABBREVIATIONS
    }

    private companion object {
        val ENDS = setOf('.', '!', '?', '।')
        val CLOSERS = setOf('"', '\'', ')', ']', '”', '’', '»')
        val ABBREVIATIONS = setOf(
            "mr", "mrs", "ms", "dr", "st", "sr", "jr", "vs", "nos", "approx", "e.g", "i.e", "rs", "lt", "mt", "prof", "a.m", "p.m", "govt",
            "dept",
        )
    }
}
