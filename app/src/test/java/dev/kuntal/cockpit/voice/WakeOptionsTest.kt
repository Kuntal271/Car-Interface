package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.WakeWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The table of wake phrases: what each one accepts, what it turns down, and what the grammar and the stored setting look like. */
class WakeOptionsTest {
    private fun opt(id: String) = WakePhrase.ALL.first { it.id == id }
    private val all = WakePhrase.ALL
    private fun json(text: String) = "{\n  \"text\" : \"$text\"\n}"

    @Test fun theDefaultGrammarIsTheOneHeyMegAlwaysHad() {
        // Pinned word for word: the grammar recogniser is built from this string, and "hey meg" must behave exactly as before.
        val old = listOf("hey", "hi", "okay", "ok", "hay", "he").flatMap { g -> listOf("meg", "mag", "megan", "meghan").map { "\"$g $it\"" } }
        assertEquals((old + "\"[unk]\"").joinToString(", ", "[", "]"), WakePhrase.GRAMMAR)
        assertEquals(WakePhrase.GRAMMAR, WakePhrase.grammar(WakePhrase.DEFAULT))
    }

    @Test fun idsAreUniqueAndHeyMegIsOnByDefault() {
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(opt("hey_meg").onByDefault)
        assertEquals(all.filter { it.onByDefault }.map { it.id }.toSet(), WakePhrase.DEFAULT_IDS)
        all.forEach { assertTrue(it.id, it.label.isNotBlank() && it.falseWakes.isNotBlank()) }
    }

    @Test fun noGrammarWordIsOneTheSmallModelLacks() {
        // Vosk drops an unknown word from a grammar with only a warning, so a phrase spelt with one would never be proposed.
        all.flatMap { it.grammar }.flatMap { it.split(" ") }.forEach { assertFalse(it, it in WakeWords.NOT_IN_VOCAB) }
        assertTrue("hey a i" in opt("hey_ai").grammar && "hey ai" in opt("hey_ai").grammar)
    }

    @Test fun aGrammarOfSeveralPhrasesHoldsEachOnceAndUnkLast() {
        val g = WakePhrase.grammar(all)
        val phrases = Regex("\"([^\"]+)\"").findAll(g).map { it.groupValues[1] }.toList()
        assertEquals(phrases.size, phrases.toSet().size)
        assertEquals("[unk]", phrases.last())
        all.flatMap { it.grammar }.forEach { assertTrue(it, it in phrases) }
    }

    @Test fun eachPhraseIsHeardWhenSaid() {
        mapOf(
            "hey_meg" to listOf("hey meg", "ok meghan play music", "hey make", "a meg"),
            "meg" to listOf("meg", "meg play some music", "mag open maps", "meg navigate home"),
            "hey_girl" to listOf("hey girl", "hi girl what's the time", "okay girl"),
            "girl" to listOf("girl", "girl play the next song", "girl call mom"),
            "hey_ai" to listOf("hey ai", "hey a i", "okay ai navigate home", "hi aye"),
        ).forEach { (id, said) -> said.forEach { assertEquals("$id: $it", id, WakePhrase.confirmedBy(it, listOf(opt(id)))?.id) } }
    }

    @Test fun aLoneNameCountsOnlyAtTheStartAndBeforeACommandOrTheEnd() {
        val meg = listOf(opt("meg")); val girl = listOf(opt("girl"))
        listOf("message mega meg", "i told meg", "meg is coming tomorrow", "meg ryan ki movie", "megan's birthday", "mega mart")
            .forEach { assertNull(it, WakePhrase.confirmedBy(it, meg)) }
        listOf("that girl on the scooter", "girl you won't believe it", "girls school", "my girl friend")
            .forEach { assertNull(it, WakePhrase.confirmedBy(it, girl)) }
    }

    @Test fun theGrammarPassProposesALoneNameOnlyAtTheStartOfAnUtterance() {
        val meg = listOf(opt("meg"))
        assertEquals("meg", WakePhrase.proposedBy(json("meg"), meg)?.id)
        assertEquals("meg", WakePhrase.proposedBy("{ \"partial\" : \"meg [unk]\" }", meg)?.id)
        assertNull(WakePhrase.proposedBy(json("[unk] meg"), meg))                 // speech before the name: talk about Meg
        assertNull(WakePhrase.proposedBy(json("[unk]"), meg))
        assertEquals("hey_meg", WakePhrase.proposedBy(json("[unk] hey meg"), WakePhrase.DEFAULT)?.id)
    }

    @Test fun onlyEnabledPhrasesWake() {
        assertNull(WakePhrase.confirmedBy("hey girl", WakePhrase.DEFAULT.filter { it.id != "hey_girl" }))
        assertNull(WakePhrase.proposedBy(json("hey girl"), listOf(opt("hey_meg"))))
        assertEquals("hey_girl", WakePhrase.proposedBy(json("hey girl"), listOf(opt("hey_meg"), opt("hey_girl")))?.id)
        assertEquals("hey_girl", WakePhrase.confirmedBy("hey girl", listOf(opt("hey_meg"), opt("hey_girl")))?.id)
    }

    @Test fun theOldEntryPointsStillMeanHeyMeg() {
        listOf("hey meg", "hey make", "hi mac open maps", "hey girl")
            .forEach { assertEquals(it, WakePhrase.heardLoosely(it), WakePhrase.confirmedBy(it, listOf(opt("hey_meg"))) != null) }
        assertFalse(WakePhrase.heardLoosely("hey girl"))
    }

    @Test fun onlyTheMeasuredPhraseWakesOnARepeat() {
        // Said twice, "Hey Meg" wakes her even when the free-form pass mishears it (measured on recorded clips). The others were not
        // measured that way, and a lone name in the grammar is proposed far more often, so a repeat alone must not wake her.
        assertTrue(opt("hey_meg").trustRepeat)
        all.filter { it.id != "hey_meg" }.forEach { assertFalse(it.id, it.trustRepeat) }
    }

    @Test fun theStoredChoiceRoundTripsAndNeverLeavesHerDeaf() {
        assertEquals(WakePhrase.DEFAULT_IDS, WakePhrase.parse(null))
        assertEquals(WakePhrase.DEFAULT_IDS, WakePhrase.parse(""))
        assertEquals(WakePhrase.DEFAULT_IDS, WakePhrase.parse("nonsense, ,💥"))
        assertEquals(setOf("hey_meg", "girl"), WakePhrase.parse("girl,hey_meg,unknown"))
        val every = all.map { it.id }.toSet()
        assertEquals(every, WakePhrase.parse(WakePhrase.text(every)))
        assertEquals("hey_meg,girl", WakePhrase.text(setOf("girl", "hey_meg", "junk")))
        assertEquals(listOf("hey_meg"), WakePhrase.options(setOf("hey_meg")).map { it.id })
        assertEquals(WakePhrase.DEFAULT, WakePhrase.options(emptySet()))
    }
}
