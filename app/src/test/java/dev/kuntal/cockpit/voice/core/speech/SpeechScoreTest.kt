package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Scores transcripts of the speech bench (tools/speech-bench) with the grammar the driver's words really go through:
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*SpeechScoreTest*' -PmegBench=<dir> --rerun
 *
 * The directory holds `set.tsv` (id, language, what was said, the same in Latin letters) and `hyp.tsv` (engine, level, id, voice, seconds,
 * transcript). Writes `score.tsv` and `wrong.tsv` there. Skipped without -PmegBench.
 */
class SpeechScoreTest {
    private class Said(val lang: String, val ref: String)
    private class Heard(val engine: String, val level: String, val id: String, val voice: String, val text: String)

    @Test fun score() {
        val dir = File(System.getProperty("megBench").orEmpty())
        assumeTrue("needs -PmegBench=<dir> with hyp.tsv", File(dir, "hyp.tsv").exists())
        val said = File(dir, "set.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t') }.associate { it[0] to Said(it[1], it[3]) }
        val heard = File(dir, "hyp.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t') }.map { Heard(it[0], it[1], it[2], it[3], it[5]) }
        val wrong = StringBuilder()
        val out = StringBuilder("engine\tlevel\tlang\tclips\tright_raw\tright_latin\tword_errors\n")
        heard.groupBy { it.engine }.forEach { (engine, all) ->
            (all.groupBy { it.level to "all" } + all.groupBy { it.level to said.getValue(it.id).lang } + all.groupBy { "all" to "all" }).forEach { (k, clips) ->
                val latin = clips.count { right(said.getValue(it.id).ref, HinglishScript.toLatin(it.text)) }
                val raw = clips.count { right(said.getValue(it.id).ref, it.text) }
                val errors = clips.sumOf { wordErrors(words(said.getValue(it.id).ref), words(HinglishScript.toLatin(it.text))) }
                val total = clips.sumOf { words(said.getValue(it.id).ref).size }
                out.append("$engine\t${k.first}\t${k.second}\t${clips.size}\t${pct(raw, clips.size)}\t${pct(latin, clips.size)}\t${pct(errors, total)}\n")
            }
            all.filter { !right(said.getValue(it.id).ref, HinglishScript.toLatin(it.text)) }.forEach {
                val ref = said.getValue(it.id).ref
                val latin = HinglishScript.toLatin(it.text)
                wrong.append("$engine\t${it.level}\t${it.id}\t${it.voice}\t$ref\t${it.text}\t$latin\t${LocalGrammar.parse(ref)?.command}\t${LocalGrammar.parse(latin)?.command}\n")
            }
        }
        File(dir, "score.tsv").writeText(out.toString())
        File(dir, "wrong.tsv").writeText(wrong.toString())
    }

    private fun pct(n: Int, of: Int) = String.format(Locale.US, "%.1f", 100.0 * n / of.coerceAtLeast(1))

    /** The same command with the same numbers; a name in it may be spelled a little differently (search and the phone book forgive that). */
    private fun right(ref: String, text: String): Boolean {
        val want = LocalGrammar.parse(figures(ref))?.command
        val got = LocalGrammar.parse(figures(text))?.command
        if (want == null || got == null) return want == null && got == null
        return want == got || (want.javaClass == got.javaClass && want !is MegCommand.Volume && close(want.toString(), got.toString()))
    }

    /** "ten minutes" and "10 minutes" are the same words: some engines write figures, some do not. */
    private fun figures(s: String) = s.split(' ').joinToString(" ") { w -> EN_NUMBERS[w.lowercase()] ?: w }

    private fun close(a: String, b: String): Boolean {
        if (a.filter(Char::isDigit) != b.filter(Char::isDigit)) return false
        val x = sound(a.substringAfter('('))
        val y = sound(b.substringAfter('('))
        return distance(x.toList(), y.toList()) <= maxOf(x.length, y.length) / LETTERS_PER_SLIP
    }

    private fun words(s: String) = LocalGrammar.normalize(s).split(' ').filter { it.isNotEmpty() }.map { LocalGrammar.number(it)?.toString() ?: sound(it) }
    private fun wordErrors(a: List<String>, b: List<String>) = distance(a, b)

    /** Spellings of one sound made equal: gaana/gana, ph/f, w/v, z/j, double letters. */
    private fun sound(s: String) = s.lowercase().filter(Char::isLetterOrDigit).replace("ee", "i").replace("oo", "u").replace("ph", "f").replace('w', 'v')
        .replace('z', 'j').replace(Regex("(.)\\1+"), "$1").replace("h", "")

    private fun <T> distance(a: List<T>, b: List<T>): Int {
        var row = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val next = IntArray(b.size + 1).also { it[0] = i }
            for (j in 1..b.size) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.size]
    }

    private companion object {
        const val LETTERS_PER_SLIP = 5
        val EN_NUMBERS = mapOf("eight" to "8", "ten" to "10", "twelve" to "12", "thirty" to "30")
    }
}
