package dev.kuntal.cockpit.voice.core

/** What a refusal from ElevenLabs means. It answers "401" both for a bad key and for credits that are used up: the body tells which. */
object ElevenAnswer {
    /** The reason for "the account's credits are used up", beside "http NNN" and the names of network failures. */
    const val NO_CREDIT = "no credit"
    /** Enough of an answer's body to tell: the error is a few hundred characters. */
    const val BODY_CHARS = 2_000
    private const val PAYMENT_REQUIRED = 402

    fun reason(status: Int, body: String): String = if (status == PAYMENT_REQUIRED || "quota_exceeded" in body) NO_CREDIT else "http $status"
}

/**
 * Whether the ElevenLabs account is out of credits. Her voice and her online hearing share one account, so what one learns spares the
 * other a failed try. Both try again by themselves after a while: credits come back each month, or when the owner adds some. Her voice
 * tries first, because a failed try costs it half a second, and costs her hearing the words said meanwhile. One per process.
 */
object ElevenCredit {
    const val VOICE_REST_MS = 600_000L
    const val EARS_REST_MS = 1_800_000L
    @Volatile private var outAt: Long? = null

    fun out(now: Long) { outAt = now }
    fun back() { outAt = null }
    fun resting(now: Long, restMs: Long): Boolean = outAt?.let { now - it < restMs } ?: false
}
