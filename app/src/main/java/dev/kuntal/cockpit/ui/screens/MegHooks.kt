package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.MemoStore
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.StateFlow

/** What Settings > Meg needs from Meg herself: her notes, the "Hey Meg" listener, and her cloud voice. */
class MegHooks(
    val notes: MemoStore?,
    val wake: StateFlow<WakeCheck>?,
    val retryWake: () -> Unit,
    val voice: VoicePick? = null,
)

/** Her cloud voice: picking one (says a line in it), with a way to read the clipboard for the ElevenLabs key the first time. */
fun interface VoicePick {
    fun pick(voice: String, clipboard: () -> String?)
}
