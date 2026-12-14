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
    /** Picks her voice or turns her chat on and off; she says a line either way. Keys come from the build (config/ApiKeys.kt). */
    val voice: ((String) -> Unit)? = null,
    val chat: ((Boolean) -> Unit)? = null,
    /** The voice she really speaks with ([VoiceStatus]), and a way to work it out afresh when the page opens. */
    val voiceStatus: StateFlow<VoiceStatus>? = null,
    val refreshVoice: () -> Unit = {},
)
