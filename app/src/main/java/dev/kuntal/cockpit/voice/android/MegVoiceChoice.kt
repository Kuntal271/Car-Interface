package dev.kuntal.cockpit.voice.android

import android.os.Handler
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.VoiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which voice she speaks with: Settings > Meg > Voice, and the ElevenLabs key it needs (encrypted in [SecretBox]). Read from the
 * stored settings each time: Meg also runs from her service with no screen open, where nothing else would tell her the choice.
 */
class MegVoiceChoice(private val settings: SettingsStore, private val secrets: SecretBox, private val main: Handler) {
    @Volatile private var keyCache: String? = null
    @Volatile private var keyRead = false
    private val voice: String get() = settings.flow.value.megVoice
    private val _status = MutableStateFlow(VoiceStatus(CloudVoices.DEFAULT, hasKey = false))
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val status: StateFlow<VoiceStatus> = _status

    /** The cloud voice to speak with: the key and voice id, or null for the phone's voice. Any thread. */
    fun cloudVoice(): Pair<String, String>? {
        val v = CloudVoices.of(voice) ?: return null
        if (!keyRead) { keyCache = secrets.get(SecretBox.ELEVENLABS); keyRead = true }
        return keyCache?.let { it to v.id }
    }

    /**
     * Picks [v] and returns the line to say in it. An ElevenLabs voice needs the driver's key, taken from the clipboard the first
     * time (only then is [clipboard] read); with none there the line says, in the phone's voice, how to give it. [rejects] checks a
     * new key with ElevenLabs (blocking, off the main thread).
     */
    fun pick(v: String, clipboard: () -> String?, rejects: (String) -> Boolean): String {
        if (voice != v) settings.update { it.copy(megVoice = v) }
        val needsKey = CloudVoices.of(v) != null && cloudVoice() == null
        val says = if (needsKey && !saveKey(clipboard(), rejects)) CloudVoices.NEED_KEY else CloudVoices.SAMPLE
        refresh()
        return says
    }

    /** The status, worked out afresh (reads the stored key once). */
    fun refresh() {
        cloudVoice()
        _status.value = VoiceStatus(voice, keyCache != null, _status.value.failure.takeIf { voice == _status.value.picked })
    }

    /** After a reply the cloud voice was asked for. A refused key is dropped, so the next tap on a voice reads the clipboard again. */
    fun said(why: String?) {
        if (why != null && VoiceStatus.keyRefused(why)) dropKey(keyCache)
        _status.value = VoiceStatus(voice, keyCache != null, why)
    }

    private fun dropKey(k: String?) {
        if (k == null || keyCache != k) return
        secrets.remove(SecretBox.ELEVENLABS); keyCache = null
    }

    /** Keeps the key encrypted; one ElevenLabs turns down is dropped again, so the next pick reads the clipboard afresh. */
    private fun saveKey(pasted: String?, rejects: (String) -> Boolean): Boolean {
        val k = CloudVoices.cleanKey(pasted) ?: return false
        if (!secrets.put(SecretBox.ELEVENLABS, k)) return false
        keyCache = k; keyRead = true
        Thread({ if (rejects(k)) main.post { dropKey(k); said("http 401") } }, "meg-key-check").start()
        return true
    }
}
