package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Telling
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Records real answers of Meg's chat model for MegChatRealTest to replay: everyday talk that the grammar does not parse (a joke, a
 * near miss of "navigate to", a feeling, something the car cannot do), sent exactly as the car sends it ([MegHarness.messages],
 * [BrainWire.body]). Each raw response body is saved as `<id>.json`, and the second round, when the car would make one, as
 * `<id>.report.json`; `index.tsv` lists what was said. Ids, timestamps and fingerprints are taken out of the bodies.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*MegChatRecordTest*' -PmegRecord=src/test/resources/meg/fixtures --rerun  (relative to app/)
 *
 * Skipped without -PmegRecord: it needs the network. From a container whose proxy injects the OpenRouter key, the key sent is a
 * placeholder ("proxy-injected").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegChatRecordTest {
    private val out = System.getProperty("megRecord").orEmpty()

    /** The facts every recorded request is sent with; MegChatRealTest's host has the same car. */
    private val facts = BrainFacts(time = FIXED_TIME, car = CAR)

    @Test fun record() {
        assumeTrue("set -PmegRecord=<dir> to record the chat fixtures", out.isNotEmpty())
        val dir = File(out).apply { mkdirs() }
        val index = StringBuilder("id\tsaid\n")
        REQUESTS.forEach { (id, said) -> if (one(dir, id, said, null)) index.append(id).append('\t').append(said).append('\n') }
        // A reply that claims an action and calls no act, as the owner heard it: a real body with its words replaced and no call.
        val real = JSONObject(File(dir, "joke_en.json").readText())
        real.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content", CLAIM_WORDS).remove("tool_calls")
        if (one(dir, CLAIM_ID, CLAIM_SAID, real.toString(2) + "\n")) index.append(CLAIM_ID).append('\t').append(CLAIM_SAID).append('\n')
        File(dir, "index.tsv").writeText(index.toString())
    }

    /**
     * Records [said] as `<id>.json` ([fabricated] instead of a real first answer when given), the round after a claim with no act
     * as `<id>.again.json`, and the second round as `<id>.report.json`, each when the car would make it. False when skipped.
     */
    private fun one(dir: File, id: String, said: String, fabricated: String?): Boolean {
        // Only what the grammar misses ever reaches the chat: a request it parses would record an answer the car never asks for.
        if (LocalGrammar.parse(said) != null) { println("skipped $id: the grammar parses \"$said\""); return false }
        var sent = MegHarness.messages(facts.copy(seed = id.hashCode()), emptyList(), said)
        val first = fabricated ?: post(sent, act = true)
        File(dir, "$id.json").writeText(first)
        var turn = BrainWire.parse(first)
        val words = turn?.reply
        if (turn != null && words != null && turn.commands.isEmpty() && MegClaims.claims(words.text)) {
            sent = MegClaims.unclaim(sent)
            val again = post(sent, act = true)
            File(dir, "$id.again.json").writeText(again)
            turn = BrainWire.parse(again)
        }
        val happened = happened(turn, said, sent)
        if (turn != null && happened != null) File(dir, "$id.report.json").writeText(post(MegHarness.report(sent, turn, happened), act = false))
        return true
    }

    /** What the second round is told, when the car would make one (as MegChat and MegHarness.telling decide); null for none. */
    private fun happened(turn: BrainTurn?, said: String, sent: List<BrainMessage>): String? {
        if (turn == null || turn.commands.isEmpty()) return null
        val leaked = MegClaims.leaked(turn.commands, sent, said)
        val acts = ActForms.parse(turn.commands - leaked.toSet())
        if (acts.isEmpty()) return if (leaked.isNotEmpty()) MegClaims.jokeNotCommand(leaked) else MegHarness.cannotDo(turn.commands)
        val dropped = turn.commands.filter { it in leaked || ActForms.parse(listOf(it)).isEmpty() }
        val c = PlanContext(LocalGrammar.detectLang(said), car = { CAR })
        val outcome = Planner.plan(acts.singleOrNull() ?: MegCommand.Multi(acts), c)
        return (MegHarness.telling(turn.reply, outcome, null, turn.commands.size, dropped) as? Telling.Retell)?.happened
    }

    private fun post(messages: List<BrainMessage>, act: Boolean): String {
        val r = BrainWire.post("proxy-injected", BrainWire.body(messages, act), BrainClient.CONNECT_MS, READ_MS)
        check(r.status == HTTP_OK && r.body != null) { "HTTP ${r.status}" }
        return scrub(r.body!!)
    }

    /** The body without anything that could tie it to an account or a moment: response and call ids, timestamps, fingerprints. */
    private fun scrub(body: String): String {
        val o = JSONObject(body)
        listOf("id", "created", "system_fingerprint").forEach { o.remove(it) }
        val choices = o.optJSONArray("choices") ?: JSONArray()
        for (i in 0 until choices.length()) {
            val calls = choices.optJSONObject(i)?.optJSONObject("message")?.optJSONArray("tool_calls") ?: continue
            for (j in 0 until calls.length()) calls.optJSONObject(j)?.put("id", "call_$j")
        }
        return o.toString(2) + "\n"
    }

    companion object {
        const val FIXED_TIME = "Tuesday, 15 December 2026, 6:10 PM (Asia/Kolkata, UTC+05:30)"
        val CAR = CarFacts(running = true, fuelPct = 23.0, rangeKm = 140.0)
        private const val READ_MS = 20_000
        const val CLAIM_ID = "claim_dest"
        const val CLAIM_SAID = "make the airport my destination"
        const val CLAIM_WORDS = "[cheerfully] Done, destination set to the airport!"
        private const val HTTP_OK = 200

        /** id to what the driver said. One the grammar parses is skipped (it never reaches the chat). */
        val REQUESTS = listOf(
            "joke_en" to "tell me a joke",
            "joke_hi" to "ek joke sunao",
            "dest_put" to "put the airport in the maps",
            "dest_hi" to "airport ka destination daal do",
            "dest_as" to "can you make Indiranagar the destination",
            "chat_hi" to "kuch interesting batao yaar",
            "late_wife" to "let my wife know I'm running late",
            "ac_music" to "it's hot, turn on the AC and put some music on",
            "hungry_en" to "I'm hungry",
            "hungry_hi" to "bhookh lagi hai yaar",
            "too_loud" to "it's too loud",
            "cant_hear" to "I can barely hear this song",
            "milk" to "remind me to buy milk",
            "ac_on" to "turn on the AC",
            "windows" to "open the windows a bit",
            "somewhere_nice" to "take me somewhere nice",
            "traffic_hi" to "yaar aaj bahut traffic hai, bore ho raha hoon",
            "stressed" to "I'm so stressed about this meeting",
            "who_are_you" to "who are you exactly",
            "mysore" to "can I make it to Mysore without filling up",
            "coffee" to "I could really use a coffee",
            "sleepy_hi" to "neend aa rahi hai",
            "romantic" to "something romantic for the drive",
        )
    }
}
