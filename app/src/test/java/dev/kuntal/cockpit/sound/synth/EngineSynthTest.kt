package dev.kuntal.cockpit.sound.synth

import dev.kuntal.cockpit.data.EngineStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

class EngineSynthTest {
    private val sr = EngineSynth.SAMPLE_RATE
    private val styles = EngineStyle.entries.filter { it != EngineStyle.Off }

    private fun synth(style: EngineStyle, seed: Int = 7) = EngineSynth(seed = seed).also { it.style = style; it.volume = 100 }

    /** Holds [input] (re-sent at 10 Hz, as the adapter would) for [seconds]. */
    private fun EngineSynth.hold(input: EngineInput?, seconds: Double): ShortArray {
        val per = sampleRate / 10
        val n = (seconds * 10).toInt()
        val out = ShortArray(per * n)
        for (b in 0 until n) { update(input); render(out, b * per, per) }
        return out
    }

    private fun ShortArray.maxJump(from: Int = 0): Int = (maxOf(from, 1) until size).maxOf { abs(this[it] - this[it - 1]) }

    private fun ShortArray.peak(): Int = maxOf { abs(it.toInt()) }

    /** The strongest autocorrelation lag in [minLag]..[maxLag], as a frequency. */
    private fun dominantHz(x: ShortArray, minLag: Int, maxLag: Int): Double {
        val mean = x.average()
        val d = DoubleArray(x.size) { x[it] - mean }
        var best = minLag; var bestR = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var r = 0.0
            for (i in 0 until d.size - maxLag) r += d[i] * d[i + lag]
            if (r > bestR) { bestR = r; best = lag }
        }
        return sr.toDouble() / best
    }

    /** Power at [hz] (Goertzel). */
    private fun power(x: ShortArray, hz: Double): Double {
        val w = 2 * PI * hz / sr; val c = 2 * cos(w)
        var s1 = 0.0; var s2 = 0.0
        for (v in x) { val s0 = v / 32768.0 + c * s1 - s2; s2 = s1; s1 = s0 }
        return (s1 * s1 + s2 * s2 - c * s1 * s2) / x.size
    }

    @Test fun pitchFollowsRpmAtTheFiringFrequency() {
        for (style in styles) {
            val cyl = StyleSpec.of(style)!!.cylinders
            for (rpm in listOf(1800.0, 3000.0, 5400.0)) {
                val s = synth(style)
                val out = s.hold(EngineInput(rpm, 20.0, 30.0, 0.0, 50.0), 1.2).copyOfRange(sr / 2, sr)
                val expected = rpm / 60 * cyl / 2
                val period = sr / expected
                val got = dominantHz(out, (period * 0.6).toInt(), (period * 1.6).toInt())
                assertEquals("$style at $rpm rpm", expected, got, expected * 0.04)
                assertEquals(expected, s.firingHz.toDouble(), expected * 0.01)
            }
        }
    }

    @Test fun silentWhenOffOrTheEngineIsOff() {
        val off = synth(EngineStyle.Off).hold(EngineInput(3000.0, 50.0, 50.0, 80.0, 60.0), 1.0)
        assertTrue(off.all { it.toInt() == 0 })
        for (style in styles) {
            for (dead in listOf(null, EngineInput(null), EngineInput(0.0), EngineInput(-800.0), EngineInput(Double.NaN), EngineInput(120.0))) {
                val s = synth(style)
                assertTrue("$style $dead", s.hold(dead, 0.5).all { it.toInt() == 0 })
                assertTrue(s.silent)
            }
        }
    }

    @Test fun fadesOutWhenDataStopsAndWhenTurnedOff() {
        for (style in styles) {
            val s = synth(style)
            s.hold(EngineInput(2500.0, 30.0, 30.0), 1.0)
            assertTrue(!s.silent)
            val tail = s.hold(null, 1.0)
            assertTrue("fades, not cut", tail.copyOfRange(0, sr / 10).peak() > 0)
            assertTrue(tail.copyOfRange(sr * 7 / 10, tail.size).all { it.toInt() == 0 })
            assertTrue(s.silent)

            val t = synth(style)
            t.hold(EngineInput(2500.0, 30.0, 30.0), 1.0)
            t.style = EngineStyle.Off
            val after = t.hold(EngineInput(2500.0, 30.0, 30.0), 1.0)
            assertTrue(after.copyOfRange(sr * 7 / 10, after.size).all { it.toInt() == 0 })
            assertTrue(t.silent)
        }
    }

    @Test fun fadesInWithoutAClick() {
        for (style in styles) {
            val out = synth(style).hold(EngineInput(3000.0, 60.0, 60.0, 50.0), 0.5)
            assertTrue("$style starts at ${out.copyOfRange(0, 48).peak()}", out.copyOfRange(0, 48).peak() < 400)
        }
    }

    @Test fun anRpmStepGlidesInsteadOfClicking() {
        for (style in styles) {
            val steady = synth(style, seed = 3).also { it.hold(EngineInput(5000.0, 30.0, 40.0, 0.0), 1.0) }.hold(EngineInput(5000.0, 30.0, 40.0, 0.0), 1.0)
            val s = synth(style, seed = 3)
            s.hold(EngineInput(1500.0, 30.0, 40.0, 0.0), 1.0)
            val step = s.hold(EngineInput(5000.0, 30.0, 40.0, 0.0), 0.5)
            val jSteady = steady.maxJump(); val jStep = step.maxJump()
            assertTrue("$style step jump $jStep vs steady $jSteady", jStep <= jSteady * 1.3)
            assertTrue("$style jump $jStep", jStep < 0.25 * 32767)
            // the same for a big step down, and a style change while running fades through silence
            val down = s.hold(EngineInput(1200.0, 30.0, 40.0, 0.0), 0.5)
            assertTrue("$style down ${down.maxJump()}", down.maxJump() <= jSteady * 1.3)
        }
        val s = synth(EngineStyle.Sport4)
        s.hold(EngineInput(3000.0, 30.0, 40.0), 1.0)
        s.style = EngineStyle.V8
        val change = s.hold(EngineInput(3000.0, 30.0, 40.0), 2.0)
        assertTrue(change.any { it.toInt() == 0 } && change.copyOfRange(sr * 3 / 2, sr * 2).peak() > 0)
    }

    @Test fun hostileInputsStayFiniteAndBounded() {
        val bad = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0, -1e300, 1e300, 0.0, null, 4000.0, 9_999_999.0, Double.MIN_VALUE)
        val rnd = java.util.Random(11)
        fun pick() = bad[rnd.nextInt(bad.size)]
        for (style in styles) {
            val s = synth(style)
            val buf = ShortArray(480)
            repeat(2000) { i ->
                s.update(if (i % 37 == 0) null else EngineInput(pick(), pick(), pick(), pick(), pick()))
                if (i % 50 == 0) s.volume = listOf(-5, 0, 100, 1000, Int.MIN_VALUE)[i / 50 % 5]
                if (i % 333 == 0) s.style = styles[i / 333 % styles.size]
                s.render(buf)
                assertTrue(buf.all { it in -32767..32767 })
            }
            assertEquals(0, s.recoveries)
            assertTrue(s.firingHz.isFinite() && s.whistleHz.isFinite() && s.whistleLevel.isFinite())
        }
        // a full-load redline with full boost is loud, and still within range
        val loud = synth(EngineStyle.Rally).hold(EngineInput(9000.0, 100.0, 100.0, 250.0, 200.0), 2.0)
        assertTrue(loud.peak() in 10_000..32767)
    }

    @Test fun whistleOnlyOnPositiveBoost() {
        val vac = synth(EngineStyle.Rally)
        val outVac = vac.hold(EngineInput(4000.0, 100.0, 90.0, -40.0), 2.0).copyOfRange(sr * 3 / 2, sr * 2)
        assertEquals(0f, vac.whistleLevel)
        val zero = synth(EngineStyle.Rally).also { it.hold(EngineInput(4000.0, 100.0, 90.0, 0.0), 1.0) }
        assertEquals(0f, zero.whistleLevel)
        val boost = synth(EngineStyle.Rally)
        val outBoost = boost.hold(EngineInput(4000.0, 100.0, 90.0, 100.0), 2.0).copyOfRange(sr * 3 / 2, sr * 2)
        assertTrue(boost.whistleLevel > 0f)
        val hz = boost.whistleHz.toDouble()
        assertTrue("whistle pitch $hz", hz in 3000.0..9500.0)
        assertTrue("whistle ${power(outBoost, hz)} vs ${power(outVac, hz)}", power(outBoost, hz) > 10 * power(outVac, hz))
        // pitch rises with boost
        val half = synth(EngineStyle.Rally).also { it.hold(EngineInput(4000.0, 100.0, 90.0, 50.0), 2.0) }
        assertTrue(half.whistleHz < hz && half.whistleLevel < boost.whistleLevel)
        // a style without a turbo never whistles
        val v8 = synth(EngineStyle.V8).also { it.hold(EngineInput(4000.0, 100.0, 90.0, 100.0), 2.0) }
        assertEquals(0f, v8.whistleLevel)
    }

    @Test fun blowOffWhenTheThrottleShutsOnBoostOnly() {
        val s = synth(EngineStyle.Rally)
        s.hold(EngineInput(5500.0, 100.0, 95.0, 110.0), 2.0)
        s.hold(EngineInput(5000.0, 0.0, 10.0, 20.0), 0.5)
        assertEquals(1, s.blowOffs)
        val vac = synth(EngineStyle.Rally)
        vac.hold(EngineInput(3000.0, 100.0, 95.0, -20.0), 2.0)
        vac.hold(EngineInput(2800.0, 0.0, 10.0, -60.0), 0.5)
        assertEquals(0, vac.blowOffs)
        val gentle = synth(EngineStyle.Rally)
        gentle.hold(EngineInput(4000.0, 30.0, 50.0, 60.0), 2.0)
        gentle.hold(EngineInput(3900.0, 0.0, 10.0, 20.0), 0.5)
        assertEquals("only after a hard throttle", 0, gentle.blowOffs)
    }

    /** Lift at [rpm] after full throttle, revs falling at 1500 rpm/s if [falling], for 2 s; returns the pops fired. */
    private fun overrun(style: EngineStyle, rpm: Double, falling: Boolean, throttleAfter: Double = 0.0): Int {
        val s = synth(style)
        s.hold(EngineInput(rpm, 100.0, 95.0, 80.0, 90.0), 1.0)
        for (i in 0 until 20) {
            val r = if (falling) rpm - 150.0 * (i + 1) else rpm
            s.update(EngineInput(r, throttleAfter, 8.0, -40.0, if (falling) 90.0 - i else 90.0))
            s.render(ShortArray(sr / 10))
        }
        return s.pops
    }

    @Test fun popsOnlyOnOverrun() {
        for (style in styles) {
            assertTrue("$style pops on a high-rpm lift", overrun(style, 6000.0, falling = true) > 3)
            assertEquals("$style no pops while the revs hold", 0, overrun(style, 6000.0, falling = false))
            assertEquals("$style no pops at low rpm", 0, overrun(style, 2000.0, falling = true))
            assertEquals("$style no pops on part throttle", 0, overrun(style, 6000.0, falling = true, throttleAfter = 20.0))
        }
        val cruise = synth(EngineStyle.Rally)
        cruise.hold(EngineInput(5000.0, 100.0, 95.0, 100.0), 3.0)
        assertEquals(0, cruise.pops)
        // the crackle ends: a second or two, not for ever
        val s = synth(EngineStyle.Rally)
        s.hold(EngineInput(6500.0, 100.0, 95.0, 80.0), 1.0)
        s.hold(EngineInput(6400.0, 0.0, 8.0, -40.0, 80.0), 0.1)
        s.hold(EngineInput(6300.0, 0.0, 8.0, -40.0, 79.0), 0.1)
        s.hold(EngineInput(6300.0, 0.0, 8.0, -40.0, 79.0), 3.5)
        val after = s.pops
        s.hold(EngineInput(6300.0, 0.0, 8.0, -40.0, 79.0), 2.0)
        assertEquals(after, s.pops)
    }

    @Test fun theScriptedDriveHasItsEvents() {
        for (style in styles) {
            val s = synth(style)
            val out = ScriptedDrive.render(s)
            assertTrue(out.peak() > 5000)
            assertEquals(0, s.recoveries)
            val spec = StyleSpec.of(style)!!
            if (spec.blowOff > 0f) assertTrue("$style blow-offs ${s.blowOffs}", s.blowOffs >= 2)
            if (spec.pops > 0f) assertTrue("$style pops ${s.pops}", s.pops > 3)
        }
    }

    @Test fun cheapEnoughForAnOldHeadUnit() {
        val s = synth(EngineStyle.Rally)
        ScriptedDrive.render(s)                       // warm-up (JIT, tables)
        val best = (1..3).minOf {
            val t = System.nanoTime()
            ScriptedDrive.render(synth(EngineStyle.Rally, seed = it))
            (System.nanoTime() - t) / 1e6
        }
        val realMs = ScriptedDrive.SECONDS * 1000
        println("EngineSynth: ${"%.1f".format(best)} ms for ${realMs.toInt()} ms of audio (${"%.2f".format(100 * best / realMs)} % of real time)")
        assertTrue("took $best ms for $realMs ms of audio", best < realMs * 0.05)
    }
}
