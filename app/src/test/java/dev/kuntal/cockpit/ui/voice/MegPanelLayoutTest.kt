package dev.kuntal.cockpit.ui.voice

import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import dev.kuntal.cockpit.voice.core.ScreenRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Meg's panel floats over other apps, and where its card, close button and choice cards sit. */
class MegPanelLayoutTest {
    private val run = ScreenRun("YouTube Music", 3, 25, "Opening your library")
    private val listening = MegUi.Listening("agla gaana")
    private val speaking = MegUi.Speaking("agla gaana", "Next song")
    private val asking = MegUi.Asking("call rahul", "Which Rahul?", "Say first or second", listOf(Option("Rahul Mehta", "Mobile"), Option("Rahul S", "Work")))

    @Test fun onlyWhileCockpitIsBehindAndSheIsActive() {
        assertTrue(MegPanelRule.show(listening, cockpitInFront = false, run = null))
        assertFalse("Cockpit in front: MegLayer shows her, never two of her", MegPanelRule.show(listening, cockpitInFront = true, run = null))
        assertFalse("she is done", MegPanelRule.show(MegUi.Idle, cockpitInFront = false, run = null))
        assertTrue(MegPanelRule.show(MegUi.Working("agla gaana"), false, null))
        assertTrue(MegPanelRule.show(speaking, false, null))
    }

    @Test fun duringARunOnlyWhenSheListensOrAsks() {
        assertTrue("listening", MegPanelRule.show(listening, false, run))
        assertTrue("asking", MegPanelRule.show(asking, false, run))
        assertFalse("working: the run strip says it", MegPanelRule.show(MegUi.Working("x"), false, run))
        assertFalse("speaking: the run strip says it", MegPanelRule.show(speaking, false, run))
    }

    @Test fun theCardsStayWhileSheListensForTheAnswer() {
        assertEquals(2, MegPanelRule.options(asking).size)
        assertEquals(2, MegPanelRule.options(MegUi.Listening(answering = true, asked = "Which Rahul?", options = asking.options)).size)
        assertEquals(0, MegPanelRule.options(speaking).size)
    }

    @Test fun onTheHeadUnitACompactCardAtTheBottomClearOfTheRunStrip() {
        val l = MegPanelLayout(1280, 800, 0)
        assertEquals(dev.kuntal.cockpit.voice.core.Box(140, 656, 1140, 784), l.panel)
        assertTrue("below the run strip (top 16..104)", l.panel.top > ScreenRunLayout(1280, 800).pill.bottom)
        assertTrue("close inside the card", l.close.left >= l.panel.left && l.close.right <= l.panel.right && l.close.top >= l.panel.top)
        assertEquals("close is 56 px to touch", 56, l.close.right - l.close.left)
        assertTrue(l.cards.isEmpty())
    }

    @Test fun choicesGrowTheCardUpwardAndSplitItsWidth() {
        val l = MegPanelLayout(1280, 800, 2)
        val base = MegPanelLayout(1280, 800, 0)
        assertEquals("the same bottom edge", base.panel.bottom, l.panel.bottom)
        assertTrue("taller", l.panel.top < base.panel.top)
        assertEquals(2, l.cards.size)
        val (a, b) = l.cards
        assertEquals("equal widths", a.right - a.left, b.right - b.left)
        assertTrue("side by side, inside the card", a.right < b.left && a.left > l.panel.left && b.right < l.panel.right)
        assertTrue("clear of the close button", a.top > l.close.bottom)
        assertTrue("at least 56 px to touch", a.bottom - a.top >= 56)
    }

    @Test fun onTheS24ItScalesAndStaysOnScreen() {
        val l = MegPanelLayout(2340, 1080, 3)
        assertEquals("centred", 2340 - l.panel.right, l.panel.left)
        assertTrue(l.panel.bottom <= 1080 && l.panel.top > ScreenRunLayout(2340, 1080).pill.bottom)
        assertEquals(3, l.cards.size)
        assertTrue(l.cards.all { it.bottom - it.top >= 56 * l.scale - 1 })
    }
}
