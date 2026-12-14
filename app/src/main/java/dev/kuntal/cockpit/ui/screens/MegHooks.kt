package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.MemoStore
import dev.kuntal.cockpit.voice.core.VoiceStatus
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.StateFlow

/** What Settings > Meg needs from Meg herself: her notes, the "Hey Meg" listener, and her cloud voice. */
class MegHooks(
    val notes: MemoStore?,
    val wake: StateFlow<WakeCheck>?,
    val retryWake: () -> Unit,
    val voice: KeyedPick<String>? = null,
    val chat: KeyedPick<Boolean>? = null,
    /** The voice she really speaks with ([VoiceStatus]), and a way to work it out afresh when the page opens. */
    val voiceStatus: StateFlow<VoiceStatus>? = null,
    val refreshVoice: () -> Unit = {},
)

/**
 * A choice that needs a key the first time (her ElevenLabs voice, her OpenRouter chat): [pick] with a way to read the clipboard,
 * which is read only when no key is stored yet. She says a line either way.
 */
fun interface KeyedPick<T> {
    fun pick(value: T, clipboard: () -> String?)
}
