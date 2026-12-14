package dev.kuntal.cockpit.sound.synth

/**
 * A scripted 12 s drive, read at 10 Hz as an OBD adapter would: idle, a full-throttle pull to 6200 rpm on boost, a gear change
 * (throttle shut, revs drop, blow-off), a second pull, a lift at 6000 rpm (blow-off and overrun pops) and back to idle.
 */
object ScriptedDrive {
    const val SECONDS = 12.0
    const val READ_HZ = 10

    private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t.coerceIn(0.0, 1.0)

    fun at(t: Double): EngineInput = when {
        t < 2.0 -> EngineInput(850.0, 0.0, 22.0, -62.0, 0.0)
        t < 2.3 -> EngineInput(lerp(850.0, 2000.0, (t - 2.0) / 0.3), 100.0, 90.0, lerp(-62.0, -10.0, (t - 2.0) / 0.3), 2.0)
        t < 6.0 -> {
            val f = (t - 2.3) / 3.7
            EngineInput(lerp(2000.0, 6200.0, f), 100.0, 98.0, lerp(-10.0, 125.0, (t - 2.3) / 1.4), lerp(5.0, 62.0, f))
        }
        t < 6.35 -> EngineInput(lerp(6200.0, 4300.0, (t - 6.0) / 0.3), 0.0, 12.0, lerp(110.0, 10.0, (t - 6.0) / 0.3), 62.0)
        t < 8.5 -> {
            val f = (t - 6.35) / 2.15
            EngineInput(lerp(4300.0, 6000.0, f), 100.0, 98.0, lerp(40.0, 125.0, (t - 6.35) / 0.8), lerp(62.0, 95.0, f))
        }
        t < 11.0 -> {
            val f = (t - 8.5) / 2.5
            EngineInput(lerp(6000.0, 1300.0, f), 0.0, 8.0, lerp(110.0, -65.0, (t - 8.5) / 0.6), lerp(95.0, 60.0, f))
        }
        else -> EngineInput(lerp(1300.0, 850.0, (t - 11.0) / 0.5), 0.0, 22.0, -62.0, 58.0)
    }

    /** Renders the whole drive at 10 readings a second. */
    fun render(synth: EngineSynth): ShortArray {
        val per = synth.sampleRate / READ_HZ
        val blocks = (SECONDS * READ_HZ).toInt()
        val all = ShortArray(per * blocks)
        for (b in 0 until blocks) {
            synth.update(at(b.toDouble() / READ_HZ))
            synth.render(all, b * per, per)
        }
        return all
    }
}
