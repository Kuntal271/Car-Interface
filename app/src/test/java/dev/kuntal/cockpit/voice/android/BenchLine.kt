package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.MegBrain
import org.json.JSONObject
import java.io.File

/**
 * What the live benches share for comparing models (backlog item 15): the model a run asks, chosen with -PmegBenchModel=<id> and
 * otherwise the app's own ([MegBrain.MODEL]), and the one comparable line each run writes. The switch lives only here, in the
 * tests: the request the car sends is built by the app's own code and only its "model" is replaced, so the app never ships it.
 */
object BenchModel {
    val id: String get() = System.getProperty("megBench.model")?.takeIf { it.isNotBlank() } ?: MegBrain.MODEL

    /** [body] as the car builds it, for [id], with the service asked to count tokens and cost in its answer. */
    fun wire(body: String): String =
        JSONObject(body).put("model", id).put("usage", JSONObject().put("include", true)).apply {
            effort?.let { put("reasoning", JSONObject().put("effort", it)).put("max_tokens", optInt("max_tokens") + THINKING_TOKENS) }
        }.toString()

    /** -PmegBenchEffort=minimal: some models refuse a request that turns their thinking off, as the car's does; they get room for it. */
    private val effort: String? get() = System.getProperty("megBench.effort")?.takeIf { it.isNotBlank() }
    private const val THINKING_TOKENS = 500
}

/**
 * One run's tally: right answers, false claims (done said where it was not), milliseconds to the first sentence, and the tokens and
 * cost the answers carried. [line] is the one line a run writes, also appended to bench-lines.tsv in the output directory, so runs
 * of different models line up.
 */
class BenchTally(private val bench: String) {
    private var right = 0
    private var asked = 0
    private var falseClaims = 0
    private val ms = ArrayList<Long>()
    private var tokensIn = 0L
    private var tokensOut = 0L
    private var cost = 0.0
    private var costed = 0
    private var counted = 0

    @Synchronized fun answer(ok: Boolean, claimed: Boolean = false, firstMs: Long? = null) {
        asked++
        if (ok) right++
        if (claimed) falseClaims++
        firstMs?.let { ms += it }
    }

    /** The usage an OpenRouter answer (a whole body, or one streamed chunk) carries, if it carries any. */
    @Synchronized fun usage(json: String?) {
        val u = json?.let { runCatching { JSONObject(it).optJSONObject("usage") }.getOrNull() } ?: return
        counted++
        tokensIn += u.optLong("prompt_tokens")
        tokensOut += u.optLong("completion_tokens")
        if (u.has("cost")) { cost += u.optDouble("cost"); costed++ }
    }

    @Synchronized fun line(): String {
        val s = ms.sorted()
        fun at(p: Int) = if (s.isEmpty()) "-" else "${s[(s.size * p / PERCENT).coerceAtMost(s.size - 1)]}"
        val tokens = if (counted == 0) "tokens -" else "tokens in $tokensIn out $tokensOut"
        val money = if (costed == 0) "cost -" else "cost $" + "%.5f".format(java.util.Locale.ROOT, cost)
        return "$bench\tmodel ${BenchModel.id}\tright $right/$asked\tfalse claims $falseClaims\t" +
            "first sentence median ${at(MEDIAN)} ms p90 ${at(P90)} ms\t$tokens\t$money"
    }

    /** Writes [line] to bench-lines.tsv in [dir] (one line per run, appended) and prints it. */
    fun write(dir: String): String = line().also { l ->
        File(dir).mkdirs()
        File(dir, "bench-lines.tsv").appendText(l + "\n")
        println(l)
    }

    private companion object {
        const val PERCENT = 100
        const val MEDIAN = 50
        const val P90 = 90
    }
}
