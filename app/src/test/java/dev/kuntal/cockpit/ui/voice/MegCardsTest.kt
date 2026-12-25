package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.screens.Page
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.Reminder
import dev.kuntal.cockpit.voice.core.ReminderAsks
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/** Her answer cards are the words to say or to tell apart: whole on three cards too, in every look, and clear of her caption. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MegCardsTest {
    private var look by mutableStateOf(Themes.all.first().palette)
    private val ui = MutableStateFlow<MegUi>(MegUi.Idle)
    private val page = Page { DesignCanvas(look) { MegLayer(ui, onDismiss = {}) } }

    @After fun close() { page.close(); ShadowChoreographer.setPaused(false) }

    @Test fun threeCardsAreReadWhole() {
        val asked = listOf(
            listOf("Find a petrol pump", "Play old Hindi songs", "Check the car").map { Option(it, "") },
            listOf("Add a petrol pump on the way", "Play more like this", "Check the car").map { Option(it, "") },
            listOf("Indian Oil, Hosur Road Bommanahalli", "Indian Oil, Outer Ring Road Marathahalli", "Indian Oil, Old Madras Road").map { Option(it, "") },
            listOf("98450 11111", "98450 22222", "080 4123 5555").map { Option("Rahul Sharma", "Work mobile, $it") },
        )
        val short = mutableListOf<String>()
        for (t in Themes.all) for (options in asked) {
            look = t.palette
            ui.value = MegUi.Asking("what can you do", "Try: ${options.joinToString { it.title }}, or just ask me for anything else you need.", "Say one, or tap it", options)
            page.frames(3)
            val says = page.node((ui.value as MegUi.Asking).says).boundsInWindow.top
            for (words in options.flatMap { listOf(it.title, it.detail) }.filter { it.isNotEmpty() }) {
                if (page.cut(words)) short += "${t.name}: $words"
                assertTrue("${t.name}: \"$words\" runs into her caption", page.node(words).boundsInWindow.bottom + CARD_PAD < says)
            }
        }
        assertEquals("cut", emptyList<String>(), short)
    }

    /** She reads every reminder out, so her caption is four lines and more: the cards go up, and stay there when she listens. */
    @Test fun aTallCaptionLeavesTheCardsTheirLastLines() {
        val said = listOf(
            "buy milk and bread on the way home", "pick up the dry cleaning from phoenix mall", "call the plumber about the kitchen tap",
            "pay the society maintenance bill", "book the car service at the ford centre",
        )
        val open = said.mapIndexed { i, t -> Reminder(i + 1L, AT + i * HOUR, t, AT - HOUR) }
        val options = Question.PickReminder(open, "Asia/Kolkata").options
        val which = ReminderAsks(Lang.En).which(open, "Asia/Kolkata")
        for (t in Themes.all) {
            look = t.palette
            ui.value = MegUi.Idle
            page.frames(2)
            ui.value = MegUi.Asking("cancel the reminder", which, "Say one, or tap it", options)
            page.frames(3)
            val band = page.node("\u201Ccancel the reminder\u201D").boundsInWindow.top - BAND_PAD
            for (words in options.flatMap { listOf(it.title, it.detail) }) {
                assertTrue("${t.name}: \"$words\" is cut", !page.cut(words))
                assertTrue("${t.name}: \"$words\" is under her caption", page.node(words).boundsInWindow.bottom + CARD_PAD <= band)
            }
            val was = page.node(options[1].title).boundsInWindow.top
            ui.value = MegUi.Listening(answering = true, asked = "Which one?", options = options)
            page.frames(3)
            assertEquals("${t.name}: the cards stay under the finger", was, page.node(options[1].title).boundsInWindow.top)
        }
    }

    private companion object {
        const val CARD_PAD = 28
        const val BAND_PAD = 22
        const val AT = 1_790_000_000_000L
        const val HOUR = 3_600_000L
    }
}
