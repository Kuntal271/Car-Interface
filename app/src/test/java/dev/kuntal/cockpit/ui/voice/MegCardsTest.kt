package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.screens.Page
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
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

    private companion object { const val CARD_PAD = 28 }
}
