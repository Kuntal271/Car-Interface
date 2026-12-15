package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.OfflineAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** QA A's open bug: fuel and range questions are the chat's, so offline they got "can't reach my chat" with the readings at hand. */
class OfflineAnswersTest {
    @Test fun carQuestionsAreAnsweredFromTheReadingsWhenTheChatIsOff() {
        listOf("how much fuel is left", "kitna petrol hai", "what's my range", "is the engine hot", "how much fuel do I have left").forEach {
            assertEquals(it, MegCommand.CarHealth, OfflineAnswers.carQuestion(it))
        }
        listOf("tell me a joke", "I'm bored", "what's the weather like").forEach { assertNull(it, OfflineAnswers.carQuestion(it)) }
    }
}
