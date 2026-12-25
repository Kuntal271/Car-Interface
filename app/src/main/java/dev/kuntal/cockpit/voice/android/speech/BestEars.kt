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
import dev.kuntal.cockpit.source.CockpitAudio
import dev.kuntal.cockpit.voice.android.BrainClient
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.SpeechInput
import dev.kuntal.cockpit.voice.core.CloudCredit
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import dev.kuntal.cockpit.voice.core.speech.SpeechHints

/**
 * Meg's ears: the cloud recogniser unless the driver chose the phone's (Settings > Wake phrases > Hearing), when it can work now ([state]), else the
 * phone's own. When the cloud fails in the middle of a listen, the phone's recogniser goes on with the same listen, and it is given
 * the next ones too for a while ([rest]), so a bad connection costs one sentence and not every sentence. After a refused key
 * nothing is sent any more ([HearingStatus]); with the credits used up, not for half an hour ([CloudCredit]). Main thread.
 */
class BestEars(
    private val phone: Ears,
    private val cloud: CloudEars,
    /** Who listens now, given whether the cloud is resting after a failure. */
    private val state: (resting: Boolean) -> HearingNow,
    private val internet: () -> Boolean = { true },
    private val now: () -> Long = SystemClock::elapsedRealtime,
    /** Her microphone is open (true) or closed: the music goes down for it. The phone's recogniser sees to its own. */
    private val micOpen: (Boolean) -> Unit = {},
    /** The app may use the microphone. */
    private val micAllowed: () -> Boolean = { true },
) : Ears {
    private var restUntil = Long.MIN_VALUE

    init { HearingStatus.probe = ::hearing }

    private fun hearing(): HearingNow {
        val h = state(now() < restUntil)
        return if (h == HearingNow.Online && CloudCredit.resting(now(), CloudCredit.EARS_REST_MS)) HearingNow.NoCredit else h
    }
    private val useCloud: Boolean get() = hearing() == HearingNow.Online

    override val available: Boolean get() = useCloud || phone.available

    override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
        stop()
        // Asked first, whoever would listen: a unit with no recogniser of its own only saw a microphone that would not open.
        if (!micAllowed()) { onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS); return }
        // The phone's recogniser writes Hindi in its own letters at times too. [lost]: the cloud gave up in this very listen, so a
        // silence now is not the driver's.
        val byPhone = { lost: Boolean ->
            HearingStatus.look()
            phone.listen(
                onPartial = { onPartial(HinglishScript.forMeg(it)) },
                onFinal = { onFinal(HinglishScript.forMeg(it)) },
                onError = { onError(if (lacksLanguage(it)) Ears.NO_LANGUAGE else if (lost && it in QUIET) Ears.LOST_WORDS else it) },
            )
        }
        HearingStatus.look()
        if (!useCloud) {
            MicBaton.drop()                                       // it opens the microphone itself
            byPhone(false)
            return
        }
        micOpen(true)
        cloud.listen(EarCalls(
            partial = onPartial,
            done = { micOpen(false); onFinal(it) },
            nothing = { micOpen(false); onError(SpeechRecognizer.ERROR_NO_MATCH) },
            missed = { why ->
                micOpen(false)
                rest(why)
                if (phone.available) byPhone(why != CloudMiss.NoMic) else onError(errorFor(why))
            },
        ))
    }

    override fun stop() { cloud.stop(); phone.stop(); micOpen(false) }

    /**
     * Android 12 and later say so. Before that, and from recognisers that do not, a recogniser that wants the network when there is
     * none is one that cannot do without it: it has no language on the phone.
     */
    private fun lacksLanguage(code: Int) = code in NO_LANGUAGE || (code in WANTS_NETWORK && !internet())

    private fun rest(why: CloudMiss) {
        restUntil = now() + when (why) {
            CloudMiss.KeyRefused -> { HearingStatus.refuse(); 0 }
            CloudMiss.NoCredit -> { CloudCredit.out(now()); 0 }           // and her voice is spared the try ([CloudCredit])
            CloudMiss.Network -> REST_NETWORK_MS
            CloudMiss.NoMic -> 0
        }
    }

    private fun errorFor(why: CloudMiss) = if (why == CloudMiss.NoMic) SpeechRecognizer.ERROR_AUDIO else SpeechRecognizer.ERROR_NETWORK

    companion object {
        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED and ERROR_LANGUAGE_UNAVAILABLE, which Android 11 does not name
        private val NO_LANGUAGE = setOf(12, 13)
        private val QUIET = setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        private val WANTS_NETWORK = setOf(SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
        const val REST_NETWORK_MS = 60_000L
        /** Set for every unit test (app/build.gradle.kts), never on a device: no test sends sound to the service. */
        const val NO_CLOUD = "cockpit.noCloudEars"

        /** The unit's own: the wake word's microphone when it hands one over ([MicBaton]), else a new one. */
        fun of(ctx: Context): Ears {
            val main = Handler(Looper.getMainLooper())
            val meter = SpeechMeter(ctx)
            val online = BrainClient.online(ctx)
            val cloud = CloudEars(
                scribe = CloudScribe(ApiKeys.get(ApiKey.OpenRouter).orEmpty()),
                handedOver = MicBaton::take,
                openMic = { RecordMic.open()?.let { OpenMic(it) } },
                post = { main.post(it) },
                hints = { SpeechHints.ALL },
                sent = meter::sent,
            )
            val allowed = { ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
            val music = { open: Boolean -> CockpitAudio.of(ctx).listen(open) }
            return BestEars(SpeechInput(ctx), cloud, internet = online, micOpen = music, micAllowed = allowed, state = { resting ->
                HearingNow.of(
                    chosen = SettingsStore.get(ctx).flow.value.hearing == Hearing.Best,
                    key = System.getProperty(NO_CLOUD) == null && ApiKeys.has(ApiKey.OpenRouter),
                    refused = HearingStatus.refused.value, internet = online(), left = meter.left(), resting = resting,
                )
            })
        }
    }
}
