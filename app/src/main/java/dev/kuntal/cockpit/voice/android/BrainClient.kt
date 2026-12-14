package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegHarness
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection

/**
 * Meg's chat through OpenRouter ([MegBrain] holds the prompt, [BrainWire] the request). Keeps the driver's OpenRouter key
 * (encrypted, in [SecretBox]) and the last few exchanges, forgotten after a pause. [ask] and [report] block: call them off the main
 * thread. [cancel] (any thread) cuts off the request in flight, so a barge-in never waits behind an answer nobody wants.
 */
class BrainClient(private val secrets: SecretBox, private val online: () -> Boolean = { true }) : Brain {
    @Volatile private var key: String? = null
    @Volatile private var keyRead = false
    private val history = ArrayList<ChatTurn>()          // guarded by itself
    @Volatile private var lastMs = 0L
    @Volatile private var inFlight: HttpURLConnection? = null

    override val hasKey: Boolean get() = currentKey() != null

    private fun currentKey(): String? {
        if (!keyRead) { key = secrets.get(SecretBox.OPENROUTER); keyRead = true }
        return key
    }

    /** Keeps a pasted key. False when [pasted] is not an OpenRouter key or the unit cannot store it safely. */
    override fun saveKey(pasted: String?): Boolean {
        val k = MegBrain.cleanKey(pasted) ?: return false
        if (!secrets.put(SecretBox.OPENROUTER, k)) return false
        key = k; keyRead = true
        return true
    }

    /** Meg's answer to [said]: words, commands or both. Blocking. Nothing is remembered until [remember]: a cut-off turn leaves no trace. */
    override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
        val k = currentKey() ?: return BrainAnswer.KeyRefused
        // No network: say so at once, not after the connect timeout.
        if (!online()) return BrainAnswer.Unreachable
        val past = synchronized(history) {
            if (nowMs - lastMs > MegBrain.FORGET_AFTER_MS) history.clear()
            history.toList()
        }
        val sent = MegHarness.messages(facts, past, said)
        return answer(call(k, BrainWire.body(sent), READ_MS), k, sent)
    }

    private fun answer(r: BrainWire.Reply?, k: String, sent: List<BrainMessage>): BrainAnswer {
        if (r?.status in REFUSED) {
            if (r?.status != HTTP_PAYMENT) forgetKey(k)                 // out of credit: the key itself is fine
            return BrainAnswer.KeyRefused
        }
        val body = r?.body ?: return BrainAnswer.Unreachable
        val turn = runCatching { BrainWire.parse(body) }.getOrNull()
        return if (turn == null) BrainAnswer.Empty else BrainAnswer.Said(turn, sent)
    }

    /**
     * The second round: [happened] (what the planner reported, or what went wrong) given back to the model, which says it in her
     * own words. Null when it does not answer in time; the caller then says [happened] itself. Blocking.
     */
    override fun report(first: BrainAnswer.Said, happened: String): BrainReply? {
        val k = currentKey() ?: return null
        val r = call(k, BrainWire.body(MegHarness.report(first.sent, first.turn, happened), act = false), REPORT_READ_MS) ?: return null
        return r.body?.let { b -> runCatching { BrainWire.parse(b) }.getOrNull() }?.reply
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

    /** A refused key is dropped, so the next tap on Chat On reads the clipboard for a new one. */
    private fun forgetKey(k: String) {
        if (key != k) return
        secrets.remove(SecretBox.OPENROUTER); key = null
    }

    companion object {
        const val CONNECT_MS = 3_000
        /** A spoken reply that takes longer than this is no longer a conversation; she says she cannot reach her chat. */
        const val READ_MS = 6_000
        /** The second round only rephrases a result she already has: past this she says the result as it is. */
        const val REPORT_READ_MS = 3_000
        private const val HTTP_PAYMENT = 402
        /** Unauthorised, out of credit, forbidden: the key, not the network. */
        private val REFUSED = setOf(401, HTTP_PAYMENT, 403)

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
