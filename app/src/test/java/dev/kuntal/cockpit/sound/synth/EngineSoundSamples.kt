package dev.kuntal.cockpit.sound.synth

import dev.kuntal.cockpit.data.EngineStyle
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Listening samples: one WAV per style of [ScriptedDrive]. Opt-in, skipped by default:
 * `./gradlew :app:testDebugUnitTest --tests '*EngineSoundSamples*' -PengineWav=<absolute dir>`.
 */
class EngineSoundSamples {
    @Test fun render() {
        val dir = System.getProperty("engineWav").orEmpty()
        assumeTrue(dir.isNotEmpty())
        File(dir).mkdirs()
        for (style in EngineStyle.entries.filter { it != EngineStyle.Off }) {
            val synth = EngineSynth().also { it.style = style; it.volume = 100 }
            val pcm = ScriptedDrive.render(synth)
            val f = File(dir, "engine-${style.name.lowercase()}.wav")
            f.writeBytes(wav(pcm, synth.sampleRate))
            println("$f: ${synth.blowOffs} blow-offs, ${synth.pops} pops")
        }
    }

    private fun wav(pcm: ShortArray, rate: Int): ByteArray {
        val data = pcm.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data)
        for (s in pcm) b.putShort(s)
        return b.array()
    }
}
