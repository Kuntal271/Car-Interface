package dev.kuntal.cockpit.voice.core

/**
 * How Meg's mark looks (docs/VOICE.md 3.7b): one of six looks, told apart at a glance by colour and by the direction things move, not
 * by detail. Light drawn in (towards her) means she is taking the driver's words; light pushed out means she is speaking; a turning
 * light means she is working; amber means the car needs attention.
 */
enum class MegLook {
    /** Not in a turn: a still mark (the status bar button, Settings). */
    Idle,
    /** The driver is speaking to her: the mark follows the mic level. */
    Listening,
    /** She asked a question and waits for the answer: as [Listening], with light gathering in towards her. */
    YourTurn,
    /** Working out the reply: a light turning round the ring. */
    Thinking,
    /** Speaking: the core is bright and rings move outward with her voice. */
    Speaking,
    /** Speaking up about the car: [Speaking] in amber, slower. */
    Alert;

    /** Whether the look moves on its own (the others are still, so they cost no frames). */
    val moves: Boolean get() = this != Idle

    /** Whether the mic is open in this look, so the mark follows the driver's voice. */
    val hears: Boolean get() = this == Listening || this == YourTurn

    companion object {
        /**
         * The look for what the layer shows. Asking is Speaking, not YourTurn: while she reads the question out the mic is still shut
         * (it opens once she has finished), so showing "your turn" then would invite an answer nobody hears.
         */
        fun of(ui: MegUi): MegLook = when (ui) {
            MegUi.Idle -> Idle
            is MegUi.Listening -> if (ui.answering) YourTurn else Listening
            is MegUi.Working -> Thinking
            is MegUi.Speaking -> if (ui.alert != null) Alert else Speaking
            is MegUi.Asking -> Speaking
        }
    }
}

/**
 * How loud the driver is, 0..1, for the mark to follow while the mic is open. The recogniser reports its input level about twenty times
 * a second ([mic]); the mark reads [value] once per frame while drawing, so a level change never recomposes anything. One per process,
 * like the mic: only one recogniser listens at a time.
 */
object MegLevel {
    @Volatile var value: Float = 0f
        private set

    /**
     * The recogniser's RMS in dB (about -2 in a quiet cabin to 10 for a raised voice) as 0..1. It rises at once and falls back over a
     * few reports, so the mark does not flicker between syllables.
     */
    fun mic(rmsDb: Float) {
        val n = if (rmsDb.isNaN()) 0f else ((rmsDb - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)
        val v = value
        value = if (n >= v) n else v + (n - v) * RELEASE
    }

    /** The mic closed: nothing is heard any more. */
    fun quiet() { value = 0f }

    private const val QUIET_DB = -2f
    private const val LOUD_DB = 10f
    private const val RELEASE = .35f            // the share of the way down per report: about 150 ms to half
}
