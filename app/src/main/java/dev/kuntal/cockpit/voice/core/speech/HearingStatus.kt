package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.ElevenCredit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What hears the driver now ([HearingNow]), for Settings and for what she says after a miss. One per process, as her ears are. */
object HearingStatus {
    private val refusal = MutableStateFlow(false)
    /**
     * ElevenLabs refused the build's key (used-up credits are [ElevenCredit]'s). Until the app starts again or the driver makes the choice
     * anew, nothing more is sent.
     */
    val refused: StateFlow<Boolean> = refusal

    private val state = MutableStateFlow(HearingNow.Online)
    val now: StateFlow<HearingNow> = state
    /** Goes up each time the phone takes over from the online recogniser: what is said about it once is said once per time. */
    @Volatile var standIns = 0
        private set

    /** Asks her ears how things are; set by them ([dev.kuntal.cockpit.voice.android.speech.BestEars]). Quick, and sends nothing. */
    @Volatile var probe: (() -> HearingNow)? = null

    /** Settings, while its page is open, and her ears at every listen: so the line is true now, not as of the last sentence. */
    fun look() { probe?.invoke()?.let(::set) }

    fun set(now: HearingNow) {
        if (now.standIn && !state.value.standIn) standIns++
        state.value = now
    }

    fun refuse() { refusal.value = true }
    fun chosenAnew() { refusal.value = false; ElevenCredit.back() }
}
