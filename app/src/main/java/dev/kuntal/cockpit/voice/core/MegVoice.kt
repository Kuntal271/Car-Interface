package dev.kuntal.cockpit.voice.core

import java.util.Locale

/**
 * How Meg sounds saying a reply. The cloud voice (ElevenLabs Eleven v4 Turbo) acts it out from an audio tag written before the text
 * ("[concerned] Heads up, the engine is running hot."); the phone's own voice cannot, and ignores it.
 */
enum class Mood(val tag: String) {
    Warm("[warmly]"),
    Cheerful("[cheerfully]"),
    Concerned("[concerned]"),
    Sorry("[apologetic]"),
    Playful("[playfully]"),
    Calm("[gently]"),
    ;

    /** [text] with this mood's tag in front, as the cloud voice reads it. */
    fun tagged(text: String): String = "$tag $text"

    companion object {
        /**
         * The mood of a reply from its words, for replies whose kind the caller does not already know: an apology for something that
         * could not be done, concern for a warning about the car, cheer for something done, warmth for the rest (answers, questions).
         */
        fun of(says: String): Mood {
            val s = says.trim().lowercase(Locale.US)
            return when {
                SORRY_START.any { s.startsWith(it) } || SORRY_IN.any { it in s } -> Sorry
                CONCERN.any { it in s } -> Concerned
                CHEER_START.any { s.startsWith(it) } || s.endsWith("!") -> Cheerful
                else -> Warm
            }
        }

        private val SORRY_START = listOf("sorry", "i couldn't", "i can't", "couldn't", "i didn't", "i don't", "that didn't", "no ", "nothing")
        private val SORRY_IN = listOf("couldn't find", "could not", "didn't catch", "not allowed", "isn't installed", "no internet")
        private val CONCERN = listOf(
            "overdue", "running hot", "too hot", "fuel is low", "low fuel", "battery is", "fault code", "warning", "pull over",
            "check engine", "is due", "due in", "expired",
        )
        private val CHEER_START = listOf(
            "done", "sure", "okay", "ok,", "got it", "noted", "navigating", "playing", "calling", "opening", "message to", "great", "nice",
            "smooth", "here you go", "theek hai", "ho gaya",
        )
    }
}

/**
 * What Settings > Meg shows under Voice: the voice she really speaks with, which is not always the one picked. A cloud voice needs a
 * stored key, and any reply it cannot say (no network, a refused key, a slow answer) is said by the phone's voice instead.
 */
data class VoiceStatus(val picked: String, val hasKey: Boolean, val failure: String? = null) {
    val cloud: Boolean get() = CloudVoices.of(picked) != null
    val warn: Boolean get() = cloud && (!hasKey || failure != null)

    fun line(): String {
        val name = CloudVoices.of(picked)?.name
        return when {
            name == null -> "Speaking with the phone's own voice"
            failure != null && keyRefused(failure) -> "Phone voice for now: ${why(failure)}"
            !hasKey -> "Phone voice for now: copy your ElevenLabs key, then tap $name"
            failure != null -> "Last reply used the phone voice: ${why(failure)}"
            else -> "Speaking as $name (ElevenLabs)"
        }
    }

    companion object {
        /** A failure as CloudSpeech reports it ("http 401", "SocketTimeoutException"...), in words. */
        fun why(reason: String): String = when {
            reason == "http 401" || reason == "http 403" -> "ElevenLabs refused the key. Copy a new one and tap the voice again"
            reason == "http 402" || reason == "http 429" -> "ElevenLabs credits or rate limit used up"
            reason.startsWith("http") -> "ElevenLabs answered $reason"
            "Timeout" in reason -> "ElevenLabs was too slow to answer"
            "UnknownHost" in reason || "Connect" in reason -> "no internet"
            else -> reason
        }

        /** Whether the failure means the key itself is bad, so it is dropped (and the next tap reads the clipboard again). */
        fun keyRefused(reason: String): Boolean = reason == "http 401" || reason == "http 403"
    }
}

/** A cloud voice Meg can speak with: [key] as stored in Settings, the ElevenLabs voice [id]. */
data class CloudVoice(val key: String, val name: String, val id: String)

/**
 * The voices offered in Settings > Meg, the four best of a blind listening test (docs/VOICE.md 2.3a). The first, ElevenLabs' Saavi,
 * is the driver's pick and is shown as Meg.
 */
object CloudVoices {
    const val PHONE = "phone"
    const val MODEL = "eleven_v4_turbo"
    const val SAMPLE = "Hi, I'm Meg. This is how I'll sound in the car."
    const val NEED_KEY = "To hear me in this voice, copy your ElevenLabs key, then pick me again."

    val ALL = listOf(
        CloudVoice("saavi", "Meg", "H8bdWZHK2OgZwTN7ponr"),            // ElevenLabs' "Saavi", shown as Meg: her own voice
        CloudVoice("avani", "Avani", "WTnybLRChAQj0OBHYZg4"),
        CloudVoice("simran", "Simran", "1ea3IFhmSWgw8sJkSvfJ"),
        CloudVoice("monika", "Monika", "EaBs7G1VibMrNAuz2Na7"),
    )
    val DEFAULT = ALL[0].key

    /** The cloud voice for a Settings value; null for the phone's voice or an unknown value. */
    fun of(key: String): CloudVoice? = ALL.firstOrNull { it.key == key }

    /** An ElevenLabs API key as pasted: trimmed; null when it cannot be one (empty, spaces inside, too short). */
    fun cleanKey(pasted: String?): String? = pasted?.trim()?.takeIf { it.length >= MIN_KEY && it.none(Char::isWhitespace) }

    private const val MIN_KEY = 20
}

/** "What's your name?", "who are you?", "tumhara naam kya hai": she is Meg, whatever voice she speaks with. Input is already normalised. */
object IdentityPhrases {
    fun parse(s: String): MegCommand? = if (s in ASKS) MegCommand.Identity else null

    private val ASKS = setOf(
        "what s your name", "what is your name", "who are you", "what are you called", "what should i call you", "tell me your name",
        "your name", "introduce yourself", "tumhara naam kya hai", "aapka naam kya hai", "tera naam kya hai", "naam kya hai", "tum kaun ho",
        "aap kaun ho", "kaun ho tum", "kaun ho aap",
    )

    /** Her answer, in the turn's language (Hinglish in Latin script). */
    fun reply(lang: Lang): String =
        if (lang == Lang.En) "I'm Meg, your co-driver. Ask me for directions, music, calls, or anything about the car."
        else "Main Meg hoon, aapki co-driver. Raasta, gaana, call, ya gaadi ke baare mein kuch bhi poochiye."
}
