package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** The streaming reply cut into sentences as it grows ([SentenceSplitter]): where it cuts, and that the cuts never depend on chunks. */
class SentenceSplitterTest {
    /** All sentences of [text] fed at once, then the tail from rest(). */
    private fun split(text: String): List<String> {
        val s = SentenceSplitter()
        return s.feed(text) + listOf(s.rest()).filter { it.isNotEmpty() }
    }

    private fun splitChunked(text: String, rnd: Random, max: Int = 5): List<String> {
        val s = SentenceSplitter()
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val n = rnd.nextInt(1, max + 1).coerceAtMost(text.length - i)
            out += s.feed(text.substring(i, i + n))
            i += n
        }
        return out + listOf(s.rest()).filter { it.isNotEmpty() }
    }

    @Test
    fun `question then answer across a newline`() {
        assertEquals(
            listOf("Why did the traffic light go to therapy?", "Too many stop-and-go issues."),
            split("Why did the traffic light go to therapy?  \nToo many stop-and-go issues."),
        )
    }

    @Test
    fun `no split inside a decimal number`() {
        val s = SentenceSplitter()
        val got = s.feed("It's 2.5 km away. Turn left.")
        // Fixed (QA's report): a point that is no end is passed over, and the real end after "away." is found while streaming.
        assertEquals(listOf("It's 2.5 km away."), got)
        assertEquals("Turn left.", s.rest())
    }

    @Test
    fun `a decimal after the first sentence is not cut either`() {
        assertEquals(listOf("Turn left.", "It's 2.5 km away."), split("Turn left. It's 2.5 km away."))
    }

    @Test
    fun `titles like Dr do not end a sentence`() {
        val got = split("Dr. Rao is here. Hi.")
        assertEquals(listOf("Dr. Rao is here.", "Hi."), got)
        assertEquals(listOf("Hi.", "Dr. Rao is here."), split("Hi. Dr. Rao is here."))
        assertEquals(listOf("Meet Mr. Sharma at the gate."), split("Meet Mr. Sharma at the gate."))
    }

    @Test
    fun `no split after p m before a lower-case word`() {
        assertEquals(listOf("Main 7 p.m. tomorrow aaungi."), split("Main 7 p.m. tomorrow aaungi."))
        assertEquals(listOf("Okay.", "Main 7 p.m. tomorrow aaungi."), split("Okay. Main 7 p.m. tomorrow aaungi."))
    }

    @Test
    fun `ellipsis then a lower-case word goes on`() {
        val got = split("Wait... what? Okay.")
        assertEquals(listOf("Wait... what?", "Okay."), got)
        assertEquals(listOf("Hmm.", "Wait... what?", "Okay."), split("Hmm. Wait... what? Okay."))
    }

    @Test
    fun `Hinglish exclamation and full stop`() {
        assertEquals(listOf("Arre yaar!", "Chalo, gaana lagati hoon."), split("Arre yaar! Chalo, gaana lagati hoon."))
    }

    @Test
    fun `Hindi danda ends a sentence`() {
        val s = SentenceSplitter()
        assertEquals(listOf("ठीक है।"), s.feed("ठीक है। चलो"))
        assertEquals("चलो", s.rest())
    }

    @Test
    fun `closing quotes stay with their sentence`() {
        assertEquals(listOf("He said \"Hi!\"", "Then he left."), split("He said \"Hi!\" Then he left."))
        assertEquals(listOf("She smiled (a lot.)", "Nice."), split("She smiled (a lot.) Nice."))
        assertEquals(listOf("“Chalo!”", "Let's go."), split("“Chalo!” Let's go."))
        // A lower-case word after ! or ? goes on with the sentence, so quoted speech keeps its "she said".
        assertEquals(listOf("\"Hi!\" she said."), split("\"Hi!\" she said."))
    }

    @Test
    fun `a blank line ends a paragraph without punctuation`() {
        assertEquals(listOf("Here's the plan", "Take the ring road"), split("Here's the plan\n\nTake the ring road"))
        assertEquals(listOf("[cheerfully]", "Hello there!", "How are you?"), split("[cheerfully]\n\nHello there! How are you?"))
        // a blank line before anything is not a sentence
        assertEquals(listOf("Hello."), split("\n\nHello."))
    }

    @Test
    fun `a sentence is emitted only once the next word has started`() {
        val s = SentenceSplitter()
        assertEquals(emptyList<String>(), s.feed("Hello."))
        assertEquals(emptyList<String>(), s.feed(" "))
        assertEquals(listOf("Hello."), s.feed("W"))
        assertEquals(emptyList<String>(), s.feed("orld"))
        assertEquals("World", s.rest())
    }

    @Test
    fun `Hello and a space alone emits nothing`() {
        val s = SentenceSplitter()
        assertEquals(emptyList<String>(), s.feed("Hello. "))
        assertEquals(listOf("Hello."), s.feed("W"))
    }

    @Test
    fun `rest returns the tail and empties the splitter`() {
        val s = SentenceSplitter()
        assertEquals(listOf("One."), s.feed("One. Two, three  "))
        assertEquals("Two, three", s.rest())
        assertEquals("", s.rest())
        assertEquals(emptyList<String>(), s.feed(""))
    }

    @Test
    fun `several sentences in one feed`() {
        val s = SentenceSplitter()
        assertEquals(listOf("A.", "B!", "C?"), s.feed("A. B! C? D"))
        assertEquals("D", s.rest())
    }

    private val replies = listOf(
        "[warmly] Why did the traffic light go to therapy? Too many stop-and-go issues.",
        "Why did the traffic light go to therapy?  \nToo many stop-and-go issues.",
        "It's 2.5 km away. Turn left.",
        "Turn left. It's 2.5 km away, then right.",
        "Dr. Rao is here. Hi.",
        "Main 7 p.m. tomorrow aaungi. Theek hai?",
        "Wait... what? Okay.",
        "Arre yaar! Chalo, gaana lagati hoon.",
        "ठीक है। चलो",
        "\"Hi!\" she said. Then she waved.",
        "Here's the plan\n\nTake the ring road. It's quicker.",
        "[cheerfully]\n\nHello there! How are you?",
        "Traffic is heavy on ORR. Maybe take Sarjapur Road? It saves 10 minutes.",
        "Haan bilkul! Kishore Kumar ka koi gaana? Ya phir kuch naya try karein? [asking]",
        "**Quick tip:** keep a safe distance. 😊 Rain makes roads slippery!",
        "Sure. The fuel is at 23%. That's about 180 km of range.",
        "Bas 5 min. aur. Phir pahunch jaoge.",
        "Hmm, tough one... Let me think. Okay, got it!",
        "Your next turn is in 300 m. After that, stay in the right lane.",
        "Kya baat hai! Aaj toh mausam bhi mast hai. Window khol do?",
        "I'm doing great, thanks for asking! How's the drive going?",
        "No worries. Take a deep breath. You've got this.",
        "Mr. and Mrs. Iyer called. They said they'd be late.",
        "The temperature outside is 31.5°C. Stay hydrated!",
        "[playfully] Coffee? Always. Chai? Even more!",
        "Sorry, I didn't catch that. Could you say it again?",
        "e.g. this one. And that one.",
        "Okay!!! Let's go?! Yes.",
        "A sentence with no end at all",
        "Line one\n\n\n\nLine two\n\nLine three.",
        "Arre!   Kitna   traffic hai.\tSabr rakho.  ",
    )

    @Test
    fun `token by token gives exactly the same sentences as all at once`() {
        val rnd = Random(2026)
        for (r in replies) {
            val whole = split(r)
            repeat(25) { assertEquals("chunked: $r", whole, splitChunked(r, rnd)) }
            assertEquals("char by char: $r", whole, splitChunked(r, rnd, 1))
        }
    }

    @Test
    fun `the sentences put back together are the reply`() {
        val space = Regex("\\s+")
        for (r in replies) assertEquals(r, r.replace(space, " ").trim(), split(r).joinToString(" ").replace(space, " "))
    }
}
