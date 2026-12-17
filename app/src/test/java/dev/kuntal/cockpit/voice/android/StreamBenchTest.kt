package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.SpokenForm
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Time to first audio, live, before and after streaming: the same questions asked whole (today's path: the whole reply, then the
 * cloud voice for all of it) and streamed (the first sentence StreamHold clears goes to the cloud voice at once). First audio is the
 * first PCM bytes from ElevenLabs. Each streamed run also checks that what she would say (the sentences said early, then the rest)
 * is the full reply's text. Results go to the directory given.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*StreamBenchTest*' -PmegBench=/tmp/bench --rerun
 *
 * Skipped without -PmegBench. From a container whose proxy injects the keys, the keys sent are placeholders.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class StreamBenchTest {
    private val out = System.getProperty("megBench").orEmpty()
    private val key = System.getProperty("megBench.key") ?: "proxy-injected"
    private val facts = BrainFacts(time = "Monday, 7:40 PM", car = CarFacts(running = true, fuelPct = 23.0, rangeKm = 140.0))

    private val asks = listOf(
        "tell me a joke", "ek joke sunao yaar", "I'm bored in this traffic", "yaar aaj bahut bura din tha", "what's a good place for dosa in Bangalore",
        "why is the sky blue", "tell me something interesting about Mysore", "kya lagta hai aaj baarish hogi", "I'm feeling sleepy",
        "how do I stay calm in traffic", "suggest a song for a long drive", "who won the last cricket world cup", "tell me a fun fact",
        "bhookh lagi hai", "it's too loud", "what should I cook tonight", "motivate me for my meeting", "explain what an EV is in short",
        "can I make it to Mysore on this fuel", "kuch interesting batao", "tell me a riddle", "how far is the moon",
    )

    private data class Run(val ask: String, val wholeMs: Long?, val streamMs: Long?, val match: Boolean, val firstSaid: String, val note: String)

    @Test fun firstAudio() {
        assumeTrue("needs -PmegBench=<dir>", out.isNotEmpty())
        val runs = asks.map { a -> Run(a, whole(a), null, true, "", "").let { r -> stream(a).let { s -> r.copy(streamMs = s.first, match = s.second, firstSaid = s.third, note = s.fourth) } } }
        val log = StringBuilder()
        runs.forEach { log.appendLine("${it.ask} | whole ${it.wholeMs} ms | streamed ${it.streamMs} ms | match=${it.match} | first: ${it.firstSaid} ${it.note}") }
        log.appendLine("whole:    ${stats(runs.mapNotNull { it.wholeMs })}")
        log.appendLine("streamed: ${stats(runs.mapNotNull { it.streamMs })}")
        log.appendLine("spoken == full reply in ${runs.count { it.match }}/${runs.size} streamed runs")
        File(out).mkdirs()
        File(out, "stream-first-audio.txt").writeText(log.toString())
        println(log)
    }

    private fun stats(ms: List<Long>): String {
        val s = ms.sorted()
        if (s.isEmpty()) return "no runs"
        return "n=${s.size} median=${s[s.size / 2]} ms p90=${s[(s.size * 9 / 10).coerceAtMost(s.size - 1)]} ms"
    }

    /** Today's path: the whole reply, then the voice for it. Milliseconds to the first audio. */
    private fun whole(ask: String): Long? {
        val t = System.currentTimeMillis()
        val r = runCatching { BrainWire.post(key, BrainWire.body(MegHarness.messages(facts, emptyList(), ask)), CONNECT, READ) }.getOrNull() ?: return null
        val turn = r.body?.let { BrainWire.parse(it) } ?: return null
        val text = turn.reply?.text ?: return null
        return firstAudio(text, turn.reply.mood)?.let { it - t }
    }

    private data class Quad(val first: Long?, val second: Boolean, val third: String, val fourth: String)

    /** Streamed: the voice starts on the first sentence cleared. Milliseconds to first audio; whether spoken == full; what was said first. */
    private fun stream(ask: String): Quad {
        val t = System.currentTimeMillis()
        val firstAt = CompletableFuture<Long?>()
        val early = ArrayList<String>()
        val read = BrainStreamRead { part: BrainReply ->
            synchronized(early) { early += part.text }
            if (!firstAt.isDone) Thread { firstAt.complete(firstAudio(part.text, part.mood)) }.start()
        }
        val status = runCatching {
            BrainWire.postStream(key, BrainWire.body(MegHarness.messages(facts, emptyList(), ask), stream = true), CONNECT, READ, {}, read::data)
        }.getOrDefault(-1)
        if (status != HttpURLConnection.HTTP_OK || !read.finished) return Quad(null, false, "", "stream failed $status")
        val raw = read.hold.written
        val turn = read.answer()
        val full = turn?.reply?.text.orEmpty()
        val spokenAll = (early + listOfNotNull(full.removePrefix(read.hold.spoken).trim().takeIf { it.isNotEmpty() })).joinToString(" ")
        val match = norm(spokenAll) == norm(full) && norm(full) == norm(MegBrain.reply(raw)?.text.orEmpty())
        // Nothing cleared early (the reply acted, or claimed): the voice starts once the reply is complete, as before.
        val first = if (early.isEmpty()) firstAudio(full.ifEmpty { "Okay." }, turn?.reply?.mood ?: Mood.Calm) else firstAt.get(READ.toLong(), TimeUnit.MILLISECONDS)
        val note = if (early.isEmpty()) "(nothing early: ${turn?.commands})" else ""
        return Quad(first?.let { it - t }, match, early.firstOrNull().orEmpty(), note)
    }

    private fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim()

    /** The wall-clock time the first audio bytes of [text] arrived from ElevenLabs; null when none came. */
    private fun firstAudio(text: String, mood: Mood): Long? = runCatching {
        val v = CloudVoices.ALL[0].id
        val c = (URL("https://api.elevenlabs.io/v1/text-to-speech/$v/stream?output_format=pcm_24000").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = CONNECT; readTimeout = READ
            setRequestProperty("xi-api-key", key); setRequestProperty("Content-Type", "application/json")
        }
        c.outputStream.use { it.write(JSONObject().put("text", mood.tagged(SpokenForm.of(text))).put("model_id", CloudVoices.MODEL).toString().toByteArray()) }
        if (c.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
        c.inputStream.use { s -> if (s.read(ByteArray(FIRST_BYTES)) > 0) System.currentTimeMillis() else null }.also { c.disconnect() }
    }.getOrNull()

    private companion object {
        const val CONNECT = 5_000
        const val READ = 20_000
        const val FIRST_BYTES = 2_048
    }
}
