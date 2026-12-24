package dev.kuntal.cockpit.voice.android.speech

import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.speech.Heard
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import dev.kuntal.cockpit.voice.core.speech.SentenceEnd
import dev.kuntal.cockpit.voice.core.speech.WakeTrim
import java.io.IOException
import kotlin.math.log10
import kotlin.math.sqrt

/** Why the cloud could not hear this sentence; the phone's own recogniser takes over. */
enum class CloudMiss { NoMic, KeyRefused, NoCredit, Network }

/** What a listen tells its caller, on the main thread: any number of [partial], then one of the others. */
class EarCalls(val partial: (String) -> Unit, val done: (String) -> Unit, val nothing: () -> Unit, val missed: (CloudMiss) -> Unit)

/**
 * Hears one sentence with a cloud recogniser ([Scribe]). While the driver talks, everything said so far is sent again every
 * [SentenceEnd.STEP_MS]: each answer is the live text on screen, and the one that finds the driver quiet for long enough is the
 * sentence, so nothing is left to wait for when they stop. A lost answer costs nothing either, as the next one holds all of it.
 *
 * Sound leaves the unit only here: from the wake phrase to the end of the sentence, and it is kept in memory only ([Take]).
 * The microphone is the one the wake word [handedOver] (main thread), else a new one from [openMic] (which may take a moment).
 * Two threads per listen, one reading the microphone and one asking; [listen] and [stop] are called on the main thread.
 */
class CloudEars(
    private val scribe: Scribe,
    private val handedOver: () -> OpenMic?,
    private val openMic: () -> OpenMic?,
    private val post: (Runnable) -> Unit,
    private val hints: () -> List<String> = { emptyList() },
    /** Told the length in ms of every piece of audio sent, for [SpeechMeter]. */
    private val sent: (Int) -> Unit = {},
) {
    private var current: Listen? = null

    fun listen(calls: EarCalls) {
        stop()
        current = Listen(calls).also { it.start() }
    }

    fun stop() { current?.stop(); current = null }

    private inner class Listen(private val calls: EarCalls) {
        // Taken at once, on the main thread: the wake word lets go of whatever nobody has taken by the end of the wake.
        private val handed: OpenMic? = handedOver()
        @Volatile private var on = true
        @Volatile private var mic: Mic? = handed?.mic
        // The asking thread's own.
        private var shown = ""
        private var last: Heard? = null
        private var failures = 0
        private var sentMs = -1

        fun start() = Thread(::ask, "meg-ears").start()

        fun stop() {
            on = false
            mic?.close()
            MegLevel.quiet()
            scribe.cancel()
        }

        /** The last word of this listen: the microphone closes first, so whoever listens next can have it. */
        private fun finish(f: () -> Unit): SentenceEnd.Next.At? {
            mic?.close()
            post(Runnable { if (on) { on = false; MegLevel.quiet(); f() } })
            return null
        }

        private fun ask() {
            val open = handed ?: openMic()?.also { mic = it.mic }
            if (open == null) { finish { calls.missed(CloudMiss.NoMic) }; return }
            if (!on) { open.mic.close(); return }                    // stopped while the microphone was opening
            val take = Take(open.before, SentenceEnd.LONGEST_MS + SPARE_MS)
            Thread({ record(open.mic, take) }, "meg-ears-mic").start()
            val beforeMs = open.before.size / SAMPLES_PER_MS
            val end = SentenceEnd(beforeMs)
            var next: SentenceEnd.Next.At? = SentenceEnd.Next.At(beforeMs + SentenceEnd.FIRST_MS)
            try {
                // Asked while the microphone already records: a yes costs no time, and a no hands over before the driver has said much.
                if (!scribe.reachable()) next = giveUp(CloudMiss.Network)
                while (next != null && on) next = round(take, next, end, woken = beforeMs > 0)
            } finally {
                take.end()
                open.mic.close()
            }
        }

        /**
         * Waits until [next], and sends what there is by then, unless the driver has plainly been quiet since a sentence that is
         * complete: that needs no asking. When to do so again; null: this listen is over, one way or another.
         */
        private fun round(take: Take, next: SentenceEnd.Next.At, end: SentenceEnd, woken: Boolean): SentenceEnd.Next.At? {
            take.waitFor(next.audioMs)
            val whole = next.ifQuiet?.takeIf { take.quietSince(it.lastWordMs) }
            if (!on || whole != null) return whole?.let { finish { calls.done(it.text) } }
            val (wav, ms) = take.await(next.audioMs)
            if (ms == sentMs) return giveUp(CloudMiss.NoMic)          // no sound has come since: the microphone was lost
            sentMs = ms
            sent(ms)
            val t = write(wav) ?: return if (failures > 0) SentenceEnd.Next.At(ms + SentenceEnd.STEP_MS) else null
            failures = 0
            return judge(t, ms, end, woken)
        }

        /** What an answer means: more to come (when to ask again), the sentence, nothing said, or a wake by mistake. */
        private fun judge(t: Transcript, ms: Int, end: SentenceEnd, woken: Boolean): SentenceEnd.Next.At? {
            // The sound begins with the wake phrase, so the first answer must show it. If not, she was not called: not a word more goes out.
            if (woken && last == null && !WakeTrim.wasCalled(t.text)) return finish(calls.nothing)
            val said = HinglishScript.forMeg(if (woken) WakeTrim.strip(t.text) else t.text)
            val heard = Heard(said, t.lastWordMs, ms).also { last = it }
            show(heard.text)
            return when (val next = end.hear(heard)) {
                is SentenceEnd.Next.At -> next
                is SentenceEnd.Next.Done -> finish { calls.done(next.text) }
                SentenceEnd.Next.Nothing -> finish(calls.nothing)
            }
        }

        /** The words, or null: a first lost answer is tried again ([failures] counts it), and anything worse ends the listen here. */
        private fun write(wav: ByteArray): Transcript? {
            val why = try {
                return scribe.write(wav, hints(), first = last == null)
            } catch (@Suppress("SwallowedException") e: KeyRefused) {
                CloudMiss.KeyRefused
            } catch (@Suppress("SwallowedException") e: OutOfCredit) {
                CloudMiss.NoCredit
            } catch (@Suppress("SwallowedException") e: IOException) {
                CloudMiss.Network
            } catch (@Suppress("TooGenericExceptionCaught", "SwallowedException") e: RuntimeException) {
                // Last stop on a bare thread: anything uncaught here would crash the whole launcher, not just this sentence.
                CloudMiss.Network
            }
            // Nothing heard so far: the connection is not there, and the phone's recogniser had better start while they still talk.
            if (why == CloudMiss.Network && last != null && ++failures < MAX_FAILURES) return null
            failures = 0
            giveUp(why)
            return null
        }

        /** The service or the microphone is gone. A sentence that was already complete is used; otherwise another recogniser asks again. */
        private fun giveUp(why: CloudMiss): SentenceEnd.Next.At? {
            val said = last?.takeIf { SentenceEnd.usable(it) }
            return finish { if (said != null) calls.done(said.text) else calls.missed(why) }
        }

        private fun show(text: String) {
            if (text.isBlank() || text == shown) return
            shown = text
            post(Runnable { if (on) calls.partial(text) })
        }

        private fun record(mic: Mic, take: Take) {
            val buf = ShortArray(FRAME)
            while (on) {
                val n = mic.read(buf)
                if (n <= 0 || !take.add(buf, n)) break
                if (on) MegLevel.mic(level(buf, n))
            }
            take.end()
        }
    }

    companion object {
        private const val FRAME = 1_280                  // 80 ms
        private const val SAMPLES_PER_MS = 16
        private const val SPARE_MS = 2_000
        private const val MAX_FAILURES = 2
        private const val FULL_SCALE = 32_768.0
        private const val DB = 20
        private const val QUIET_DBFS = -50.0
        private const val QUIET_RMS = -2
        private const val STEPS_PER_DB = .4

        /** The loudness of [n] samples on the scale Android's recogniser reports (-2 quiet, 10 loud), which [MegLevel] expects. */
        private fun level(buf: ShortArray, n: Int): Float {
            var sum = 0.0
            for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
            val dbfs = DB * log10(maxOf(sqrt(sum / n), 1.0) / FULL_SCALE)
            return (QUIET_RMS + (dbfs - QUIET_DBFS) * STEPS_PER_DB).toFloat()
        }
    }
}
