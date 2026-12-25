package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.CloudAnswer
import dev.kuntal.cockpit.voice.core.CloudCredit
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/**
 * Meg's chat through OpenRouter ([MegHarness] holds the prompt, [BrainWire] the request), with the key from [ApiKeys]. Keeps the
 * last few exchanges, forgotten after a pause. [ask] and [report] block: call them off the main
 * thread. [cancel] (any thread) cuts off the request in flight, so a barge-in never waits behind an answer nobody wants.
 */
class BrainClient(
    private val online: () -> Boolean = { true },
    private val key: () -> String? = { ApiKeys.get(ApiKey.OpenRouter) },
    private val url: URL = URL(BrainWire.URL_CHAT),
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : Brain {
    private val past = ChatPast()
    @Volatile private var inFlight: HttpURLConnection? = null
    @Volatile private var cancels = 0
    /** Until then the line is taken for dead ([REST_MS]): the network says it is there, but the last request got no answer at all. */
    @Volatile private var restUntil = Long.MIN_VALUE
    /** The first round now out with nothing heard back yet; null when none is, or once the line has shown it is alive. */
    private val silent = AtomicReference<Any?>(null)

    /** The key comes from the build ([ApiKeys]): nothing is typed or pasted on the phone. */
    override val hasKey: Boolean get() = key() != null

    /** Meg's answer to [said]: words, commands or both. Blocking. Nothing is remembered until [remember]: a cut-off turn leaves no trace. */
    override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
        val k = key() ?: return BrainAnswer.KeyRefused
        // No network: say so at once, not after the connect timeout.
        if (!online()) return BrainAnswer.Unreachable
        val sent = MegHarness.messages(facts, past.at(nowMs), said)
        return answer(call(k, BrainWire.body(sent), READ_MS), sent)
    }

    /**
     * The streamed [ask]: sentences go to [early] as soon as she may say them. An answer that broke before the first one is
     * asked for once more, whole; after one, the answer is [BrainAnswer.Unreachable] and the chat says she lost the line. When nothing
     * came back at all, asking again would only double the driver's wait: she says so, and the line rests. A [cancel] ends it at once.
     */
    override fun ask(facts: BrainFacts, said: String, nowMs: Long, early: (BrainReply) -> Unit): BrainAnswer {
        val k = key() ?: return BrainAnswer.KeyRefused
        if (resting()) return BrainAnswer.Unreachable
        val sent = MegHarness.messages(facts, past.at(nowMs), said)
        val g = cancels
        val read = BrainStreamRead(early)
        val mine = Any()
        silent.set(mine)
        val r = try {
            BrainWire.postStream(k, BrainWire.body(sent, stream = true), CONNECT_MS, READ_MS, { inFlight = it }, url) {
                silent.compareAndSet(mine, null)
                read.data(it)
            }
        } catch (_: IOException) {
            null
        } finally {
            silent.compareAndSet(mine, null)
        }
        if (g == cancels) restUntil = if (r == null) now() + REST_MS else Long.MIN_VALUE
        val turn = if (r?.status == HttpURLConnection.HTTP_OK) read.whole() else null
        return when {
            r?.status in REFUSED -> refused(r, now())
            turn != null -> BrainAnswer.Said(turn, sent, read.hold.spoken)
            g != cancels || read.spoke || r == null -> BrainAnswer.Unreachable
            else -> answer(call(k, BrainWire.body(sent), READ_MS), sent)            // nothing said yet: once more, whole
        }
    }

    /** No network, or the last request got no answer a moment ago. */
    private fun resting() = !online() || now() < restUntil

    private fun answer(r: BrainWire.Reply?, sent: List<BrainMessage>): BrainAnswer {
        if (r?.status in REFUSED) return refused(r, now())
        val body = r?.body ?: return BrainAnswer.Unreachable
        val turn = runCatching { BrainWire.parse(body) }.getOrNull()
        return if (turn == null) BrainAnswer.Empty else BrainAnswer.Said(turn, sent)
    }

    /**
     * The second round: [happened] (what the planner reported, or what went wrong) given back to the model, which says it in her
     * own words. Null when it does not answer in time; the caller then says [happened] itself. Blocking.
     */
    override fun report(first: BrainAnswer.Said, happened: String): BrainReply? {
        val k = key() ?: return null
        val r = call(k, BrainWire.body(MegHarness.report(first.sent, first.turn, happened), act = false), REPORT_READ_MS) ?: return null
        return r.body?.let { b -> runCatching { BrainWire.parse(b) }.getOrNull() }?.reply
    }

    /**
     * The round after an answer that claimed an action without calling act: the model may act now or take the claim back. Its
     * answer continues from these messages, so a second round after it ([report]) sees the whole exchange. Blocking.
     */
    override fun again(first: BrainAnswer.Said): BrainAnswer {
        val k = key() ?: return BrainAnswer.KeyRefused
        val sent = MegClaims.unclaim(first.sent)
        return answer(call(k, BrainWire.body(sent), REPORT_READ_MS), sent)
    }

    /** The exchange as it really ended (what she said, or did), kept for the next few turns. */
    override fun remember(said: String, meg: String, nowMs: Long) = past.add(ChatTurn(said, meg), nowMs)

    /** Cuts off the request in flight, if any. Any thread; the socket is closed off the caller's thread. */
    override fun cancel() {
        cancels++
        silent.set(null)
        val c = inFlight ?: return
        inFlight = null
        Thread({ runCatching { c.disconnect() } }, "meg-brain-cancel").start()
    }

    /** Out of time with not a byte back: the line is dead, as after a request that failed by itself, and rests ([REST_MS]). */
    override fun gaveUp() {
        if (silent.get() != null) restUntil = now() + REST_MS
        cancel()
    }

    private fun call(key: String, body: String, readMs: Int): BrainWire.Reply? = try {
        BrainWire.post(key, body, CONNECT_MS, readMs, url) { inFlight = it }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    companion object {
        const val CONNECT_MS = 3_000
        /** A spoken reply that takes longer than this is no longer a conversation; she says she cannot reach her chat. */
        const val READ_MS = 6_000
        /** The second round only rephrases a result she already has: past this she says the result as it is. */
        const val REPORT_READ_MS = 3_000
        /** After a request with no answer at all, new ones are not even tried for this long: each would cost the same silence. */
        const val REST_MS = 30_000L
        /** Unauthorised, out of credit, forbidden: the account, not the network ([refused]). */
        private val REFUSED = setOf(401, 402, 403)

        /** Whether the unit has a network that reaches the internet; true when it cannot tell. */
        fun online(ctx: Context): () -> Boolean = {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching {
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                cm == null || caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            }.getOrDefault(true)
        }
    }
}

/** Turned down at [nowMs]: an empty account, which her voice and hearing are told of too, or the key itself. */
private fun refused(r: BrainWire.Reply?, nowMs: Long): BrainAnswer {
    if (r == null || CloudAnswer.reason(r.status, r.error) != CloudAnswer.NO_CREDIT) return BrainAnswer.KeyRefused
    CloudCredit.out(nowMs)
    return BrainAnswer.NoCredit
}

/** The last few exchanges, forgotten after a pause. Any thread. */
private class ChatPast {
    private val turns = ArrayList<ChatTurn>()
    private var lastMs = 0L

    @Synchronized fun at(nowMs: Long): List<ChatTurn> {
        if (nowMs - lastMs > MegBrain.FORGET_AFTER_MS) turns.clear()
        return turns.toList()
    }

    @Synchronized fun add(t: ChatTurn, nowMs: Long) {
        turns += t
        while (turns.size > MegBrain.MAX_TURNS) turns.removeAt(0)
        lastMs = nowMs
    }
}
