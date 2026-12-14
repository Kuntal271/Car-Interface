package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.VoiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which voice she speaks with: Settings > Meg > Voice, with the ElevenLabs key from the build ([ApiKeys]). Read from the stored
 * settings each time: Meg also runs from her service with no screen open, where nothing else would tell her the choice.
 */
class MegVoiceChoice(private val settings: SettingsStore) {
    private val voice: String get() = settings.flow.value.megVoice
    private val _status = MutableStateFlow(VoiceStatus(CloudVoices.DEFAULT, hasKey = false))
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val status: StateFlow<VoiceStatus> = _status

    /** The cloud voice to speak with: the key and voice id, or null for the phone's voice. Any thread. */
    fun cloudVoice(): Pair<String, String>? {
        val v = CloudVoices.of(voice) ?: return null
        return ApiKeys.get(ApiKey.ElevenLabs)?.let { it to v.id }
    }

    /** Picks [v] and returns the line to say in it (in the phone's voice, saying why, when the build has no key). */
    fun pick(v: String): String {
        if (voice != v) settings.update { it.copy(megVoice = v) }
        refresh()
        return if (CloudVoices.of(v) != null && cloudVoice() == null) CloudVoices.NEED_KEY else CloudVoices.SAMPLE
    }

    /** The status, worked out afresh. */
    fun refresh() {
        _status.value = VoiceStatus(voice, ApiKeys.has(ApiKey.ElevenLabs), _status.value.failure.takeIf { voice == _status.value.picked })
    }

    /** After a reply the cloud voice was asked for: what Settings shows under Voice. */
    fun said(why: String?) {
        _status.value = VoiceStatus(voice, ApiKeys.has(ApiKey.ElevenLabs), why)
    }
}
