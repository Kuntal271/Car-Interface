package dev.kuntal.cockpit.settings

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.RecentSearches
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.data.TypingLock
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.AppsScreen
import dev.kuntal.cockpit.ui.screens.SearchPane
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun tap(a: ComponentActivity, words: String) {
        val c = textNodes(a.window.decorView).first { it.first.equals(words, ignoreCase = true) }.second.boundsInRoot.center
        val t = SystemClock.uptimeMillis()
        for (act in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            MotionEvent.obtain(t, t + 50, act, c.x, c.y, 0).also { a.window.decorView.dispatchTouchEvent(it); it.recycle() }
            idle()
        }
    }

    /** Tapped while locked, it would take the focus and keep it, and the keyboard would open by itself at the next slowing down. */
    @Test fun aTapOnTheLockedFieldRaisesNoKeyboardWhenTheCarSlowsDown() {
        fun at(kmh: Double) { SpeedNow.read = { SpeedRead(kmh, SpeedSource.GPS) }; SpeedNow.changed(); idle() }
        val apps = listOf(AppEntry("Maps", "com.example.maps", "Main"))
        val fields = listOf<Pair<String, @Composable () -> Unit>>(
            "Song, artist or playlist" to { SearchPane(RecentSearches()) {} },
            "Search apps" to { AppsScreen(apps, emptyList(), onLaunch = {}) },
        )
        for ((hint, screen) in fields) {
            at(60.0)
            ComposeMain.unstick()
            val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
            a.setContent { DesignCanvas { screen() } }
            idle()
            tap(a, TypingLock.SAY)
            assertNull("$hint: the locked field took the focus", a.window.decorView.findFocus())
            at(5.0)
            assertTrue(hint, hint in screenText(a.window.decorView))
            assertNull("$hint: the keyboard came up by itself", a.window.decorView.findFocus())
            tap(a, hint)
            assertNotNull("$hint: the driver's own tap types again", a.window.decorView.findFocus())
        }
    }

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
        tap(a, "arijit singh")
        assertEquals(listOf("arijit singh"), played.map { it.lowercase() })
        SpeedNow.read = { SpeedRead(null, SpeedSource.NONE) }; SpeedNow.changed(); idle()
        assertTrue("unknown speed: unlocked", "Song, artist or playlist" in screenText(a.window.decorView))
    }
}
