package dev.kuntal.cockpit.settings

import android.Manifest
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ReadyItem
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshMeg
import dev.kuntal.cockpit.testing.FreshViewModels
import dev.kuntal.cockpit.testing.answerNo
import dev.kuntal.cockpit.ui.shell.InstalledApps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/**
 * The owner's first start on the head unit and in the S24's window (backlog 20): Home's one quiet line "Microphone and location to set up" while the
 * microphone or location is missing, covering nothing, opening Ready to drive, gone once both are allowed; and on that page, in both
 * windows, every row that is not OK does its own thing when tapped. Pictures of both windows, day and night, go to app/build/setup-shots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SetupLineTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        InstalledApps::class.java.getDeclaredField("lastQuery").apply { isAccessible = true }.set(InstalledApps, emptyList<Any>())
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
    }

    @After fun end() { m?.finish() }

    private fun start(window: String, night: Boolean = false, theme: ThemeId = ThemeId.DEFAULT): MonkeyHarness {
        SettingsStore.get(app).update {
            Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true, theme = theme, nightLook = if (night) NightLook.Always else NightLook.Never)
        }
        app.getSharedPreferences("ready", 0).edit().clear().commit()      // each start is a first start: nothing asked before
        ComposeMain.unstick()
        FreshViewModels.reset()
        FreshMeg.reset()                  // an earlier test's Meg remembers its trips and asks "Heading to Office?" over Home
        return MonkeyHarness(0).also { h ->
            m = h; h.start("Home", mapOf("noboot" to true))
            // the start-up's own question was answered with a plain no, which Android would ask again (Robolectric has no rationale)
            app.getSharedPreferences("ready", 0).edit().clear().commit()
            h.configChange(window); h.idle(MonkeyHarness.SETTLE_MS)
        }
    }

    private val nodes get() = textNodes(m!!.activity.window.decorView)
    private val text get() = nodes.joinToString(" | ") { it.first }
    private fun setupNode() = nodes.firstOrNull { it.first.endsWith("to set up \u203A") }

    private fun tapNode(label: String, row: String? = null) {
        val all = nodes
        val y = row?.let { r -> (all.firstOrNull { it.first == r } ?: error("no row \"$r\": $text")).second.boundsInRoot.center.y }
        val node = all.filter { it.first == label }.minByOrNull { if (y == null) 0f else Math.abs(it.second.boundsInRoot.center.y - y - ROW_TO_BTN) }
            ?: error("no \"$label\": $text")
        val c = node.second.boundsInRoot.center
        ComposeMain.unstick()             // under a full run's load Compose's dispatcher can sleep between two starts, and the tap with it
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
    }

    /**
     * Why a tap did not change the screen, for the failure message (it still fails): the state of Compose's main dispatcher at that
     * moment (a dispatcher asleep from an earlier test runs no recomposition), and whether the screen changes once it is woken. If it
     * does, the tap reached the app and only the drawing was stuck; if not, the tap was lost or undone.
     */
    private fun whyNot(): String {
        val t = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher")
        val main = (t.getDeclaredField("Main\$delegate").apply { isAccessible = true }.get(null) as Lazy<*>).value as kotlin.coroutines.CoroutineContext
        val d = main[kotlin.coroutines.ContinuationInterceptor]!!
        fun f(n: String) = t.getDeclaredField(n).apply { isAccessible = true }.get(d)
        val before = "dispatcher: trampoline=${f("scheduledTrampolineDispatch")} frame=${f("scheduledFrameDispatch")} queued=${f("toRunTrampolined")}"
        // each step alone, in order: the first that opens the page names what was stuck
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); m!!.idle(MonkeyHarness.SETTLE_MS)
        val afterApply = "Microphone" in text
        ComposeMain.unstick(); m!!.idle(MonkeyHarness.SETTLE_MS)
        val afterWake = "Microphone" in text
        val verdict = when {
            afterApply -> "open after Snapshot.sendApplyNotifications(): the tap reached the app, its state write was never announced"
            afterWake -> "open after waking the dispatcher: the tap reached the app, recomposition was asleep"
            else -> "still not open after both: the tap was lost or undone"
        }
        return "$before; $verdict; on screen: $text"
    }

    private fun shot(name: String) = m!!.shot(File("build/setup-shots/$name.png"))

    @Test fun homeSaysWhatIsLeftCoversNothingOpensTheListAndGoesOnceDone() {
        for (window in WINDOWS) {
            start(window)
            val line = setupNode() ?: error("$window: no setup line on Home: $text")
            assertTrue(line.first, Regex("(Microphone and location|Microphone|Location) to set up \u203A").matches(line.first))
            val box: Rect = line.second.boundsInRoot
            val under = nodes.filter { it.first != line.first && it.second.boundsInRoot.overlaps(box) }.map { it.first }
            assertEquals("$window: the line covers nothing", emptyList<String>(), under)
            tapNode(line.first)
            assertTrue("$window: Ready to drive opened: $text", "Microphone" in text && "Location (precise)" in text)
            m!!.finish(); m = null
        }
        // both allowed: the line is gone, with other things still missing
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION)
        start(MonkeyHarness.HEAD_UNIT)
        assertEquals(null, setupNode()?.first)
    }

    @Test fun theLineGoesWhenTheDriverComesBackWithBothAllowed() {
        start(MonkeyHarness.HEAD_UNIT)
        assertTrue(text, setupNode() != null)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION)
        m!!.leave(); m!!.comeBack(); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals(null, setupNode()?.first)
    }

    /** On the page, in both windows: each row that is not OK in a full build does its own thing; the pictures are kept. */
    @Test fun everyRowThatIsNotOkWorksInBothWindowsDayAndNight() {
        for (window in WINDOWS) for (night in listOf(false, true)) {
            val tag = (if (window == MonkeyHarness.HEAD_UNIT) "unit" else "s24") + if (night) "-night" else "-day"
            start(window, night)
            shot("home-$tag")
            tapNode(setupNode()?.first ?: error("$tag: no line: $text"))
            if ("Microphone" !in text) error("$tag: the tap on the line did not open Ready to drive. " + whyNot())
            shot("ready-$tag")
            for (item in listOf(ReadyItem.Mic, ReadyItem.Location, ReadyItem.Contacts)) {
                val before = shadowOf(m!!.activity).lastRequestedPermission
                tapNode("Allow", row = item.title)
                val asked = shadowOf(m!!.activity).lastRequestedPermission
                assertTrue("$tag: ${item.title} asks Android", asked !== before && asked.requestedPermissions.isNotEmpty())
                // Android takes one question at a time: this one is answered no before the next
                m!!.activity.answerNo()
                m!!.idle(MonkeyHarness.SETTLE_MS)
            }
            for (item in listOf(ReadyItem.Overlay, ReadyItem.Internet)) {
                while (shadowOf(app).nextStartedActivity != null) Unit
                val label = if (item == ReadyItem.Internet) "Wi-Fi" else "Allow"
                tapNode(label, row = item.title)
                assertFalse("$tag: ${item.title} opens a page", shadowOf(app).nextStartedActivity == null)
            }
            m!!.finish(); m = null
        }
    }

    private companion object {
        const val S24 = "w780dp-h360dp-land-xxhdpi"
        val WINDOWS = listOf(MonkeyHarness.HEAD_UNIT, S24)
        const val ROW_TO_BTN = 12f
    }
}
