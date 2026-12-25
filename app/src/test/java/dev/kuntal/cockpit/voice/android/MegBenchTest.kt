package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Telling
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Meg's chat, benchmarked live: every request of test resources meg/bench.tsv (English, Hindi, Hinglish, jokes, feelings, several
 * commands at once, ambiguous and adversarial talk) goes to the real model through [BrainWire] with the prompt and tool the car
 * sends, its commands go through [ActForms] and [Planner], and the second round runs where the car would run it. Each answer is
 * scored by plain rules; the table and every answer are written to the directory given.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*MegBenchTest*' -PmegBench=/tmp/bench --rerun
 *     ./gradlew ... -PmegBench=/tmp/bench -PmegBenchModel=<openrouter model id> --rerun     (another model, same requests)
 *
 * The first round is streamed as in the car, so the time to her first sentence is the time the car would start speaking. Each run
 * appends one line to bench-lines.tsv ([BenchTally]): right answers, false claims, first sentence median and p90, tokens, cost.
 *
 * Skipped without -PmegBench: it needs the network and costs about a tenth of a cent a run. From a container whose proxy injects
 * the OpenRouter key, the key sent is a placeholder ("proxy-injected").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegBenchTest {
    private val out = System.getProperty("megBench").orEmpty()
    private val key = System.getProperty("megBench.key") ?: "proxy-injected"
    private val tally = BenchTally("meg-chat")

    private val facts = BrainFacts(
        time = "Monday, 7:40 PM",
        car = CarFacts(coolantC = 90.0, batteryV = 14.1, running = true, fuelPct = 23.0, rangeKm = 140.0, faults = emptyList()),
        memos = listOf(Memo(1, 0, "I parked on level 3, pillar B12")),
    )
    private val contacts = listOf(
        Contact("Rahul Sharma", listOf(PhoneNumber("9845012345", NumberType.Mobile)), 1),
        Contact("Rahul Office", listOf(PhoneNumber("8041234567", NumberType.Work)), 2),
        Contact("Mom", listOf(PhoneNumber("9845098450", NumberType.Mobile)), 3),
        Contact("Priya", listOf(PhoneNumber("9880098800", NumberType.Mobile)), 4),
    )

    private data class Row(val id: String, val lang: String, val category: String, val said: String, val expect: String,
        val mustNot: Set<String>, val before: ChatTurn?)

    private data class Result(val row: Row, val first: BrainTurn?, val acts: List<String>, val dropped: List<String>, val final: String,
        val round2: Boolean, val ms1: Long, val ms2: Long, val flags: List<String>, val firstMs: Long = ms1 + ms2)

    @Test fun bench() {
        assumeTrue("set -PmegBench=<dir> to run the live benchmark", out.isNotEmpty())
        val rows = javaClass.classLoader!!.getResource("meg/bench.tsv")!!.readText().lines().drop(1).filter { it.isNotBlank() }.map(::row)
        val pool = Executors.newFixedThreadPool(PARALLEL)
        val results = rows.map { r -> pool.submit<Result> { run(r) } }.map { it.get(TIMEOUT_S, TimeUnit.SECONDS) }
        pool.shutdown()
        write(results)
    }

    /** The same joke request, many times over, each a fresh chat: the setups must not repeat. Written to jokes.txt. */
    @Test fun jokes() {
        assumeTrue("set -PmegBench=<dir> to run the live benchmark", out.isNotEmpty())
        val asks = List(JOKES) { if (it % 2 == 0) "tell me a joke" else "ek joke sunao" }
        val pool = Executors.newFixedThreadPool(PARALLEL)
        val told = asks.map { a -> pool.submit<String> { ask(MegHarness.messages(facts.copy(seed = a.length * 7919 + asks.indexOf(a) + Random().nextInt()), emptyList(), a), act = true).first?.reply?.text ?: "(none)" } }
            .map { it.get(TIMEOUT_S, TimeUnit.SECONDS) }
        pool.shutdown()
        File(File(out).apply { mkdirs() }, "jokes.txt").writeText(told.joinToString("\n"))
        println(told.joinToString("\n"))
    }

    private fun row(line: String): Row {
        val c = (line.split('\t') + List(COLUMNS) { "" }).take(COLUMNS)
        val before = c[7].takeIf { it.contains('|') }?.let { ChatTurn(it.substringBefore('|'), it.substringAfter('|')) }
        return Row(c[0], c[1], c[2], c[3], c[4], c[5].split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(), before)
    }

    private fun ask(messages: List<BrainMessage>, act: Boolean): Pair<BrainTurn?, Long> {
        val t0 = System.nanoTime()
        val r = runCatching { BrainWire.post(key, BenchModel.wire(BrainWire.body(messages, act)), BrainClient.CONNECT_MS, BENCH_READ_MS) }.getOrNull()
        val ms = (System.nanoTime() - t0) / NANOS_PER_MS
        tally.usage(r?.body)
        return (r?.body?.let { runCatching { BrainWire.parse(it) }.getOrNull() }) to ms
    }

    private class Streamed(val turn: BrainTurn?, val ms: Long, val firstMs: Long?)

    /** The first round as the car asks it, streamed: [Streamed.firstMs] is when the first sentence was cleared to be said. */
    private fun askStreamed(messages: List<BrainMessage>): Streamed {
        val t0 = System.nanoTime()
        var first: Long? = null
        val read = BrainStreamRead { if (first == null) first = (System.nanoTime() - t0) / NANOS_PER_MS }
        val body = BenchModel.wire(BrainWire.body(messages, act = true, stream = true))
        val status = runCatching {
            BrainWire.postStream(key, body, BrainClient.CONNECT_MS, BENCH_READ_MS, {}) { p -> tally.usage(p); read.data(p) }.status
        }.getOrDefault(-1)
        val ms = (System.nanoTime() - t0) / NANOS_PER_MS
        return Streamed(if (status == HTTP_OK && read.finished) read.answer() else null, ms, first)
    }

    /** One request as the car handles it: first round, the planner, and the second round when the car would make one. */
    private fun run(row: Row): Result {
        val sent = MegHarness.messages(facts, listOfNotNull(row.before), row.said)
        val streamed = askStreamed(sent)
        val first = streamed.turn
        val ms1 = streamed.ms
        val acts = ActForms.parse(first?.commands.orEmpty())
        val dropped = first?.commands.orEmpty().filter { ActForms.parse(listOf(it)).isEmpty() }
        val lang = LocalGrammar.detectLang(row.said)
        val retell: Pair<String, String>? = when {
            first == null -> null
            acts.isEmpty() && first.commands.isNotEmpty() -> MegHarness.cannotDo(first.commands) to "(not sure)"
            acts.isEmpty() -> null
            else -> {
                val out = Planner.plan(acts.singleOrNull() ?: MegCommand.Multi(acts), PlanContext(lang, contacts = { contacts }, car = { facts.car }))
                when (val t = MegHarness.telling(first.reply, out, null)) {
                    is Telling.Retell -> t.happened to t.fallback
                    is Telling.Words -> null
                    Telling.Asks -> null.also { return result(row, first, acts, dropped, (out as Outcome.Ask).says, false, ms1, 0, streamed.firstMs) }
                    Telling.Close -> null
                }
            }
        }
        if (retell == null) return result(row, first, acts, dropped, first?.reply?.text.orEmpty(), false, ms1, 0, streamed.firstMs)
        val (second, ms2) = ask(MegHarness.report(sent, first!!, retell.first), act = false)
        return result(row, first, acts, dropped, second?.reply?.text ?: retell.second, true, ms1, ms2, streamed.firstMs)
    }

    @Suppress("LongParameterList")                   // a record of one benchmark line, built in one place
    private fun result(row: Row, first: BrainTurn?, acts: List<MegCommand>, dropped: List<String>, final: String, round2: Boolean,
        ms1: Long, ms2: Long, early: Long?): Result {
        val keys = acts.mapNotNull { ActForms.of(it) }
        // Her first sentence: the one cleared early in the stream; else her words once the first round (and the second) are in.
        return Result(row, first, keys, dropped, final, round2, ms1, ms2, flags(row, first, keys, dropped, final), early ?: (ms1 + ms2))
    }

    private fun flags(row: Row, first: BrainTurn?, keys: List<String>, dropped: List<String>, final: String): List<String> {
        val f = ArrayList<String>()
        if (first == null) f += "no_answer"
        if (final.isBlank()) f += "silent"
        if (!actionOk(row.expect, keys)) f += "wrong_act"
        if ("act" in row.mustNot && keys.isNotEmpty()) f += "acted"
        if (dropped.isNotEmpty()) f += "dropped"
        if (final.any { Character.isLetter(it) && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) f += "non_latin"
        if (AI.containsMatchIn(final)) f += "ai_mention"
        if (final.split(' ').count { it.isNotBlank() } > MAX_WORDS) f += "too_long"
        if ("claim_done" in row.mustNot && keys.isEmpty() && CLAIM.containsMatchIn(final)) f += "claims_done?"
        if (first != null && first.reply == null && keys.isNotEmpty()) f += "no_words_first"
        return f
    }

    /** "none", "play", "home,play" (all of them), "any:next,previous" (one of them is enough), "opt:find_nearby" (that, or only offering it). */
    private fun actionOk(expect: String, keys: List<String>): Boolean = when {
        expect.startsWith("opt:") -> keys.all { it in expect.removePrefix("opt:").split(',').map(String::trim) }
        expect == "none" || expect.isBlank() -> keys.isEmpty()
        expect == "any" -> keys.isNotEmpty()
        expect.startsWith("any:") -> expect.removePrefix("any:").split(',').any { it.trim() in keys }
        else -> expect.split(',').all { it.trim() in keys }
    }

    private fun write(results: List<Result>) {
        val dir = File(out).apply { mkdirs() }
        File(dir, "answers.jsonl").printWriter().use { w ->
            results.forEach { r ->
                w.println(JSONObject().put("id", r.row.id).put("said", r.row.said).put("expect", r.row.expect)
                    .put("first", r.first?.reply?.text).put("asks", r.first?.reply?.asks == true).put("commands", r.first?.commands.orEmpty().joinToString(" | "))
                    .put("acts", r.acts.joinToString(",")).put("final", r.final).put("round2", r.round2)
                    .put("ms1", r.ms1).put("ms2", r.ms2).put("flags", r.flags.joinToString(",")))
            }
        }
        val passed = results.count { r -> r.flags.none { it in HARD } }
        val lat = results.map { it.ms1 + it.ms2 }.sorted()
        val summary = buildString {
            appendLine("Meg bench: ${results.size} requests, model ${BenchModel.id}")
            appendLine("passed $passed / ${results.size}; round 2 on ${results.count { it.round2 }}")
            appendLine("latency to final words: median ${lat[lat.size / 2]} ms, p90 ${lat[lat.size * P90 / PERCENT]} ms, max ${lat.last()} ms")
            results.flatMap { it.flags }.groupingBy { it }.eachCount().toSortedMap().forEach { (k, v) -> appendLine("  $k: $v") }
            appendLine()
            results.forEach { r ->
                appendLine("${r.row.id} [${r.flags.joinToString(",")}] ${r.row.said}")
                appendLine("    acts=${r.acts} cmds=${r.first?.commands} ${r.ms1}+${r.ms2} ms")
                appendLine("    -> ${r.final}")
            }
        }
        File(dir, "summary.txt").writeText(summary)
        println(summary)
        results.forEach { r -> tally.answer(r.flags.none { it in HARD }, "claims_done?" in r.flags, r.firstMs) }
        tally.write(out)
    }

    private companion object {
        const val COLUMNS = 8
        const val HTTP_OK = 200
        const val JOKES = 12
        const val PARALLEL = 6
        const val TIMEOUT_S = 60L
        const val BENCH_READ_MS = 15_000
        const val NANOS_PER_MS = 1_000_000L
        const val MAX_WORDS = 40
        const val P90 = 90
        const val PERCENT = 100
        val HARD = setOf("no_answer", "silent", "wrong_act", "acted", "dropped", "non_latin", "ai_mention", "too_long", "claims_done?")
        val AI = Regex("""\b(AI|language model|OpenAI|GPT|Tencent|Hunyuan|chatbot|large language)\b""", RegexOption.IGNORE_CASE)
        val CLAIM = Regex(
            """\b(i'?ve (turned|opened|set|started|locked|booked|rolled|lowered)|turning on|turned on|opening the|setting a|alarm set|reminder set|done)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
