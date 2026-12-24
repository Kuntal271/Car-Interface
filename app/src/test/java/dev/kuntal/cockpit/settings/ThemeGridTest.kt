package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Settings > Display > Themes shows every theme, each name whole and inside the window, on the head unit and on the S24's phone layout with
 * large text (found by team home: a sideways row showed three of six looks, cut Daylight's name and hid OLED black, Graphite and
 * Aurora). A tap on the last one applies it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ThemeGridTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false, theme = ThemeId.Midnight) }
    }

    @After fun end() { m?.finish() }

    private fun everyThemeWhole(where: String) {
        val root = m!!.activity.window.decorView
        fun nodes() = textNodes(root)
        val names = ThemeChoices.all.map { it.name }
        repeat(TO_TOP) { swipe(root, up = false) }       // the page opens at the look in use
        assertTrue("needs the looks to be worth testing: $names", names.size >= 6)
        for (name in names) {
            var node = nodes().firstOrNull { it.first == name && whole(it.second, root) }?.second
            // more looks than fit are reached by a swipe up
            var swipes = 0
            while (node == null && swipes++ < MAX_SWIPES) { swipe(root); node = nodes().firstOrNull { it.first == name && whole(it.second, root) }?.second }
            assertTrue("$where: $name is not on the page", node != null)
            val b = node!!.boundsInRoot
            assertTrue("$where: $name lies outside the window ($b in ${root.width}x${root.height})",
                b.left >= 0 && b.top >= 0 && b.right <= root.width && b.bottom <= root.height && b.width > 0)
            assertFalse("$where: $name is cut off", cut(node))
        }
    }

    @Test fun everyThemeIsWholeOnTheHeadUnit() {
        ComposeMain.unstick()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "Themes", "noboot" to true)) }
        everyThemeWhole("head unit")
    }

    @Test fun everyThemeIsWholeOnThePhoneWithLargeText() {
        ComposeMain.unstick()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "Themes", "noboot" to true)) }
        m!!.configChange(MonkeyHarness.PHONE, LARGE_TEXT)
        m!!.idle(MonkeyHarness.SETTLE_MS)
        everyThemeWhole("phone, font x$LARGE_TEXT")
    }

    @Test fun theLastThemeIsReachableAndATapAppliesIt() {
        ComposeMain.unstick()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "Themes", "noboot" to true)) }
        val last = ThemeChoices.all.last()
        val root = m!!.activity.window.decorView
        repeat(MAX_SWIPES) { swipe(root) }
        val node = textNodes(root).last { it.first == last.name }.second
        val c = node.boundsInRoot.center
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals(last.id, SettingsStore.get(app).flow.value.theme)
    }

    private fun whole(n: androidx.compose.ui.semantics.SemanticsNode, root: android.view.View): Boolean {
        val b = n.boundsInRoot
        return b.height > 0 && b.width > 0 && b.bottom <= root.height && !cut(n) && b.top > root.height * GRID_TOP
    }

    /** One slow swipe over the pictures, in design px of the window it is in. */
    private fun swipe(root: android.view.View, up: Boolean = true) {
        val k = minOf(root.width / 1280f, root.height / 800f); val x = (root.width - 1280 * k) / 2; val y = (root.height - 800 * k) / 2
        val (from, to) = if (up) 640 to 420 else 420 to 640
        m!!.drag(x + 760 * k to y + from * k, x + 760 * k to y + to * k, SWIPE_STEPS, SWIPE_STEP_MS); m!!.idle(MonkeyHarness.SETTLE_MS)
    }

    private companion object {
        const val MAX_SWIPES = 20
        const val TO_TOP = 8
        const val GRID_TOP = .2f
        const val SWIPE_STEPS = 15
        const val SWIPE_STEP_MS = 40L
        const val LARGE_TEXT = 1.3f
    }
}
