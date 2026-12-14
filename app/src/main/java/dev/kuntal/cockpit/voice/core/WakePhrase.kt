package dev.kuntal.cockpit.voice.core

/**
 * Decides whether a free-form transcript from the on-device recogniser contains the wake phrase. The small Indian-English model
 * writes "Meg" in a few ways; requiring a greeting word right before it keeps ordinary speech ("message", "mega", a song lyric with
 * "Meg" alone) from waking her. Tested against speech in docs/VOICE.md 3.2.
 */
object WakePhrase {
    private val GREETINGS = listOf("hey", "hi", "okay", "ok", "hay", "he")
    private val NAMES = listOf("meg", "mag", "megan", "meghan", "meggie", "meggy")
    /** The names the small model's vocabulary has: Vosk drops "meggie" and "meggy" from a grammar with a warning. */
    private val VOCAB_NAMES = listOf("meg", "mag", "megan", "meghan")
    /** Every name contains one of these: a result without them is skipped before the regex (the mic loop checks 5 results a second). */
    private val STEMS = listOf("meg", "mag")
    private val LOOSE_GREETINGS = GREETINGS + listOf("hai", "a", "hello", "high")
    private val LOOSE_NAMES = NAMES + listOf("make", "mac", "mack", "meck", "mig", "mug", "mega", "maggie", "mike", "mec", "mex")
    private val RX_LOOSE = Regex("\\b(${LOOSE_GREETINGS.joinToString("|")})\\s+(?:\\w+\\s+)?(${LOOSE_NAMES.joinToString("|")})\\b")
    private val RX = Regex("\\b(${GREETINGS.joinToString("|")})\\s+(${NAMES.joinToString("|")})\\b")

    /** Zero-width characters (ZWSP, ZWNJ, ZWJ, BOM) count as a space: written between "hey" and "meg" they stand for one. */
    private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\uFEFF]")

    fun heard(transcript: String): Boolean = RX.containsMatchIn(transcript.replace(ZERO_WIDTH, " ").lowercase())

    /**
     * The confirming pass, which is more forgiving: Indian-English "Hey Meg" often comes out of the free-form model as "hey make", "a
     * meg", "hi mac", sometimes with a word between. Only ever asked after the grammar pass proposed the phrase, so ordinary talk has
     * to fool both (measured: 1 of 282 non-wake sentences).
     */
    fun heardLoosely(transcript: String): Boolean =
        heard(transcript) || RX_LOOSE.containsMatchIn(transcript.replace(ZERO_WIDTH, " ").lowercase())

    /**
     * Whether a Vosk result or partial result (`{"partial" : "hey meg"}`, `{"text" : "[unk] hey meg"}`) holds the wake phrase. The JSON
     * is searched as it is: its keys never match, and skipping the parse keeps the 5 Hz loop cheap.
     */
    fun inResult(json: String): Boolean = STEMS.any { json.contains(it, ignoreCase = true) } && heard(json)

    /**
     * The Vosk grammar the wake word decodes against: every accepted phrase plus "[unk]", so other speech comes out as "[unk]" (not
     * forced into a wake phrase) and decoding a closed set costs far less CPU than free-form.
     */
    val GRAMMAR: String = (GREETINGS.flatMap { g -> VOCAB_NAMES.map { "\"$g $it\"" } } + "\"[unk]\"").joinToString(", ", "[", "]")
}
