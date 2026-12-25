package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night M10: a request in Hinglish is answered in Hinglish, on the labelled phrases of the test files. */
class ReplyLanguageTest {
    private val files = listOf("control-phrases", "control-phrases-fifth", "control-phrases-unseen", "control-phrases-unseen-2", "control-phrases-unseen-3",
        "control-phrases-unseen-4", "control-phrases-unseen-4b", "talk-not-for-her")
    private val rows = files.flatMap { f ->
        javaClass.getResourceAsStream("/voice/$f.tsv")!!.bufferedReader().readLines().map { it.split('\t') }.filter { it.size > 1 }
    }

    @Test fun `hinglish is heard as hinglish, and english stays english`() {
        val hinglish = rows.filter { it[1] == "hinglish" }.map { it[0] }
        val missed = hinglish.filter { LocalGrammar.detectLang(it) == Lang.En }
        assertTrue("${missed.size} of ${hinglish.size}: $missed", hinglish.size > 400 && missed.size * 100 <= hinglish.size * 5)
        val english = rows.filter { it[1] == "en" }.map { it[0] }.filter { LocalGrammar.detectLang(it) != Lang.En }
        assertTrue("$english", english.size <= 5)
    }

    @Test fun `the same request either way round gets the same language`() {
        listOf("20 minute baad yaad dilana", "brightness badhao", "wapas jao", "night mode laga do", "paune nau baje dawai yaad dila dena")
            .forEach { assertEquals(it, Lang.Hinglish, LocalGrammar.detectLang(it)) }
        listOf("play the main song", "do it", "are we there", "take me home").forEach { assertEquals(it, Lang.En, LocalGrammar.detectLang(it)) }
    }
}
