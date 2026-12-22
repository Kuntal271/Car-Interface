package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The music window: canvas -> real pixels, the fallback table, and the setting that switches it. */
class AppWindowTest {

    @Test fun onTheDesignResolutionTheWindowIsExactlyTheContentArea() {
        assertEquals(PxRect(0, 56, 1168, 800), AppWindow.contentBounds(1280, 800))
    }

    @Test fun aLargerSixteenByTenDisplayScalesUniformly() {
        // 1920 x 1200 = 1.5x: status bar 84 px, dock from 1752
        assertEquals(PxRect(0, 84, 1752, 1200), AppWindow.contentBounds(1920, 1200))
        // 1024 x 640 = 0.8x
        assertEquals(PxRect(0, 45, 934, 640), AppWindow.contentBounds(1024, 640))
    }

    @Test fun aWiderDisplayLeavesTheLetterboxBarsOut() {
        // 1280 x 720 (16:9): scale 0.9, canvas 1152 wide, centred with 64 px bars left and right
        val r = AppWindow.contentBounds(1280, 720)!!
        assertEquals(PxRect(64, 50, 64 + 1051, 720), r)
        assertEquals(1051, r.width); assertEquals(670, r.height)
    }

    @Test fun aTallerDisplayLeavesTheTopAndBottomBarsOut() {
        // 1280 x 1024: scale 1, canvas 800 high, 112 px above and below
        assertEquals(PxRect(0, 112 + 56, 1168, 112 + 800), AppWindow.contentBounds(1280, 1024))
    }

    @Test fun aUselessDisplaySizeGivesNoBounds() {
        assertNull(AppWindow.contentBounds(0, 800))
        assertNull(AppWindow.contentBounds(1280, -1))
        assertNull(AppWindow.contentBounds(200, 120))        // the window would be a sliver
    }

    @Test fun theWindowIsUsedOnlyWhenWantedSupportedAndSized() {
        val b = PxRect(0, 56, 1168, 800)
        assertEquals(LaunchStyle.Window, AppWindow.style(enabled = true, freeformSupported = true, bounds = b))
        assertEquals(LaunchStyle.Fullscreen, AppWindow.style(enabled = false, freeformSupported = true, bounds = b))
        assertEquals(LaunchStyle.Fullscreen, AppWindow.style(enabled = true, freeformSupported = false, bounds = b))
        assertEquals(LaunchStyle.Fullscreen, AppWindow.style(enabled = true, freeformSupported = true, bounds = null))
        assertEquals(LaunchStyle.Fullscreen, AppWindow.style(enabled = false, freeformSupported = false, bounds = null))
    }

    @Test fun theShellFrameMatchesTheCanvas() {
        assertEquals(ShellFrame.W, ShellFrame.DOCK_X + ShellFrame.DOCK_W)
        assertEquals(1168, ShellFrame.DOCK_X)
        assertEquals(56, ShellFrame.STATUS_BAR_H)
    }

    @Test fun theWindowSettingIsOffUntilTheOwnerWantsItAndIsStored() {
        assertFalse(Settings().musicInWindow)
        assertTrue(Settings.fromMap(Settings(musicInWindow = true).toMap()).musicInWindow)
        assertFalse(Settings.fromMap(mapOf("videoWindow" to "maybe")).musicInWindow)      // garbage falls back to the default
    }

    /** Every install before had "musicWindow" stored as on, its old default: YouTube Music covered Cockpit and Meg on each song. */
    @Test fun theOldSettingStoredOnDoesNotBringThePopUpBack() {
        assertFalse(Settings.fromMap(mapOf("musicWindow" to "true")).musicInWindow)
        assertFalse("musicWindow" in Settings().toMap())
    }

    @Test fun splitPanesShareTheContentAreaSixtyFortyWithAGap() {
        val c = PxRect(0, 56, 1168, 800)
        val l = requireNotNull(AppWindow.pane(c, Pane.Left))
        val r = requireNotNull(AppWindow.pane(c, Pane.Right))
        assertEquals(PxRect(0, 56, 697, 800), l)
        assertEquals(PxRect(705, 56, 1168, 800), r)
        assertEquals(8, r.left - l.right)
        assertEquals(c, AppWindow.pane(c, Pane.Content))
        assertNull(AppWindow.pane(PxRect(0, 0, 400, 400), Pane.Right))        // under 200 px wide: no split
    }
}
