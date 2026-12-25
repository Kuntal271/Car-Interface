package dev.kuntal.cockpit.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.RecentSearches
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.data.TypingLock
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.SearchPane
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Night round M12: the music search (and the app search, with the same rule) is read-only above 10 km/h; unknown speed does not lock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypingLockTest {
    @After fun reset() { SpeedNow.read = { SpeedRead(null, SpeedSource.NONE) } }

    @Test fun sixtyLocksStandingUnknownAndTheSimulatorDoNot() {
        assertTrue(TypingLock.locked(SpeedRead(60.0, SpeedSource.GPS)))
        assertTrue(TypingLock.locked(SpeedRead(25.0, SpeedSource.CAR)))
        assertFalse(TypingLock.locked(SpeedRead(0.0, SpeedSource.GPS)))
        assertFalse(TypingLock.locked(SpeedRead(8.0, SpeedSource.GPS)))
        assertFalse("unknown: the phone demo and Lite without a fix", TypingLock.locked(SpeedRead(null, SpeedSource.NONE)))
        assertFalse("the simulator's made-up speed", TypingLock.locked(SpeedRead(80.0, SpeedSource.SIMULATED)))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

    @Test fun whileDrivingTheFieldSaysPullOverAndARecentSearchStillPlays() {
        SpeedNow.read = { SpeedRead(60.0, SpeedSource.GPS) }
        ComposeMain.unstick()
        val played = mutableListOf<String>()
        val history = RecentSearches().apply { add("arijit singh") }
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent { DesignCanvas { SearchPane(history) { played += it } } }
        idle()
        val text = screenText(a.window.decorView)
        assertTrue(text.toString(), TypingLock.SAY in text)
        val node = textNodes(a.window.decorView).first { it.first.equals("arijit singh", ignoreCase = true) }.second
        val c = node.boundsInRoot.center
        val t = android.os.SystemClock.uptimeMillis()
        for (act in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            android.view.MotionEvent.obtain(t, t + 50, act, c.x, c.y, 0).also { a.window.decorView.dispatchTouchEvent(it); it.recycle() }
            idle()
        }
        assertEquals(listOf("arijit singh"), played.map { it.lowercase() })
        SpeedNow.read = { SpeedRead(null, SpeedSource.NONE) }; SpeedNow.changed(); idle()
        assertTrue("unknown speed: unlocked", "Song, artist or playlist" in screenText(a.window.decorView))
    }
}
