package dev.kuntal.cockpit.voice.android.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.voice.android.BrainClient
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.SpeechInput
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import dev.kuntal.cockpit.voice.core.speech.SpeechHints

/**
 * Meg's ears: the cloud recogniser unless the driver chose the phone's (Settings > Wake phrases > Hearing), when it can work now ([cloudReady]), else the
 * phone's own. When the cloud fails in the middle of a listen, the phone's recogniser goes on with the same listen, and it is given
 * the next ones too for a while ([rest]), so a bad connection costs one sentence and not every sentence. After a refused key
 * nothing is sent any more ([HearingStatus]). Main thread.
 */
class BestEars(
    private val phone: Ears,
    private val cloud: CloudEars,
    private val cloudReady: () -> Boolean,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : Ears {
    private var restUntil = Long.MIN_VALUE

    private val useCloud: Boolean get() = now() >= restUntil && cloudReady() && !HearingStatus.refused.value

    override val available: Boolean get() = useCloud || phone.available

    override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
        stop()
        // The phone's recogniser writes Hindi in its own letters at times too.
        val byPhone = { phone.listen({ onPartial(HinglishScript.forMeg(it)) }, { onFinal(HinglishScript.forMeg(it)) }, onError) }
        if (!useCloud) {
            MicBaton.drop()                                       // it opens the microphone itself
            byPhone()
            return
        }
        cloud.listen(EarCalls(
            partial = onPartial,
            done = onFinal,
            nothing = { onError(SpeechRecognizer.ERROR_NO_MATCH) },
            missed = { why ->
                rest(why)
                if (phone.available) byPhone() else onError(errorFor(why))
            },
        ))
    }

    override fun stop() { cloud.stop(); phone.stop() }

    private fun rest(why: CloudMiss) {
        restUntil = now() + when (why) {
            CloudMiss.KeyRefused -> { HearingStatus.refuse(); 0 }
            CloudMiss.Network -> REST_NETWORK_MS
            CloudMiss.NoMic -> 0
        }
    }

    private fun errorFor(why: CloudMiss) = if (why == CloudMiss.NoMic) SpeechRecognizer.ERROR_AUDIO else SpeechRecognizer.ERROR_NETWORK

    companion object {
        const val REST_NETWORK_MS = 60_000L
        /** Set for every unit test (app/build.gradle.kts), never on a device: no test sends sound to the service. */
        const val NO_CLOUD = "cockpit.noCloudEars"

        /** The unit's own: the wake word's microphone when it hands one over ([MicBaton]), else a new one. */
        fun of(ctx: Context): Ears {
            val main = Handler(Looper.getMainLooper())
            val meter = SpeechMeter(ctx)
            val online = BrainClient.online(ctx)
            val cloud = CloudEars(
                scribe = ElevenScribe(ApiKeys.get(ApiKey.ElevenLabs).orEmpty()),
                handedOver = MicBaton::take,
                openMic = { RecordMic.open()?.let { OpenMic(it) } },
                post = { main.post(it) },
                hints = { SpeechHints.ALL },
                sent = meter::sent,
            )
            return BestEars(SpeechInput(ctx), cloud, cloudReady = {
                System.getProperty(NO_CLOUD) == null && SettingsStore.get(ctx).flow.value.hearing == Hearing.Best &&
                    ApiKeys.has(ApiKey.ElevenLabs) && online() && meter.left() &&
                    ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            })
        }
    }
}
