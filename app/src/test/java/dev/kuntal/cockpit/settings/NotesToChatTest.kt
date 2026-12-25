package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.voice.android.aboutThis
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Memo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night round M14: only a note the question is about goes to her online chat; "tell me a joke" carries no locker code. */
class NotesToChatTest {
    private val facts = BrainFacts(
        time = "Thursday, 9 pm",
        memos = listOf(Memo(1, 1_000, "the locker code is 4512"), Memo(2, 2_000, "I parked on level 3"), Memo(3, 3_000, "Priya's birthday is in May")),
    )

    private fun sent(said: String) = MegHarness.messages(aboutThis(facts, said), emptyList(), said).joinToString("\n") { it.toString() }

    @Test fun aJokeCarriesNoNote() {
        val m = sent("tell me a joke")
        assertFalse(m, "4512" in m)
        assertFalse(m, "level 3" in m)
    }

    @Test fun aQuestionAboutTheLockerCarriesThatNoteOnly() {
        val m = sent("what should I do with the locker code")
        assertTrue(m, "4512" in m)
        assertFalse(m, "level 3" in m || "birthday" in m)
    }
}
