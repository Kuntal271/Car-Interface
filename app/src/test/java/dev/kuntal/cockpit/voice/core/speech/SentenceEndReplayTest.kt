package dev.kuntal.cockpit.voice.core.speech

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * How long a driver waits for the final words, worked out from recorded answers without asking the service again:
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*SentenceEndReplayTest*' -PmegBench=<dir> --rerun
 *
 * `audio/` holds the clips by the path after the colon (16 kHz PCM): where the sound itself is quiet, no last answer is waited for.
 * `replay.tsv`, one answer per line: clip, end of the speech (ms), audio sent (ms), time taken (ms), end of the last word (ms), text.
 * Between two recorded answers that agree the answer is the same; between two that differ it is not known, and the later one is used, at
 * its own time, so the waits come out a little long rather than too short. Writes `replayed.tsv`.
 */
class SentenceEndReplayTest {
    private class Answer(val sentMs: Int, val tookMs: Int, val lastMs: Int, val text: String)

    @Test fun replay() {
        val dir = File(System.getProperty("megBench").orEmpty())
        assumeTrue("needs -PmegBench=<dir> with replay.tsv", File(dir, "replay.tsv").exists())
        val clips = File(dir, "replay.tsv").readLines().map { it.split('\t') }.groupBy({ it[0] to it[1].toInt() }) { Answer(it[2].toInt(), it[3].toInt(), it[4].toInt(), it[5]) }
        val out = clips.map { (clip, answers) ->
            val end = SentenceEnd()
            val sound = File(dir, "audio/" + clip.first.substringAfter(':')).takeIf { it.exists() }?.readBytes()?.let { b ->
                ShortArray(b.size / 2) { ((b[2 * it + 1].toInt() shl 8) or (b[2 * it].toInt() and 0xFF)).toShort() }
            }
            var asked = 0
            val full = HinglishScript.forMeg(answers.last().text)
            var at = SentenceEnd.FIRST_MS
            var free = 0                                         // when the request before this one was answered
            var said = ""
            var ifQuiet: Heard? = null
            while (true) {
                val h = ifQuiet
                if (h != null && sound != null && Hush.since(h.lastWordMs, sound, minOf(at * SpeechWav.RATE / 1_000, sound.size))) {
                    said = h.text
                    free = at
                    break
                }
                asked++
                val before = answers.lastOrNull { it.sentMs <= at }
                val after = answers.firstOrNull { it.sentMs >= at }
                val same = before != null && (after == null || (before.text == after.text && before.lastMs <= after.lastMs))
                val a = if (same) before!! else after!!
                if (!same) at = maxOf(at, a.sentMs)
                free = maxOf(at, free) + a.tookMs
                val n = end.hear(Heard(HinglishScript.forMeg(a.text), minOf(a.lastMs, at), at))
                if (n is SentenceEnd.Next.Done) said = n.text
                if (n !is SentenceEnd.Next.At) break
                ifQuiet = n.ifQuiet.takeIf { n.audioMs >= free }
                at = maxOf(n.audioMs, free)
            }
            listOf(clip.first, SentenceEnd.waitMs(full), free - clip.second, if (said == full) "whole" else "CUT", said, full, asked).joinToString("\t")
        }
        File(dir, "replayed.tsv").writeText(out.joinToString("\n", postfix = "\n"))
        println(String.format(Locale.US, "%d clips", out.size))
    }
}
