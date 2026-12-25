package dev.kuntal.cockpit.voice.core

/** What a refusal from OpenRouter means: a bad key, or an account that is out of credit or over the spending limit set for the key. */
object CloudAnswer {
    /** The reason for "there is no credit left to spend", beside "http NNN" and the names of network failures. */
    const val NO_CREDIT = "no credit"
    /** Enough of an answer's body to tell: the error is a few hundred characters. */
    const val BODY_CHARS = 2_000
    private const val PAYMENT_REQUIRED = 402
    private const val FORBIDDEN = 403

    fun reason(status: Int, body: String): String =
        if (status == PAYMENT_REQUIRED || (status == FORBIDDEN && "limit" in body.lowercase())) NO_CREDIT else "http $status"

    /** What she says when her chat is turned down for [NO_CREDIT]. */
    fun chatOut(lang: Lang): String = if (lang == Lang.En) {
        "My chat's OpenRouter credit is used up. Quick commands still work."
    } else {
        "Mere chat ka OpenRouter credit khatam ho gaya hai. Quick commands chal rahe hain."
    }
}

/**
 * Whether the OpenRouter account is out of credit. Her voice and her online hearing share it, so what one learns spares the other a
 * failed try. Both try again by themselves after a while, as credit comes back when the owner adds some. Her voice tries first,
 * because a failed try costs it half a second, and costs her hearing the words said meanwhile. One per process.
 */
object CloudCredit {
    const val VOICE_REST_MS = 600_000L
    const val EARS_REST_MS = 1_800_000L
    @Volatile private var outAt: Long? = null

    fun out(now: Long) { outAt = now }
    fun back() { outAt = null }
    fun resting(now: Long, restMs: Long): Boolean = outAt?.let { now - it < restMs } ?: false
}
