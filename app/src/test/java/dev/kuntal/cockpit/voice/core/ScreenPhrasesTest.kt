package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The grammar of screen control ([ScreenPhrases]), on its own and through [LocalGrammar.parse]; and [ScreenAnswers], [ScreenCheck]. */
class ScreenPhrasesTest {
    @Test
    fun `in app colon task is a screen task in that app`() {
        val t = MegCommand.ScreenTask("reply to Rahul saying running late", "WhatsApp")
        assertEquals(t, ScreenPhrases.parse("in WhatsApp: reply to Rahul saying running late"))
        assertEquals(t, LocalGrammar.parse("in WhatsApp: reply to Rahul saying running late")?.command)
        assertEquals(MegCommand.ScreenTask("play tum hi ho", "YouTube Music"), ScreenPhrases.parse("In YouTube Music : play tum hi ho"))
    }

    @Test
    fun `on screen colon task has no app`() {
        val t = MegCommand.ScreenTask("play the next video", null)
        assertEquals(t, ScreenPhrases.parse("on screen: play the next video"))
        assertEquals(t, ScreenPhrases.parse("on the screen: play the next video"))
        assertEquals(t, LocalGrammar.parse("on screen: play the next video")?.command)
    }

    @Test
    fun `read the screen in its everyday forms`() {
        for (s in listOf("read the screen", "Read the screen.", "screen pe kya hai", "what's on the screen?", "Hey Meg, read the screen",
            "screen padho")) {
            assertEquals(s, MegCommand.ReadScreen, ScreenPhrases.parse(s))
            assertEquals(s, MegCommand.ReadScreen, LocalGrammar.parse(s)?.command)
        }
    }

    @Test
    fun `speech without the model's colon is never a screen task`() {
        for (s in listOf("in the evening play jazz", "in WhatsApp reply to Rahul", "on screen play the next video", "play jazz")) {
            assertFalse(s, ScreenPhrases.parse(s) is MegCommand.ScreenTask)
            assertFalse(s, LocalGrammar.parse(s)?.command is MegCommand.ScreenTask)
        }
        assertNotEquals(MegCommand.ReadScreen, ScreenPhrases.parse("read the news"))
    }

    @Test
    fun `stop answers are recognised, yes is not a stop`() {
        for (s in listOf("stop", "ruko", "bas", "Meg stop", "Meg, stop.", "bas karo", "stop it", "STOP", "रुको", "band karo")) {
            assertTrue(s, ScreenAnswers.stop(s))
            assertFalse(s, ScreenAnswers.yes(s))
        }
        for (s in listOf("yes", "haan bhej do", "no", "don't send", "send it", "stop sign ahead")) assertFalse(s, ScreenAnswers.stop(s))
    }

    @Test
    fun `yes answers, and any no wins`() {
        for (s in listOf("haan bhej do", "yes", "yes send it", "okay", "haan", "theek hai", "send", "bhejo", "हाँ")) assertTrue(s, ScreenAnswers.yes(s))
        for (s in listOf("no", "nahi", "no don't send", "mat bhejo", "haan nahi", "", "wait what", "cancel")) assertFalse(s, ScreenAnswers.yes(s))
    }

    /** "Do na" only softens it: the message was not sent and the whole run was lost. */
    @Test
    fun `a softening na after a yes is no no`() {
        val q = "Send 'running late' to Rahul?"
        for (s in listOf("haan bhej do na", "bhej do na", "kar do na", "haan na")) assertTrue(s, ScreenAnswers.yes(s, q))
        for (s in listOf("na", "na na", "mat bhejo na", "nahi na", "rehne do na")) {
            assertFalse(s, ScreenAnswers.yes(s, q))
            assertFalse("$s is a no, not a question", ScreenAnswers.unclear(s, q))
        }
    }

    @Test
    fun `questions and actions are told apart`() {
        for (g in listOf("how much time is left", "what does Rahul's message say", "kitna time bacha hai", "is bluetooth on?", "read the screen")) {
            assertTrue(g, ScreenCheck.isQuestion(g))
        }
        for (g in listOf("turn on bluetooth", "reply to Rahul saying running late", "play tum hi ho", "Rahul ko bolo running late")) {
            assertFalse(g, ScreenCheck.isQuestion(g))
        }
    }

    @Test
    fun `did says each act in the past tense, never a password field's text`() {
        val login = ScreenFixtures.look("login_password")
        val pw = login.items.single { it.hidden }.id
        assertEquals("tapped a password field", ScreenCheck.did(ScreenAct.Tap(pw), login))
        assertEquals("scrolled down", ScreenCheck.did(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), login))
        assertEquals("went back", ScreenCheck.did(ScreenAct.Back, login))
        assertEquals("opened WhatsApp", ScreenCheck.did(ScreenAct.Launch("com.whatsapp"), login) { "WhatsApp" })
        assertEquals("typed 'x' in Email or mobile number and pressed enter",
            ScreenCheck.did(ScreenAct.Type(login.field(), "x", submit = true), login))
    }

    @Test
    fun `the run's stop words do not swallow trip or song questions`() {
        val questions = listOf(
            "how much is left", "kitna bacha hai", "what's playing", "who sings this", "what's next", "how long is left in this song",
            "stop the music", "bas ek gaana aur", "ruko zara navigation band karo", "how far is it", "kitni der aur", "when do we reach",
            "how much time is left", "agla turn kab hai", "how long left", "kab pahunchenge", "what's my next turn",
        )
        for (q in questions) {
            org.junit.Assert.assertFalse(q, ScreenAnswers.stop(q))
            org.junit.Assert.assertFalse(q, ScreenPhrases.parse(q) is MegCommand.ScreenTask || ScreenPhrases.parse(q) == MegCommand.ReadScreen)
        }
        for (s in listOf("stop", "Meg stop", "ruko", "bas", "bas karo")) org.junit.Assert.assertTrue(s, ScreenAnswers.stop(s))
    }
}
