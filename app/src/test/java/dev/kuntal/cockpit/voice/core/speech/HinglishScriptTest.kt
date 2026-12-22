package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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

    @Test fun otherTextIsLeftAlone() {
        val s = "Navigate to Indiranagar, please."
        assertSame(s, latin(s))
        assertEquals("", latin(""))
        assertEquals("ம 🎵 x", latin("ம 🎵 x"))
    }

    /** Vowel signs with nothing in front, joiners, lone marks: nothing a recogniser should send, and nothing that may crash. */
    @Test fun brokenTextDoesNotCrash() {
        listOf("ा", "ं", "्", "़", "ः", "क़्", "\u200Dक\u200D", "।।", "ॐ", "ऱॠ", "ि ी ु").forEach { latin(it) }
        val rnd = java.util.Random(7)
        repeat(5_000) { latin(String(CharArray(rnd.nextInt(12)) { (0x0900 + rnd.nextInt(0x80)).toChar() })) }
    }
}
