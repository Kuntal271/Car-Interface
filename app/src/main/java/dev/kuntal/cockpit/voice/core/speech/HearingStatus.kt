package dev.kuntal.cockpit.voice.core.speech

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether ElevenLabs refused the build's key (or its credit is used up) while "Best" was chosen. Until the app starts again or the
 * driver makes the choice anew, nothing more is sent, and Settings says so. One per process, as the key is.
 */
object HearingStatus {
    private val state = MutableStateFlow(false)
    val refused: StateFlow<Boolean> = state

    fun refuse() { state.value = true }
    fun chosenAnew() { state.value = false }
}
