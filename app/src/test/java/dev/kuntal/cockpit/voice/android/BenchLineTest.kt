package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.MegBrain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The benches' model switch and their one comparable line (backlog 15), offline: no request is sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BenchLineTest {
    @After fun clear() { System.clearProperty("megBench.model") }

    @Test fun theAppsModelUnlessTheBenchIsToldAnother() {
        val body = BrainWire.body(emptyList())
        assertEquals(MegBrain.MODEL, JSONObject(BenchModel.wire(body)).getString("model"))
        System.setProperty("megBench.model", "other/model")
        val sent = JSONObject(BenchModel.wire(body))
        assertEquals("other/model", sent.getString("model"))
        assertEquals(true, sent.getJSONObject("usage").getBoolean("include"))
        assertEquals("the app's own request is untouched", MegBrain.MODEL, JSONObject(BrainWire.body(emptyList())).getString("model"))
    }

    @Test fun oneLineWithRightFalseClaimsLatencyTokensAndCost() {
        System.setProperty("megBench.model", "other/model")
        val t = BenchTally("meg-chat")
        listOf(100L, 200L, 300L, 400L, 500L, 600L, 700L, 800L, 900L, 1000L).forEachIndexed { i, ms -> t.answer(i < 8, claimed = i == 9, firstMs = ms) }
        t.usage("""{"usage":{"prompt_tokens":1000,"completion_tokens":50,"cost":0.0012}}""")
        t.usage("""{"choices":[]}""")
        t.usage("""{"usage":{"prompt_tokens":500,"completion_tokens":25,"cost":0.0003}}""")
        assertEquals(
            "meg-chat\tmodel other/model\tright 8/10\tfalse claims 1\tfirst sentence median 600 ms p90 1000 ms\ttokens in 1500 out 75\tcost $0.00150",
            t.line(),
        )
    }

    @Test fun withoutUsageItSaysSo() {
        val t = BenchTally("screen-steps").apply { answer(true) }
        assertEquals("screen-steps\tmodel ${MegBrain.MODEL}\tright 1/1\tfalse claims 0\tfirst sentence median - ms p90 - ms\ttokens -\tcost -", t.line())
    }
}
