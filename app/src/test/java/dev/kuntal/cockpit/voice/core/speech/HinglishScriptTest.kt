package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.ScreenAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sentences as the cloud recogniser really wrote them, in two scripts at once, and the command they must become. */
class HinglishScriptTest {
    private fun latin(s: String) = HinglishScript.toLatin(s)
    private fun command(s: String) = LocalGrammar.parse(latin(s))?.command

    @Test fun aSentenceInTwoScriptsBecomesOne() {
        assertEquals("Volume thoda kam karo.", latin("Volume थोड़ा कम करो।"))
        assertEquals("Airport chalo aur arijit ke gaane bajao.", latin("Airport चलो और अरिजीत के गाने बजाओ।"))
        assertEquals("Next song lagao.", latin("Next song लगाओ।"))
    }

    @Test fun andTheGrammarUnderstandsIt() {
        assertEquals(MegCommand.Volume(step = -2), command("Volume थोड़ा कम करो।"))
        assertEquals(MegCommand.Volume(level = 15), command("Volume पंद्रह करो।"))
        assertEquals(MegCommand.Volume(level = 20), command("वॉल्यूम बीस करो।"))
        assertEquals(MegCommand.Call("rahul"), command("राहुल को call करो।"))
        assertEquals(MegCommand.Navigate("koramangala"), command("Koramangala चलो।"))
        assertEquals(MegCommand.Navigate("home"), command("घर ले चलो।"))
        assertEquals(MegCommand.Media(MediaOp.Next), command("गाना बदलो।"))
        assertEquals(MegCommand.Mute(true), command("आवाज़ बंद करो।"))
    }

    /** The two ways Unicode writes the same letter, and the two nasal marks, read the same. */
    @Test fun eitherSpellingOfALetterIsTheSameWord() {
        assertEquals("awaaz", latin("आवा\u095B"))
        assertEquals("awaaz", latin("आवा\u091C\u093C"))
        assertEquals("haan", latin("हाँ"))
        assertEquals("haan", latin("हां"))
    }

    @Test fun namesNotInTheListGoLetterByLetter() {
        assertEquals("sunita", latin("सुनीता"))
        assertEquals("rahul", latin("राहुल"))
        assertEquals("vikas", latin("विकास"))
        assertEquals("kumar sanu", latin("कुमार सानू"))
        assertEquals("ambani", latin("अंबानी"))
        assertEquals("12", latin("१२"))
    }

    /** Addresses above all: the map cannot find "phorth blok" (qa-voice v69). */
    @Test fun englishWordsInHindiLettersComeBackAsEnglish() {
        assertEquals("fourth block", latin("फोर्थ ब्लॉक"))
        assertEquals("koramangala fourth block", latin("कोरा मंगला फोर्थ ब्लॉक"))
        assertEquals("jayanagar third stage", latin("जयनगर थर्ड स्टेज"))
        assertEquals("outer ring road", latin("आउटर रिंग रोड"))
        assertEquals("daftar", latin("दफ्तर"))
        assertEquals("fatima ko phone karo", latin("फातिमा को फोन करो"))
        assertEquals("phir phool", latin("फिर फूल"))
    }

    /** A cloud recogniser writes the themes' names in Hindi letters inside a Hindi sentence (night M26). */
    @Test fun themeNamesInHindiLettersAreFound() {
        mapOf("नियॉन रेन थीम लगाओ" to "neon rain", "स्टारलाइट थीम लगाओ" to "starlite", "कोंकण थीम लगाओ" to "konkan", "उकियो थीम लगाओ" to "ukiyo")
            .forEach { (said, name) -> assertEquals(said, MegCommand.SetTheme(name), LocalGrammar.parse(HinglishScript.forMeg(said))?.command) }
    }

    /** "ऑफ" is both "off" and the "of" in a name; as "off" a song was an app to close (night M27). */
    @Test fun ofInASongsNameIsNotOff() {
        fun heard(t: String) = LocalGrammar.parse(HinglishScript.forMeg(t))?.command
        assertTrue(latin("लाइफ ऑफ पाई चलाओ"), " of " in latin("लाइफ ऑफ पाई चलाओ"))
        listOf("शेप ऑफ यू चलाओ", "शेप ऑफ़ यू बजाओ", "वॉइस ऑफ अरिजीत लगाओ").forEach { t ->
            val c = heard(t)
            assertTrue("$t: $c", c is MegCommand.PlayMusic && " of " in c.query)
        }
        assertEquals("bluetooth off karo", latin("ब्लूटूथ ऑफ करो"))
        assertEquals("wifi off kar do", latin("वाईफाई ऑफ कर दो"))
        assertEquals("shuffle off", latin("शफल ऑफ"))
        assertTrue(LocalGrammar.parse("shape off you chalao")?.command is MegCommand.PlayMusic)
        assertTrue(LocalGrammar.parse("turn off youtube")?.command is MegCommand.Close)
    }

    @Test fun otherTextIsLeftAlone() {
        val s = "Navigate to Indiranagar, please."
        assertSame(s, latin(s))
        assertEquals("", latin(""))
        assertEquals("ம 🎵 x", latin("ம 🎵 x"))
    }

    /** What the grammar already understood in Devanagari it understands in Latin letters too, as the same command. */
    @Test fun everyHindiPhraseOfTheVoiceTestersMeansTheSame() {
        val hindi = javaClass.getResource("/voice/control-phrases.tsv")!!.readText().lines().map { it.split('\t') }.filter { it.size >= 3 && it[1] == "hi" }
        val changed = hindi.map { it[0] }.filter { p ->
            val was = LocalGrammar.parse(p)?.command
            was != null && kind(was) != kind(LocalGrammar.parse(HinglishScript.forMeg(p))?.command)
        }
        assertEquals(changed.joinToString("\n") { "$it: ${LocalGrammar.parse(it)?.command} -> ${latin(it)}: ${LocalGrammar.parse(latin(it))?.command}" }, 0, changed.size)
    }

    /** A command without the spelling of a name in it, which rightly changes script. */
    private fun kind(c: MegCommand?): String = c.toString().filter { it.code < 0x80 }.replace(Regex("(name|query|text)=[^,)]*"), "$1")

    /** Vowel signs with nothing in front, joiners, lone marks: nothing a recogniser should send, and nothing that may crash. */
    @Test fun brokenTextDoesNotCrash() {
        listOf("ा", "ं", "्", "़", "ः", "क़्", "\u200Dक\u200D", "।।", "ॐ", "ऱॠ", "ि ी ु").forEach { latin(it) }
        val rnd = java.util.Random(7)
        repeat(5_000) { latin(String(CharArray(rnd.nextInt(12)) { (0x0900 + rnd.nextInt(0x80)).toChar() })) }
    }

    /** "बस" is "enough" by itself and the bus in a sentence: a run of screen control did not stop for it. */
    @Test fun basAloneIsEnoughAndNotTheBus() {
        for (s in listOf("बस", "बस।", "बस करो", "मेग, बस", "Hey Meg, बस करो।")) assertTrue(s, ScreenAnswers.stop(HinglishScript.forMeg(s)))
        assertEquals("bus stand le chalo", HinglishScript.forMeg("बस स्टैंड ले चलो"))
        listOf("बस ठीक है", "बस कहाँ मिलेगी").forEach { s -> assertTrue(s, LocalGrammar.parse(HinglishScript.forMeg(s))?.command !is MegCommand.Close) }
    }
}
