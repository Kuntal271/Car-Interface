package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CarReplies
import dev.kuntal.cockpit.voice.core.CarTopic
import dev.kuntal.cockpit.voice.core.DriveReplies
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meg in Cockpit Lite: a question about the car gets a plain "I don't read the car" and what she can tell, never "connect the adapter". */
class LiteTalkTest {
    private fun says(text: String, lang: Lang): String {
        val cmd = LocalGrammar.parse(text)?.command ?: error("not understood: $text")
        return (Planner.plan(cmd, PlanContext(lang, carData = false)) as Outcome.Say).says
    }

    @Test fun carQuestionsAreAnsweredWithWhatSheCanDo() {
        for (q in listOf("how's the car", "how much fuel", "what's my range", "tyre pressure", "battery voltage", "is the engine hot", "any fault codes")) {
            val en = says(q, Lang.En)
            assertTrue("$q: $en", en.contains("doesn't read the car") && en.contains("trips"))
            val hi = says(q, Lang.Hinglish)
            assertTrue("$q: $hi", hi.contains("data nahi padhta"))
            assertFalse("$q: $en $hi", (en + hi).contains("adapter", ignoreCase = true) || (en + hi).contains("OBD"))
        }
    }

    @Test fun drivesAreScoredByThemselves() {
        for (lang in listOf(Lang.En, Lang.Hinglish)) {
            val none = DriveReplies(lang, carData = false).report(null)
            assertTrue(none, none.isNotBlank() && !none.contains("OBD") && !none.contains("adapter"))
        }
    }

    @Test fun theFullAppStillSaysWhichPartIsMissing() {
        assertTrue(CarReplies(Lang.En).health(null).contains("OBD adapter isn't connected"))
        for (t in CarTopic.entries) assertFalse(t.name, CarReplies(Lang.En).topic(t, null).contains("doesn't read the car"))
        assertTrue(DriveReplies(Lang.En).report(null).contains("OBD adapter"))
    }
}
