package dev.kuntal.cockpit.voice.core

/**
 * Decides whether a transcript from the on-device recogniser holds a wake phrase. [ALL] is the table of phrases the owner can turn
 * on (Settings, `megWakePhrases`); the Vosk grammar and both matchers are generated from it. "Hey Meg" is the original: the small
 * Indian-English model writes "Meg" in a few ways, and requiring a greeting right before it keeps ordinary speech ("message", "mega",
 * a song lyric with "Meg" alone) from waking her. Measured in docs/VOICE.md 3.2 and WakeFalseWakeTest.
 */
object WakePhrase {
    private val GREETINGS = listOf("hey", "hi", "okay", "ok", "hay", "he")
    private val SHORT_GREETINGS = listOf("hey", "hi", "okay", "ok", "hay")       // "he" before "girl" or "ai" is ordinary talk
    private val MEG = listOf("meg", "mag", "megan", "meghan", "meggie", "meggy")
    private val MEG_ALONE = listOf("meg", "mag", "megan", "meghan")

    val HEY_MEG = WakeOption(
        id = "hey_meg", label = "Hey Meg", greetings = GREETINGS, names = MEG,
        // Indian-English "Hey Meg" often comes out of the free-form model as "hey make", "a meg", "hi mac", sometimes with a word between.
        looseGreetings = GREETINGS + listOf("hai", "a", "hello", "high"),
        looseNames = MEG + listOf("make", "mac", "mack", "meck", "mig", "mug", "mega", "maggie", "mike", "mec", "mex"),
        oneWordBetween = true, trustRepeat = true, onByDefault = true,
        falseWakes = "6 of 282 recorded non-wake clips (acoustic); 1 of 140 sentences as text (\"hey make sure...\")",
    )

    /** Every phrase the owner can choose, in the order Settings lists them. */
    val ALL: List<WakeOption> = listOf(
        HEY_MEG,
        WakeOption(
            id = "meg", label = "Meg", greetings = emptyList(), names = MEG_ALONE,
            falseWakes = "0 of 140 sentences as text; the grammar proposes a lone name far more often, so real audio will be worse",
        ),
        WakeOption(
            id = "hey_girl", label = "Hey girl", greetings = SHORT_GREETINGS, names = listOf("girl"),
            looseGreetings = SHORT_GREETINGS + listOf("hello", "high"), looseNames = listOf("girl", "gal"),
            falseWakes = "1 of 140 sentences as text: it is also how people greet a friend",
        ),
        WakeOption(
            id = "girl", label = "Girl", greetings = emptyList(), names = listOf("girl"),
            falseWakes = "1 of 140 sentences as text (\"girl take your bag\")",
        ),
        WakeOption(
            id = "hey_ai", label = "Hey AI", greetings = SHORT_GREETINGS, names = listOf("ai", "a i"),
            looseNames = listOf("ai", "a i", "aye"),
            falseWakes = "1 of 140 sentences as text (\"hey ai is everywhere\"); the free-form model rarely writes \"ai\", so she may miss it",
        ),
    )

    val DEFAULT: List<WakeOption> = ALL.filter { it.onByDefault }
    val DEFAULT_IDS: Set<String> = DEFAULT.map { it.id }.toSet()

    /** The phrases for a stored choice, in table order; an empty or unknown choice is the default, so she is never left deaf. */
    fun options(ids: Set<String>): List<WakeOption> = ALL.filter { it.id in ids }.ifEmpty { DEFAULT }

    /** The stored form of a choice: known ids in table order, comma separated. */
    fun text(ids: Set<String>): String = ALL.filter { it.id in ids }.joinToString(",") { it.id }

    /** The stored form read back; anything unreadable (another version, a hand-edited file) is the default. */
    fun parse(stored: String?): Set<String> = options(stored.orEmpty().split(",").map { it.trim() }.toSet()).map { it.id }.toSet()

    /** Zero-width characters (ZWSP, ZWNJ, ZWJ, BOM) count as a space: written between "hey" and "meg" they stand for one. */
    private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\uFEFF]")

    private fun clean(transcript: String) = transcript.replace(ZERO_WIDTH, " ").lowercase().trim()

    /** "Hey Meg", strictly: a greeting right before the name. */
    fun heard(transcript: String): Boolean = HEY_MEG.heard(clean(transcript))

    /**
     * The confirming pass for "Hey Meg", which is more forgiving. Only ever asked after the grammar pass proposed the phrase, so
     * ordinary talk has to fool both (measured: 1 of 282 non-wake sentences).
     */
    fun heardLoosely(transcript: String): Boolean = HEY_MEG.heardLoosely(clean(transcript))

    /** Whether a Vosk result or partial result holds "Hey Meg"; see [proposedBy]. */
    fun inResult(json: String): Boolean = proposedBy(json, listOf(HEY_MEG)) != null

    /**
     * The enabled phrase a grammar result or partial result (`{"partial" : "hey meg"}`, `{"text" : "[unk] hey meg"}`) proposes, if any.
     * A greeting phrase is searched in the JSON as it is: its keys never match, and skipping the parse keeps the 5 Hz loop cheap. A
     * lone name needs the words alone, as it has to come first.
     */
    fun proposedBy(json: String, enabled: List<WakeOption>): WakeOption? {
        val raw = clean(json)
        val words by lazy { clean(WakeCheck.textOf(json)) }
        return enabled.firstOrNull { it.heard(if (it.alone) words else raw) }
    }

    /** The confirming pass: the first enabled phrase the free-form transcript holds, forgiving sound-alikes. */
    fun confirmedBy(transcript: String, enabled: List<WakeOption>): WakeOption? {
        val t = clean(transcript)
        return enabled.firstOrNull { it.heardLoosely(t) }
    }

    /**
     * The Vosk grammar the wake word decodes against: every phrase of the [enabled] ones, once, plus "[unk]", so other speech comes
     * out as "[unk]" (not forced into a wake phrase) and decoding a closed set costs far less CPU than free-form.
     */
    fun grammar(enabled: List<WakeOption>): String =
        (enabled.flatMap { it.grammar }.distinct().map { "\"$it\"" } + "\"[unk]\"").joinToString(", ", "[", "]")

    /** The grammar for "Hey Meg" alone, as it always was. */
    val GRAMMAR: String = grammar(listOf(HEY_MEG))
}
