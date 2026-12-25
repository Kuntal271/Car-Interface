package dev.kuntal.cockpit.ui.screens

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.RouteProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Round 2 QA breaks for the split screen: the search and Meg, the typing lock, absurd trip values, and Google with our drive. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SplitScreenBreak2Test {
    /** One method for every case: see SplitScreenBreakTest (a second method would see a screen that no longer recomposes). */
    @Test fun breaks() {
        megsPlacesReplaceWhatTheDriverWasTyping()
        theTypingLockHoldsForTheKeyboardsOwnSearchKey()
        endOnThePausedNoteEndsOurDriveUnderGoogle()
        hugeTripValuesKeepEndReachable()
    }

    private fun SplitHost.type(text: String) {
        idle(300)
        // The panel asks for focus on its own; where the window has not got it yet (after other tests in this JVM), tap the field.
        if (activity.window.decorView.findFocus() == null) tap(FIELD_X, FIELD_Y)
        val v = requireNotNull(activity.window.decorView.findFocus()) { "nothing has focus" }
        val ic = requireNotNull(v.onCreateInputConnection(EditorInfo())) { "no input connection" }
        ic.commitText(text, 1)
        idle(300)
    }

    private fun SplitHost.keyboard(): InputConnection =
        requireNotNull(activity.window.decorView.findFocus()?.onCreateInputConnection(EditorInfo())) { "no input connection" }

    /**
     * The driver started typing, then asked Meg instead and she found several places: the open panel must show her places, not the
     * half-typed word's empty page.
     */
    private fun megsPlacesReplaceWhatTheDriverWasTyping() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        h.tap(WHERE_X, WHERE_Y)
        h.type("pizz")
        h.nav.search.value = PlaceSearch("toit", results = List(3) { SplitHost.TO.copy(name = "Toit $it") })
        h.idle(400)
        h.tap(ROW_X, FIRST_ROW_Y)
        assertEquals(listOf("go:Toit 0"), h.nav.calls.filter { it.startsWith("go:") })
        h.close()
    }

    /** The car pulls away while a word is typed: neither the Search button nor the keyboard's own search key may search. */
    private fun theTypingLockHoldsForTheKeyboardsOwnSearchKey() {
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR.copy(speedMps = 0f)
        h.tap(WHERE_X, WHERE_Y)
        h.type("toit")
        val open = h.keyboard()                                                // still on its way out when the lock comes
        h.drives(2.9)
        h.idle(300)
        h.tap(SEARCH_X, SEARCH_Y)
        assertEquals("the locked field took the focus", false, h.fieldFocused())
        open.performEditorAction(EditorInfo.IME_ACTION_SEARCH)
        h.idle(300)
        assertFalse(h.nav.calls.toString(), h.nav.calls.any { it.startsWith("find:") })
        h.drives(2.7)                                                          // a crawl: typing and searching are back
        h.idle(300)
        h.tap(SEARCH_X, SEARCH_Y)
        assertEquals(listOf("find:toit"), h.nav.calls.filter { it.startsWith("find:") })
        h.tapUntil(FIELD_X, FIELD_Y) { h.fieldFocused() == true }              // the driver's own tap: the keyboard's key works too
        h.keyboard().performEditorAction(EditorInfo.IME_ACTION_SEARCH)
        h.idle(300)
        assertEquals(listOf("find:toit", "find:toit"), h.nav.calls.filter { it.startsWith("find:") })
        h.close()
    }

    /** Google Maps guides while our drive is on: the note's End ends ours, and Google's own trip stays on the bar. */
    private fun endOnThePausedNoteEndsOurDriveUnderGoogle() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        h.fix.value = SplitHost.CAR
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        h.guide.value = NavGuide("Turn left onto 100 Feet Road", "250 m", "12 min")
        h.idle(500)
        // The note's End sits at the right end of a note as wide as its words: sweep along it.
        var x = 300
        while (x < 24 + 720 && "stop" !in h.nav.calls) { h.tap(x, NOTE_Y); x += 24 }
        assertEquals(NavState.Idle, h.nav.state.value)
        assertEquals("no Maps opened on the way", 0, h.opened)
        h.tap(END_X, END_Y)                                                       // the bar's button is Google's "Maps" now
        assertEquals(1, h.opened)
        h.close()
    }

    /** A route service answering a nonsense duration: the trip bar's End must still be on screen and work. */
    private fun hugeTripValuesKeepEndReachable() {
        val h = SplitHost(media = MockMediaSource())
        val r = SplitHost.route()
        h.fix.value = SplitHost.CAR
        val p = requireNotNull(RouteProgress.of(r, SplitHost.CAR.at))
        for (alien in listOf(p.copy(leftS = 1e300, leftM = 1e300), p.copy(leftS = Double.NaN, leftM = Double.NaN), p.copy(leftS = -5.0, leftM = -5.0))) {
            h.nav.state.value = NavState.Guiding(r, alien)
            h.idle(500)
            h.tapUntil(END_X, END_Y) { h.nav.state.value == NavState.Idle }
            assertEquals("End with $alien", NavState.Idle, h.nav.state.value)
        }
        h.close()
    }

    private companion object {
        const val FIELD_X = 24 + 16 + 20 + 120
        const val FIELD_Y = 80 + 16 + 20 + 32
        const val WHERE_X = 24 + 16 + 260 + 12 + 110
        const val WHERE_Y = 80 + 16 + 32
        const val SEARCH_X = 24 + 16 + 20 + 580 - 4 - 56                          // the panel's Search button, right end of the field
        const val SEARCH_Y = 80 + 16 + 20 + 32
        const val ROW_X = 24 + 16 + 200
        const val FIRST_ROW_Y = 80 + 16 + 236 + 36
        const val NOTE_Y = 80 + 16 + 128 + 8 + 28
        const val END_X = 24 + 16 + 480 - 4 - 56
        const val END_Y = 80 + 592 + 28
    }
}
