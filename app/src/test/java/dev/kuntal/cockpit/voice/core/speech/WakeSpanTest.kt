package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeSpanTest {
    private fun json(vararg w: Pair<String, Double>) =
        w.joinToString(", ", "{\n  \"result\" : [", "],\n  \"text\" : \"${w.joinToString(" ") { it.first }}\"\n}") { (t, s) ->
            "{\n      \"conf\" : 1.000000,\n      \"end\" : ${s + .2},\n      \"start\" : $s,\n      \"word\" : \"$t\"\n    }"
        }

    @Test fun findsWhereThePhraseBegan() {
        assertEquals(1_020, WakeSpan.startMs(json("tomorrow" to .3, "hey" to 1.02, "meg" to 1.3, "volume" to 1.7), WakePhrase.DEFAULT))
        assertEquals("a sound-alike, one word between", 500, WakeSpan.startMs(json("hey" to .5, "the" to .7, "mac" to .9), WakePhrase.DEFAULT))
        assertEquals("said twice: the last", 1_500, WakeSpan.startMs(json("hey" to .2, "meg" to .5, "hey" to 1.5, "meg" to 1.8), WakePhrase.DEFAULT))
    }

    @Test fun anotherPhraseThatIsOn() {
        val on = WakePhrase.options(setOf("girl", "hey_ai"))
        assertEquals(400, WakeSpan.startMs(json("so" to .1, "girl" to .4, "next" to .8), on))
        assertEquals(600, WakeSpan.startMs(json("hey" to .6, "a" to .8, "i" to .9), on))
    }

    @Test fun notHeardIsNull() {
        assertNull(WakeSpan.startMs(json("make" to .2, "it" to .5), WakePhrase.DEFAULT))
        assertNull(WakeSpan.startMs("{\"text\" : \"\"}", WakePhrase.DEFAULT))
        assertNull(WakeSpan.startMs("{\"text\" : \"hey meg\"}", WakePhrase.DEFAULT))
        assertNull(WakeSpan.startMs("", WakePhrase.DEFAULT))
    }
}
