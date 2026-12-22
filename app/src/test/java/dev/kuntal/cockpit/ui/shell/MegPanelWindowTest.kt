package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import dev.kuntal.cockpit.voice.core.ScreenRun
import dev.kuntal.cockpit.voice.core.ScreenRuns
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * "Meg panel" over other apps: shown only while Cockpit is behind and she is active, gone when she is done or Cockpit comes back;
 * the card takes no touch or focus, close and each choice card are the only touchable windows and do what they say; invisible while
 * her screenshot is taken; during a run only while she listens or asks; nothing without "Display over other apps".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MegPanelWindowTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ui = MutableStateFlow<MegUi>(MegUi.Idle)
    private var closed = 0
    private val picked = mutableListOf<Int>()

    @Before fun setUp() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()     // an earlier test may have left Compose's main dispatcher asleep
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        MegPanelWindow.resetForTest()
        ScreenRuns.show(null); ScreenRuns.hide(false)
        ShadowSettings.setCanDrawOverlays(true)
        MegPanelWindow.start(app, ui, close = { closed++; ui.value = MegUi.Idle }, pick = { picked += it })
    }

    @After fun tearDown() {
        ui.value = MegUi.Idle; idle()
        MegPanelWindow.resetForTest()
        ScreenRuns.show(null); ScreenRuns.hide(false)
        ShadowSettings.setCanDrawOverlays(false)
    }

    private fun idle(ms: Long = 200) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun windows(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
    private fun panel() = windows().filter { (it.layoutParams as WindowManager.LayoutParams).title == MegPanelWindow.TITLE }
    private fun params(v: View) = v.layoutParams as WindowManager.LayoutParams
    private fun touchable(v: View) = params(v).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0
    private fun card() = panel().first { !touchable(it) }

    private fun texts(v: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }; n.children.forEach(::walk) }
        fun find(x: View) {
            if (x is androidx.compose.ui.node.RootForTest) walk(x.semanticsOwner.unmergedRootSemanticsNode)
            if (x is android.view.ViewGroup) for (i in 0 until x.childCount) find(x.getChildAt(i))
        }
        find(v)
        return out
    }

    private fun tap(v: View) {
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, v.width / 2f, v.height / 2f, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        idle(64)
        MotionEvent.obtain(t, t + 64, MotionEvent.ACTION_UP, v.width / 2f, v.height / 2f, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        idle()
    }

    private fun behind() { MegPanelWindow.setFront(false); idle() }

    @Test fun nothingWhileCockpitIsInFrontOrSheIsIdle() {
        ui.value = MegUi.Listening("agla"); idle()
        assertTrue("Cockpit in front: MegLayer shows her there", panel().isEmpty())
        ui.value = MegUi.Idle; behind()
        assertTrue("idle: nothing", panel().isEmpty())
    }

    @Test fun listeningThenTheReplyThenGone() {
        behind()
        ui.value = MegUi.Listening("agla gaana"); idle()
        assertEquals("the card and its close button", 2, panel().size)
        assertTrue(texts(card()).toString(), texts(card()).containsAll(listOf("Listening", "agla gaana")))
        ui.value = MegUi.Speaking("agla gaana", "Next song: Kesariya"); idle()
        assertTrue(texts(card()).toString(), "Next song: Kesariya" in texts(card()) && "\u201Cagla gaana\u201D" in texts(card()))
        ui.value = MegUi.Idle; idle()
        assertTrue("she is done: gone", panel().isEmpty())
        assertFalse(MegPanelWindow.showing.value)
    }

    @Test fun theCardTakesNoTouchNorFocusOnlyItsButtonsDo() {
        behind()
        ui.value = MegUi.Listening("agla gaana"); idle()
        val c = card()
        assertTrue("the card: not touchable", params(c).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue("every window: never the keyboard", panel().all { params(it).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0 })
        assertTrue("buttons keep only their own touches", panel().filter(::touchable).all { params(it).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0 })
        assertTrue("no window covers the whole screen", panel().all { params(it).width != WindowManager.LayoutParams.MATCH_PARENT })
    }

    @Test fun closeClosesHer() {
        behind()
        ui.value = MegUi.Speaking("agla gaana", "Next song"); idle()
        tap(panel().first { touchable(it) })
        assertEquals(1, closed)
        assertTrue(panel().isEmpty())
    }

    @Test fun aChoiceAnsweredByTappingItsCard() {
        behind()
        val rahuls = listOf(Option("Rahul Mehta", "Mobile"), Option("Rahul Sharma", "Work"))
        ui.value = MegUi.Asking("call rahul", "Which Rahul?", "Say first or second", rahuls); idle()
        val buttons = panel().filter(::touchable)
        assertEquals("close and two cards", 3, buttons.size)
        val second = buttons.first { "Rahul Sharma" in texts(it) }
        assertTrue("the card says who", "Work" in texts(second))
        tap(second)
        assertEquals("the second card answers with the second", listOf(1), picked)
        assertTrue("Which Rahul?" in texts(card()))
    }

    @Test fun cardsComeAndGoWithHerQuestion() {
        behind()
        ui.value = MegUi.Asking("call rahul", "Which Rahul?", "", listOf(Option("A", ""), Option("B", ""), Option("C", ""))); idle()
        assertEquals(4, panel().count(::touchable))
        ui.value = MegUi.Speaking("call rahul", "Calling Rahul"); idle()
        assertEquals("only close now", 1, panel().count(::touchable))
    }

    @Test fun cockpitComingToTheFrontTakesItAway() {
        behind()
        ui.value = MegUi.Listening("agla"); idle()
        assertEquals(2, panel().size)
        MegPanelWindow.setFront(true); idle()
        assertTrue("never two of her", panel().isEmpty())
    }

    @Test fun duringARunOnlyWhileSheListensOrAsks() {
        behind()
        ScreenRuns.show(ScreenRun("YouTube Music", 3, 25, "Opening your library"))
        ui.value = MegUi.Working("play kesariya"); idle()
        assertTrue("the run strip is the display", panel().isEmpty())
        ui.value = MegUi.Asking("play kesariya", "Play Kesariya by Arijit?", "Say yes or no", emptyList()); idle()
        assertEquals("asking: the panel", 2, panel().size)
    }

    @Test fun invisibleWhileHerScreenshotIsTaken() {
        behind()
        ui.value = MegUi.Listening("agla"); idle()
        ScreenRuns.hide(true); idle(16)
        assertTrue("attached but drawing nothing", panel().size == 2 && panel().all { it.visibility == View.INVISIBLE })
        ScreenRuns.hide(false); idle(16)
        assertTrue(panel().all { it.visibility == View.VISIBLE })
    }

    @Test fun withoutDisplayOverOtherAppsNothingFloats() {
        ShadowSettings.setCanDrawOverlays(false)
        behind()
        ui.value = MegUi.Listening("agla"); idle()
        assertTrue(panel().isEmpty())
        assertFalse(MegPanelWindow.showing.value)
    }

    @Test fun stopClosesTheWindowsAndEndsTheFollower() {
        behind()
        ui.value = MegUi.Listening("agla"); idle()
        assertEquals(2, panel().size)
        MegPanelWindow.stop(); idle()
        assertTrue("no window left", panel().isEmpty())
        assertFalse("no follower left", MegPanelWindow.following)
        ui.value = MegUi.Speaking("agla", "Next song"); idle()
        assertTrue("a stopped follower shows nothing", panel().isEmpty())
    }

    @Test fun aNewMegIsFollowedNeverTheOldOne() {
        val second = MutableStateFlow<MegUi>(MegUi.Idle)
        var closedSecond = 0
        MegPanelWindow.start(app, second, close = { closedSecond++; second.value = MegUi.Idle }, pick = {})
        behind()
        ui.value = MegUi.Listening("old meg"); idle()
        assertTrue("the old Meg's state shows nothing", panel().isEmpty())
        second.value = MegUi.Speaking("agla gaana", "Next song"); idle()
        assertTrue("the new Meg's does", "Next song" in texts(card()))
        tap(panel().first { touchable(it) })
        assertEquals("close reaches the new Meg", 1, closedSecond)
        assertEquals("never the old one", 0, closed)
    }

    @Test fun startingAgainWithTheSameMegKeepsOneFollower() {
        MegPanelWindow.start(app, ui, close = { closed++ }, pick = {})
        behind()
        ui.value = MegUi.Listening("agla"); idle()
        assertEquals("one card and one close, not two of each", 2, panel().size)
    }

    @Test fun herScreenReaderSkipsThePanel() {
        assertTrue(MegPanelWindow.TITLE in dev.kuntal.cockpit.source.ScreenReader.OVERLAY_TITLES)
    }
}
