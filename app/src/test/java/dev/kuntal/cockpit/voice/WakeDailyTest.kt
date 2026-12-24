package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.WakeOption
import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Every wake phrase as a day in the car delivers it: the grammar pass's JSON as Vosk writes it (a leading "[unk]" for other speech,
 * partial and final results) and the free-form transcript the confirming pass reads (lower case, no punctuation, sound-alikes like
 * "hey make", hesitations, the name said twice), each phrase turned on and off through the stored setting (Settings `wakeByVoice`,
 * read with [WakePhrase.options]). A lone name must wake only as the first thing said; mid-sentence it is talk about someone.
 */
class WakeDailyTest {
    private val all: Set<String> = WakePhrase.ALL.map { it.id }.toSet()
    private fun on(vararg ids: String): List<WakeOption> = WakePhrase.options(ids.toSet())
    private fun json(text: String, key: String = "text") = "{\n  \"$key\" : \"$text\"\n}"

    /** What the mic loop would do: the grammar proposes from [grammar] (JSON words), the free-form pass confirms [heard]. */
    private fun wakes(grammar: String, heard: String, enabled: List<WakeOption>): String? {
        if (WakePhrase.proposedBy(json(grammar), enabled) == null) return null
        return WakePhrase.confirmedBy(heard, enabled)?.id
    }

    /** Per phrase: (grammar words, free-form words) as the recognisers deliver a real wake. */
    private val said = mapOf(
        "hey_meg" to listOf(
            "hey meg" to "hey meg", "[unk] hey meg" to "the hey meg play some music", "hey mag" to "hey make", "ok meghan" to "okay meghan",
            "hi meg" to "hi mac open maps", "hey meg" to "hey there make", "[unk] hey meg [unk]" to "so hey meg navigate home",
            "hey meg" to "um hey meg", "hey meg" to "hey hey meg",
        ),
        "meg" to listOf(
            "meg" to "meg", "meg [unk]" to "meg play some music", "mag" to "mag open maps", "meg" to "meg navigate home",
            "meg [unk]" to "meg gaana chalao", "meg" to "meghan please call mom",
        ),
        "hey_girl" to listOf("hey girl" to "hey girl", "[unk] hi girl" to "hi girl what's the time", "okay girl" to "okay girl play music"),
        "girl" to listOf("girl" to "girl", "girl [unk]" to "girl play the next song", "girl [unk]" to "girl call mom"),
        "hey_ai" to listOf("hey ai" to "hey ai", "hey a i" to "hey a i", "[unk] okay ai" to "okay ai navigate home", "hi ai" to "hi aye"),
    )

    @Test fun eachPhraseWakesWhenOnAndOnlyThen() {
        said.forEach { (id, lines) ->
            lines.forEach { (g, h) ->
                assertEquals("$id on: \"$g\" / \"$h\"", id, wakes(g, h, on(id)))
                assertNull("$id off (every other phrase on): \"$g\" / \"$h\"", wakes(g, h, on(*(all - id).toTypedArray())).takeIf { it == id })
                assertNull("every phrase off: \"$g\"", wakes(g, h, on()))
            }
        }
    }

    @Test fun withEveryPhraseOnTheRightOneIsNamed() {
        said.forEach { (id, lines) -> lines.forEach { (g, h) -> assertEquals("\"$h\"", true, wakes(g, h, WakePhrase.ALL) != null) } }
        assertEquals("hey_girl", WakePhrase.confirmedBy("hey girl", WakePhrase.ALL)?.id)
        assertEquals("hey_meg", WakePhrase.confirmedBy("hey meg play music", WakePhrase.ALL)?.id)
    }

    @Test fun aLoneNameMidSentenceIsTalkAboutSomeoneNotAWake() {
        val lone = on("meg", "girl")
        // The grammar writes other speech before the name as "[unk]": never proposed.
        listOf("[unk] meg", "[unk] girl", "[unk] meg [unk]", "[unk] [unk] girl [unk]").forEach { assertNull(it, WakePhrase.proposedBy(json(it), lone)) }
        listOf(
            "i told meg we'd be late", "call meg when we reach", "that girl on the scooter", "play music meg", "so meg is coming",
            "my girl friend is waiting", "arre meg gaana chalao", "the girl play the next song", "meghna is coming with us",
        ).forEach { assertNull(it, WakePhrase.confirmedBy(it, lone)) }
    }

    @Test fun aLoneNameSaidTwiceOrAfterAHesitationStillWakes() {
        // Not answered the first time, people say it again ("Meg... Meg, play music"); "um" before it is no talk about anyone.
        listOf("meg meg", "meg meg play music", "um meg play music", "uh meg", "hmm meg navigate home").forEach {
            assertEquals(it, "meg", WakePhrase.confirmedBy(it, on("meg"))?.id)
        }
        assertEquals("girl", WakePhrase.confirmedBy("girl girl call mom", on("girl"))?.id)
    }

    @Test fun aLoneNameBeforeAHinglishCommandWakes() {
        listOf("meg awaaz kam karo", "meg gaana bajao", "meg lagao kuch romantic", "meg ac chalao", "meg chalao gaana").forEach {
            assertEquals(it, "meg", WakePhrase.confirmedBy(it, on("meg"))?.id)
        }
    }

    @Test fun theGrammarPassReadsPartialsAndFinalsAlike() {
        listOf("partial", "text").forEach { key ->
            assertEquals("hey_meg", WakePhrase.proposedBy(json("[unk] hey meg", key), on("hey_meg"))?.id)
            assertEquals("meg", WakePhrase.proposedBy(json("meg [unk]", key), on("meg"))?.id)
            assertEquals("hey_ai", WakePhrase.proposedBy(json("hey a i", key), on("hey_ai"))?.id)
            assertNull(WakePhrase.proposedBy(json("", key), WakePhrase.ALL))
            assertNull(WakePhrase.proposedBy(json("[unk]", key), WakePhrase.ALL))
        }
        assertEquals("meg [unk]", WakeCheck.textOf(json("meg [unk]", "partial")))
    }

    @Test fun ordinaryTalkWakesNoPhraseThatIsOnByDefault() {
        val lines = javaClass.classLoader!!.getResource("meg/wake_nonwake.txt")!!.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.endsWith("#ambiguous") }
        assertEquals(emptyList<String>(), lines.filter { l -> WakePhrase.confirmedBy(l, listOf(WakePhrase.HEY_MEG)) != null && l !in KNOWN_HEY_MEG })
        // The lone names never wake on these lines, even with hesitations and repeats forgiven.
        assertEquals(emptyList<String>(), lines.filter { WakePhrase.confirmedBy(it, on("meg", "girl")) != null })
    }

    private companion object {
        /** "Hey Meg"'s measured sound-alike false wakes (WakeFalseWakeTest pins them): the price of "hey make" waking her. */
        val KNOWN_HEY_MEG = setOf("hey man make some space", "hey make sure you lock the car", "okay mega sale is on", "a mag light is in the glove box",
            "hi meghna kaisi ho", "hey megha where are you")
    }
}
