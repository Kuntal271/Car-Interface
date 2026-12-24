package dev.kuntal.cockpit.voice.android

import android.os.SystemClock
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.ElevenAnswer
import dev.kuntal.cockpit.voice.core.ElevenCredit
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.VoiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which voice she speaks with: Settings > Meg > Voice, with the ElevenLabs key from the build ([ApiKeys]). Read from the stored
 * settings each time: Meg also runs from her service with no screen open, where nothing else would tell her the choice.
 * After a failure the cloud voice rests for a while, so not every reply waits for the same failure first.
 */
class MegVoiceChoice(
    private val settings: SettingsStore,
    private val key: () -> String? = { ApiKeys.get(ApiKey.ElevenLabs) },
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val voice: String get() = settings.flow.value.megVoice
    private val _status = MutableStateFlow(VoiceStatus(CloudVoices.DEFAULT, hasKey = false))
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val status: StateFlow<VoiceStatus> = _status
    @Volatile private var restUntil = Long.MIN_VALUE
    private var told = false                    // main thread: she has said why she sounds different, once until her voice is back

    /** The cloud voice to speak with: the key and voice id, or null for the phone's voice. Any thread. */
    fun cloudVoice(): Pair<String, String>? {
        val v = CloudVoices.of(voice) ?: return null
        val t = now()
        if (t < restUntil || ElevenCredit.resting(t, ElevenCredit.VOICE_REST_MS)) return null
        return key()?.let { it to v.id }
    }

    /**
     * Picks [v] and returns the line to say in it (in the phone's voice, saying why, when the build has no key). Tapping a voice, the
     * same one too, tries it at once, however lately it failed.
     */
    fun pick(v: String): String {
        if (voice != v) settings.update { it.copy(megVoice = v) }
        restUntil = Long.MIN_VALUE
        ElevenCredit.back()
        refresh()
        return if (CloudVoices.of(v) != null && cloudVoice() == null) CloudVoices.NEED_KEY else CloudVoices.SAMPLE
    }

    /** The status, worked out afresh. */
    fun refresh() {
        _status.value = VoiceStatus(voice, key() != null, _status.value.failure.takeIf { voice == _status.value.picked })
    }

    /** Main thread, after a reply the cloud voice was asked for: null when it spoke, else why not. */
    fun said(why: String?) {
        when {
            why == null -> { ElevenCredit.back(); told = false }
            why == ElevenAnswer.NO_CREDIT -> ElevenCredit.out(now())
            VoiceStatus.keyRefused(why) -> restUntil = now() + ElevenCredit.VOICE_REST_MS
            why.startsWith("http") -> Unit                     // a bad moment there: the next reply tries again
            // No network: every reply would wait out the connect timeout in silence first.
            else -> restUntil = now() + NETWORK_REST_MS
        }
        _status.value = VoiceStatus(voice, key() != null, why)
    }

    /** Main thread: why she sounds different, to be said once after the reply where it began; null when there is nothing to tell. */
    fun notice(lang: Lang): String? {
        val s = _status.value
        val line = s.failure?.takeIf { s.cloud && !told }?.let { VoiceStatus.notice(it, lang) } ?: return null
        told = true
        return line
    }

    private companion object { const val NETWORK_REST_MS = 60_000L }
}
