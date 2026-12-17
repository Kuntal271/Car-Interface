package dev.kuntal.cockpit.daily

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.os.SystemClock
import android.speech.SpeechRecognizer
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.MegPanelWindow
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.ScreenRuns
import org.junit.After
import org.junit.Assert.assertEquals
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
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/**
 * Everyday: YouTube Music in front, the driver says "Hey Meg, agla gaana". Cockpit is behind (its activity stopped); she wakes,
 * her panel floats over the music app showing that she listens, then what she says (the same words she speaks), then it goes when
 * she is done; the music app keeps every touch but the panel's own buttons. Through the real app and the real Meg; only the speech
 * recogniser is Robolectric's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyMegPanelTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val meg get() = Meg.get(app)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        meg.cancel()
        ScreenRuns.show(null); ScreenRuns.hide(false)
        MegPanelWindow.resetForTest()
        ShadowSpeechRecognizer.reset()
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val c = ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService")
        shadowOf(app.packageManager).addServiceIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForService(c, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
    }

    @After fun tearDown() {
        meg.cancel()
        harnesses.forEach { runCatching { it.finish() } }
        MegPanelWindow.resetForTest()
        ShadowSettings.setCanDrawOverlays(false)
        SettingsStore.get(app).update { Settings() }
    }

    private fun panel(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
        .filter { (it.layoutParams as WindowManager.LayoutParams).title == MegPanelWindow.TITLE }
    private fun params(v: View) = v.layoutParams as WindowManager.LayoutParams
    private fun touchable(v: View) = params(v).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0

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

    private fun said(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    private fun waitFor(m: MonkeyHarness, ok: () -> Boolean): Boolean {
        repeat(WAIT_STEPS) { if (ok()) return true; Thread.sleep(WAIT_SLEEP_MS); m.idle(MonkeyHarness.FRAME_MS * 4) }
        return ok()
    }

    @Test fun youTubeMusicInFrontHeyMegAglaGaana() {
        val m = MonkeyHarness(0).also { harnesses += it }
        m.start("Home")
        m.leave()                                                    // YouTube Music comes to the front
        assertTrue("Cockpit knows it is behind", !MegPanelWindow.front.value)

        meg.begin(byVoice = true); m.idle(DailyRig.SETTLE)          // "Hey Meg"
        assertTrue("she listens: ${meg.ui.value}", meg.ui.value is MegUi.Listening)
        assertTrue("her panel floats over the app", waitFor(m) { panel().isNotEmpty() })
        val card = panel().first { !touchable(it) }
        assertTrue(texts(card).toString(), "Listening" in texts(card))

        Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(said("umm agla gaana"))
        assertTrue("she answers: ${meg.ui.value}", waitFor(m) { meg.ui.value is MegUi.Speaking })
        val reply = meg.ui.value as MegUi.Speaking
        assertEquals("she heard it as said", "umm agla gaana", reply.heard)
        assertTrue("the panel shows exactly what she says (\"${reply.says}\")", waitFor(m) { panel().any { reply.says in texts(it) } })
        // the music app keeps its touches: the card takes none, only the small close button (and choice cards) do
        assertTrue(panel().none { touchable(it) && params(it).width > m.activity.resources.displayMetrics.widthPixels / 2 })

        meg.cancel(); m.idle(DailyRig.SETTLE)                       // she is done (or the driver closes her)
        assertTrue("gone when she is done", waitFor(m) { panel().isEmpty() })

        m.comeBack()
        meg.begin(byVoice = true); m.idle(DailyRig.SETTLE)
        assertTrue("back in Cockpit she shows in Cockpit, not in a panel", panel().isEmpty())
        assertEquals(true, MegPanelWindow.front.value)
    }

    @Test fun aDestroyedScreenLeavesNoPanelAndNoFollower() {
        val m = MonkeyHarness(0).also { harnesses += it }
        m.start("Home")
        assertTrue("the screen follows Meg", MegPanelWindow.following)
        m.leave()
        meg.begin(byVoice = true); m.idle(DailyRig.SETTLE)
        assertTrue(waitFor(m) { panel().isNotEmpty() })
        m.finish()                                                   // the activity is destroyed while she listens
        assertTrue("no panel window left", panel().isEmpty())
        assertTrue("no follower left", !MegPanelWindow.following)
    }

    @Test fun aRecreatedScreenFollowsMegAgain() {
        val m = MonkeyHarness(0).also { harnesses += it }
        m.start("Home")
        m.recreate()                                                 // a configuration change rebuilds the activity
        assertTrue("the new screen follows Meg", MegPanelWindow.following)
        m.leave()
        meg.begin(byVoice = true); m.idle(DailyRig.SETTLE)
        assertTrue("her panel shows for the new screen", waitFor(m) { panel().isNotEmpty() })
        val close = panel().first { touchable(it) }
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, close.width / 2f, close.height / 2f, 0).also { close.dispatchTouchEvent(it); it.recycle() }
        m.idle(MonkeyHarness.FRAME_MS * 4)
        MotionEvent.obtain(t, t + 64, MotionEvent.ACTION_UP, close.width / 2f, close.height / 2f, 0).also { close.dispatchTouchEvent(it); it.recycle() }
        m.idle(DailyRig.SETTLE)
        assertEquals("close reached the Meg this screen has", MegUi.Idle, meg.ui.value)
        assertTrue(waitFor(m) { panel().isEmpty() })
    }

    private companion object {
        const val WAIT_STEPS = 60
        const val WAIT_SLEEP_MS = 25L
    }
}
