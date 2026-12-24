package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How often each wake phrase would wake Meg on talk not meant for her, measured on text: the confirming matcher the mic loop uses
 * ([WakePhrase.confirmedBy]) over test resources meg/wake_nonwake.txt (car talk chosen to hold "girl", "Meg"-like words and "AI") and
 * the requests in meg/bench.tsv. Text level means the recogniser heard the words exactly; real audio adds mishearings on top, so this
 * is the floor of a phrase's false wakes, and only a phrase within [BUDGET] may be on by default. The pinned counts keep
 * docs/VOICE.md 3.2 and each phrase's note honest: a matcher change that moves them must update both.
 */
class WakeFalseWakeTest {
    private fun lines(name: String) = javaClass.classLoader!!.getResource(name)!!.readText().lines()

    private val sentences: List<String> by lazy {
        val own = lines("meg/wake_nonwake.txt").map { it.substringBefore(" #").trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val bench = lines("meg/bench.tsv").drop(1).filter { it.isNotBlank() }.map { it.split("\t")[UTTERANCE].lowercase() }
        own + bench
    }

    private fun falseWakes(id: String): List<String> {
        val one = WakePhrase.ALL.filter { it.id == id }
        return sentences.filter { WakePhrase.confirmedBy(it, one) != null }
    }

    @Test fun eachPhrasesFalseWakesOnOrdinaryTalk() {
        val measured = WakePhrase.ALL.associate { it.id to falseWakes(it.id) }
        val table = measured.entries.joinToString("\n") { (id, hits) -> "$id: ${hits.size} of ${sentences.size}  $hits" }
        println("Wake phrases, false wakes on ${sentences.size} non-wake sentences (text level):\n$table")
        assertEquals(table, PINNED, measured.mapValues { it.value.size })
    }

    @Test fun everyPhraseBesideHeyMegIsWithinTheBudget() {
        // They are all behind one switch, on from the start. "Hey Meg" is the baseline, on since the first build and measured on recorded clips; its forgiving sound-alikes ("hey make",
        // "a mag", "okay mega") cost 5 of these deliberately hard sentences. Any other phrase is held to the budget.
        val allowed = (sentences.size * BUDGET).toInt()
        WakePhrase.ALL.filter { it != WakePhrase.HEY_MEG }
            .forEach { assertTrue("${it.id}: ${falseWakes(it.id)}", falseWakes(it.id).size <= allowed) }
    }

    @Test fun theSetIsBigEnoughForTheBudgetToMeanSomething() = assertTrue(sentences.size >= MIN_SENTENCES)

    private companion object {
        const val UTTERANCE = 3                   // bench.tsv: id, lang, category, utterance, ...
        const val BUDGET = 0.01                   // at most 1 % of non-wake sentences may wake a phrase that is on by default
        const val MIN_SENTENCES = 100
        val PINNED = mapOf("hey_meg" to 5, "meg" to 0, "hey_girl" to 1, "girl" to 1, "hey_ai" to 1)
    }
}
