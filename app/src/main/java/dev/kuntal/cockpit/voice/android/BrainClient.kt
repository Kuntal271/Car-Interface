package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection

/**
 * Meg's chat through OpenRouter ([MegHarness] holds the prompt, [BrainWire] the request), with the key from [ApiKeys]. Keeps the
 * last few exchanges, forgotten after a pause. [ask] and [report] block: call them off the main
 * thread. [cancel] (any thread) cuts off the request in flight, so a barge-in never waits behind an answer nobody wants.
 */
class BrainClient(private val online: () -> Boolean = { true }) : Brain {
    private val history = ArrayList<ChatTurn>()          // guarded by itself
    @Volatile private var lastMs = 0L
    @Volatile private var inFlight: HttpURLConnection? = null

    /** The key comes from the build ([ApiKeys]): nothing is typed or pasted on the phone. */
    override val hasKey: Boolean get() = ApiKeys.has(ApiKey.OpenRouter)

    /** Meg's answer to [said]: words, commands or both. Blocking. Nothing is remembered until [remember]: a cut-off turn leaves no trace. */
    override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
        val k = ApiKeys.get(ApiKey.OpenRouter) ?: return BrainAnswer.KeyRefused
        // No network: say so at once, not after the connect timeout.
        if (!online()) return BrainAnswer.Unreachable
        val past = synchronized(history) {
            if (nowMs - lastMs > MegBrain.FORGET_AFTER_MS) history.clear()
            history.toList()
        }
        val sent = MegHarness.messages(facts, past, said)
        return answer(call(k, BrainWire.body(sent), READ_MS), sent)
    }

    private fun answer(r: BrainWire.Reply?, sent: List<BrainMessage>): BrainAnswer {
        if (r?.status in REFUSED) return BrainAnswer.KeyRefused
        val body = r?.body ?: return BrainAnswer.Unreachable
        val turn = runCatching { BrainWire.parse(body) }.getOrNull()
        return if (turn == null) BrainAnswer.Empty else BrainAnswer.Said(turn, sent)
    }

    /**
     * The second round: [happened] (what the planner reported, or what went wrong) given back to the model, which says it in her
     * own words. Null when it does not answer in time; the caller then says [happened] itself. Blocking.
     */
    override fun report(first: BrainAnswer.Said, happened: String): BrainReply? {
        val k = ApiKeys.get(ApiKey.OpenRouter) ?: return null
        val r = call(k, BrainWire.body(MegHarness.report(first.sent, first.turn, happened), act = false), REPORT_READ_MS) ?: return null
        return r.body?.let { b -> runCatching { BrainWire.parse(b) }.getOrNull() }?.reply
    }

    /**
     * The round after an answer that claimed an action without calling act: the model may act now or take the claim back. Its
     * answer continues from these messages, so a second round after it ([report]) sees the whole exchange. Blocking.
     */
    override fun again(first: BrainAnswer.Said): BrainAnswer {
        val k = ApiKeys.get(ApiKey.OpenRouter) ?: return BrainAnswer.KeyRefused
        val sent = MegClaims.unclaim(first.sent)
        return answer(call(k, BrainWire.body(sent), REPORT_READ_MS), sent)
    }

    /** The exchange as it really ended (what she said, or did), kept for the next few turns. */
    override fun remember(said: String, meg: String, nowMs: Long) {
        synchronized(history) {
            history += ChatTurn(said, meg)
            while (history.size > MegBrain.MAX_TURNS) history.removeAt(0)
        }
        lastMs = nowMs
    }

    /** Cuts off the request in flight, if any. Any thread; the socket is closed off the caller's thread. */
    override fun cancel() {
        val c = inFlight ?: return
        inFlight = null
        Thread({ runCatching { c.disconnect() } }, "meg-brain-cancel").start()
    }

    private fun call(key: String, body: String, readMs: Int): BrainWire.Reply? = try {
        BrainWire.post(key, body, CONNECT_MS, readMs) { inFlight = it }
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
        /** Unauthorised, out of credit, forbidden: the key, not the network. */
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
