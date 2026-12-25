package dev.kuntal.cockpit.daily

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.kuntal.cockpit.voice.android.Away
import dev.kuntal.cockpit.ui.shell.BackWindow
import dev.kuntal.cockpit.MainActivity
import android.view.MotionEvent
import android.os.SystemClock
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.ui.shell.MegPanelWindow
import dev.kuntal.cockpit.voice.android.AppStarts
import dev.kuntal.cockpit.voice.android.ComeBack
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.UiStarts
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.ScreenRuns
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
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/**
 * The owner: "check all problems, no blocker on the screen". Nothing may cover Cockpit or Meg so that the driver has to fight it:
 * a system page opened from Cockpit comes up full screen, never as a pop-up floating over it; the one-time "Display over other apps"
 * offer is a small card that leaves the screen live and goes by itself; Meg listening or speaking takes only her caption band; and with
 * a pop-up window over Cockpit her panel shows over it instead of a caption hidden under it. Through the real app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyNoBlockerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val meg get() = Meg.get(app)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        meg.cancel()
        ScreenRuns.show(null); ScreenRuns.hide(false)
        MegPanelWindow.resetForTest(); Away.back()
        app.getSharedPreferences("shell", Context.MODE_PRIVATE).edit().clear().commit()
        ShadowSettings.setCanDrawOverlays(false)
        UiStarts.blocked.value = false
        ShadowSpeechRecognizer.reset()
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val c = ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService")
        shadowOf(app.packageManager).addServiceIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForService(c, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
        DailyRig.freshViewModelFactory()
    }

    @After fun tearDown() {
        dev.kuntal.cockpit.voice.android.OpenedApps.backInFront()      // a launch records the app opened, process-wide
        meg.cancel()
        harnesses.forEach { runCatching { it.finish() } }
        MegPanelWindow.resetForTest(); BackWindow.stop(); Away.back()
        FrontAccess.offerMs = OFFER_MS
        UiStarts.blocked.value = false
        ShadowSettings.setCanDrawOverlays(false)
        AndroidSettings.Global.putInt(app.contentResolver, FREEFORM, 0)
        SettingsStore.get(app).update { Settings() }
    }

    private fun rig(): DailyRig = DailyRig(MonkeyHarness(0).also { harnesses += it }).also { it.m.start("Home") }
    private fun popUps() = AndroidSettings.Global.putInt(app.contentResolver, FREEFORM, 1)       // the S24's pop-up view
    private fun drainStarts() { while (shadowOf(app).nextStartedActivityForResult != null) Unit }
    private fun mode(o: Bundle?) = o?.getInt(WINDOWING_MODE, -1) ?: -1
    private fun panel(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
        .filter { (it.layoutParams as WindowManager.LayoutParams).title == MegPanelWindow.TITLE }

    /** A pop-up window comes over Cockpit, or goes: Cockpit stays started, only its window focus changes. */
    private fun popUpOver(r: DailyRig, over: Boolean) {
        val vto = r.m.activity.window.decorView.viewTreeObserver
        ViewTreeObserver::class.java.getDeclaredMethod("dispatchOnWindowFocusChange", Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(vto, !over)
        r.m.idle(DailyRig.SETTLE)
    }

    @Test fun theWiFiTileOpensAndroidsPageFullScreenNotAsAPopUpOverCockpit() {
        popUps()
        val r = rig()
        HomeDriver(r.m).openQuick()
        drainStarts()
        r.tapText("Wi-Fi")
        val started = shadowOf(app).nextStartedActivityForResult
        assertEquals(AndroidSettings.ACTION_WIFI_SETTINGS, started?.intent?.action)
        assertEquals("asked for full screen: a page last used in a pop-up would float over Cockpit", FULLSCREEN, mode(started?.options))
    }

    @Test fun aRouteMegHandsToMapsOpensFullScreenToo() {
        popUps()
        val seen = mutableListOf<Bundle?>()
        val tl = TaskLauncher(app, canStartUi = { true }, starter = { _, o -> seen += o })
        tl.openUrl("google.navigation:q=Indiranagar", "com.google.android.apps.maps", null)
        assertEquals(FULLSCREEN, mode(seen.single()))
    }

    @Test fun whereFullScreenIsRefusedThePlainStartStillOpensIt() {
        popUps()
        val seen = mutableListOf<Bundle?>()
        val ok = AppStarts.start(app, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))) { _, o ->
            seen += o; if (o != null) throw SecurityException("no windowing mode for you")
        }
        assertTrue(ok)
        assertEquals("full screen first, then the plain start", listOf(FULLSCREEN, -1), seen.map(::mode))
        assertFalse("nothing opens it: false, no second try", AppStarts.start(app, Intent("x")) { _, _ -> throw android.content.ActivityNotFoundException() })
    }

    @Test fun theDisplayOverOtherAppsOfferLeavesTheScreenLiveAndGoesByItself() {
        FrontAccess.offerMs = SHORT_OFFER_MS
        val r = rig()
        UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE)
        assertTrue("offered", OFFER in r.texts())
        r.m.tapDesign(EDIT_HOME_X, EDIT_HOME_Y); r.m.idle(DailyRig.SETTLE)   // Home's "Edit Home ›", beside the card
        assertTrue("the tap beside the card reached Home: Settings opened", "Big tiles" in r.texts())
        assertTrue("unanswered, it goes by itself", r.waitFor(SHORT_OFFER_MS * 4) { OFFER !in r.texts() })
        assertFalse("which is not \"Not now\": it may be offered again", FrontAccess.asked(app))
        UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE)
        assertTrue("the next blocked start offers it again", OFFER in r.texts())
    }

    @Test fun megListeningLeavesTheScreenAboveHerCaptionLive() {
        val r = rig()
        meg.begin(); r.m.idle(DailyRig.SETTLE)
        assertTrue("she listens: ${meg.ui.value}", meg.ui.value is MegUi.Listening)
        val home = HomeDriver(r.m)
        home.tapAt(HomeDriver.QUICK_BAR_X, HomeDriver.QUICK_BAR_Y)       // the status bar, far above her caption
        assertTrue("the tap reached the status bar: the quick panel opened", home.quickOpen())
        assertTrue("and did not close her", meg.ui.value.visible)
        r.m.tapDesign(CAPTION_X, CAPTION_Y); r.m.idle(DailyRig.SETTLE)
        assertFalse("a tap on her caption closes her", meg.ui.value.visible)
    }

    /** "Heading to Office?" comes unasked: Home must go on working around it. A question the driver's own words led to holds the screen. */
    @Test fun aQuestionSheRaisesHerselfLeavesTheScreenLiveAndOneTheDriverAskedForHoldsIt() {
        val r = rig()
        val home = HomeDriver(r.m)
        val q = Question.Confirm(MegCommand.Navigate("Office"), "Start navigation", "Not now")
        assertTrue(meg.offer("Heading to Office? Shall I start navigation?", q)); r.m.idle(DailyRig.SETTLE)
        home.tapAt(HomeDriver.QUICK_BAR_X, HomeDriver.QUICK_BAR_Y)
        assertFalse("control: a question that came from the driver takes the tap", home.quickOpen())
        assertFalse("and it closes her", meg.ui.value.visible)

        assertTrue(meg.offer("Heading to Office? Shall I start navigation?", q, own = true)); r.m.idle(DailyRig.SETTLE)
        assertTrue("her cards show: ${r.texts()}", "Start navigation" in r.texts())
        home.tapAt(HomeDriver.QUICK_BAR_X, HomeDriver.QUICK_BAR_Y)
        assertTrue("the first tap reached Cockpit", home.quickOpen())
        assertTrue("and she still waits for the answer", meg.ui.value.visible)
        meg.begin(answering = true); r.m.idle(DailyRig.SETTLE)
        assertTrue("nor while she listens for it: ${meg.ui.value}", meg.ui.value is MegUi.Listening && meg.ui.value.hers)
    }

    @Test fun withAPopUpOverCockpitHerPanelShowsOverItAndNeverTwoOfHer() {
        ShadowSettings.setCanDrawOverlays(true)
        val r = rig()
        meg.begin(); r.m.idle(DailyRig.SETTLE)
        assertTrue("in Cockpit she shows in Cockpit", "Listening" in r.texts() && panel().isEmpty())
        popUpOver(r, over = true)
        assertTrue("a pop-up took the focus: her panel shows over it", r.waitFor(WAIT_MS) { panel().isNotEmpty() })
        assertFalse("and Cockpit's own caption, under the pop-up, is gone: one of her", "Listening" in r.texts())
        popUpOver(r, over = false)
        assertTrue("the pop-up went: the panel goes", r.waitFor(WAIT_MS) { panel().isEmpty() })
        assertTrue("and she is back in Cockpit", r.waitFor(WAIT_MS) { "Listening" in r.texts() })
    }

    private fun controller(r: DailyRig) = MonkeyHarness::class.java.getDeclaredField("controller").apply { isAccessible = true }
        .get(r.m) as org.robolectric.android.controller.ActivityController<*>

    /** The offer is raised by a song that covers Cockpit: its clock must not run out behind that app (architect's review). */
    @Test fun theOfferWaitsForTheDriverToComeBack() {
        FrontAccess.offerMs = SHORT_OFFER_MS
        val r = rig()
        UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE)             // the song starts, Cockpit still in front
        assertTrue("control: offered", OFFER in r.texts())
        controller(r).pause().stop(); r.m.idle(DailyRig.SETTLE)             // YouTube Music covers it
        r.pumpRealTime(SHORT_OFFER_MS * 2)
        controller(r).restart().start().resume(); r.m.idle(DailyRig.SETTLE)
        assertTrue("back in Cockpit the offer is still there", OFFER in r.texts())
    }

    private fun wayBack(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
        .filter { (it.layoutParams as WindowManager.LayoutParams).title == BackWindow.TITLE }

    /** A tap on the way back's window at [part] of its width. */
    private fun tapWayBack(r: DailyRig, part: Float) {
        val v = wayBack().single()
        val lp = v.layoutParams
        v.measure(View.MeasureSpec.makeMeasureSpec(lp.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, lp.width, lp.height)
        r.m.idle(DailyRig.SETTLE)
        val t = SystemClock.uptimeMillis()
        for ((at, what) in listOf(t to MotionEvent.ACTION_DOWN, t + 50 to MotionEvent.ACTION_UP)) {
            MotionEvent.obtain(t, at, what, lp.width * part, lp.height / 2f, 0).let { v.dispatchTouchEvent(it); it.recycle() }
        }
        r.m.idle(DailyRig.SETTLE)
    }

    /** Opens Android's Wi-Fi page from the quick panel; it covers Cockpit. */
    private fun coveredByWiFi(): DailyRig {
        val r = rig()
        HomeDriver(r.m).openQuick()
        r.tapText("Wi-Fi")
        controller(r).pause().stop(); r.m.idle(DailyRig.SETTLE)
        drainStarts()
        return r
    }

    @Test fun overAnAppOpenedFromCockpitASmallButtonLeadsBack() {
        ShadowSettings.setCanDrawOverlays(true)
        val r = coveredByWiFi()
        assertTrue("the way back is there", r.waitFor(WAIT_MS) { wayBack().size == 1 })
        val lp = wayBack().single().layoutParams as WindowManager.LayoutParams
        assertTrue("a finger's size and no more: ${lp.width} x ${lp.height}", lp.height in 72..80 && lp.width in 150..260)
        assertTrue("the app under it keeps the keyboard and the other touches",
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0 && lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        tapWayBack(r, part = .3f)
        assertEquals("Cockpit asked to the front", MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        controller(r).restart().start().resume()
        assertTrue("back in Cockpit it is gone", r.waitFor(WAIT_MS) { wayBack().isEmpty() })
    }

    @Test fun theWayBackGoesWithItsCrossAndWithTheHomeKey() {
        ShadowSettings.setCanDrawOverlays(true)
        val r = coveredByWiFi()
        assertTrue(r.waitFor(WAIT_MS) { wayBack().size == 1 })
        val before = generateSequence { shadowOf(app).nextStartedActivityForResult }.map { "${it.intent.action}" }.toList()
        assertEquals("Wi-Fi opened once", emptyList<String>(), before)
        tapWayBack(r, part = .9f)
        assertTrue("the cross took it off", r.waitFor(WAIT_MS) { wayBack().isEmpty() })
        val more = generateSequence { shadowOf(app).nextStartedActivityForResult }.map { "${it.intent.action} ${it.intent.component}" }.toList()
        assertEquals("and opened nothing; before the tap $before", emptyList<String>(), more)
        AppStarts.start(app, Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS))          // Meg opens a page while Cockpit is behind
        assertTrue("again over the next one", r.waitFor(WAIT_MS) { wayBack().size == 1 })
        val still = ComeBack.start()                                     // a song or a route still to give the screen back
        r.m.idle(DailyRig.SETTLE)
        assertTrue("control: nothing opened since", still())
        app.sendBroadcast(Intent("android.intent.action.CLOSE_SYSTEM_DIALOGS").putExtra("reason", "homekey"))
        assertTrue("the driver went to the phone's home screen", r.waitFor(WAIT_MS) { wayBack().isEmpty() })
        assertFalse("and Cockpit does not come over what is opened from there", still())
    }

    @Test fun noWayBackWhereTheDriverLeftOnPurposeOrOverAnEmergencyCall() {
        ShadowSettings.setCanDrawOverlays(true)
        val r = rig()
        controller(r).pause().stop(); r.pumpRealTime(SHORT_OFFER_MS)
        assertTrue("left with the phone's own Home key", wayBack().isEmpty())
        TaskLauncher(app, canStartUi = { true }).call("tel:112"); r.pumpRealTime(SHORT_OFFER_MS)
        assertEquals("control: the dialer opened", Intent.ACTION_DIAL, shadowOf(app).nextStartedActivity?.action)
        assertTrue("nothing over an emergency number", wayBack().isEmpty())
    }

    @Test fun withoutTheAccessForItCockpitSaysSoOnceAndNothingCoversTheScreen() {
        val r = coveredByWiFi()
        r.pumpRealTime(SHORT_OFFER_MS)
        assertTrue(wayBack().isEmpty())
        controller(r).restart().start().resume()
        assertTrue("said", r.waitFor(WAIT_MS) { FrontAccess.BUTTON_NEEDS in r.texts() })
        assertFalse("no card over the screen", OFFER in r.texts())
        assertTrue("and it goes by itself", r.waitFor(WAIT_MS * 2) { FrontAccess.BUTTON_NEEDS !in r.texts() })
        AppStarts.start(app, Intent(AndroidSettings.ACTION_WIFI_SETTINGS))
        controller(r).pause().stop(); r.m.idle(DailyRig.SETTLE)
        controller(r).restart().start().resume(); r.pumpRealTime(SHORT_OFFER_MS)
        assertFalse("once", FrontAccess.BUTTON_NEEDS in r.texts())
    }

    @Test fun aWeekWithNoDrivesIsNotTheFirstDrive() {
        SettingsStore.get(app).update { Settings(spokenAlerts = false, demoData = false) }
        val r = DailyRig(MonkeyHarness(0).also { harnesses += it }).also { it.m.start("Trips") }
        val then = System.currentTimeMillis() - 40 * 86_400_000L
        val d = androidx.lifecycle.ViewModelProvider(r.m.activity)[dev.kuntal.cockpit.CockpitViewModel::class.java].data.value
        d.trips.add(dev.kuntal.cockpit.data.TripRecord(then, then, then + 1_800_000, 12.0, 30.0, 70.0, null, null, emptyList(), emptyList()))
        r.m.idle(DailyRig.SETTLE)
        r.tapText("Week")
        assertFalse("one drive recorded, none this week: ${r.texts()}", "Your first drive" in r.texts())
        d.trips.delete(then)
    }

    private companion object {
        const val FREEFORM = "enable_freeform_support"
        const val WINDOWING_MODE = "android.activity.windowingMode"     // ActivityOptions.KEY_LAUNCH_WINDOWING_MODE (hidden)
        const val FULLSCREEN = 1
        const val OFFER = "Let Meg bring Cockpit to the front"
        const val OFFER_MS = 20_000L
        const val SHORT_OFFER_MS = 1_500L
        const val EDIT_HOME_X = 640f
        const val EDIT_HOME_Y = 645f
        const val CAPTION_X = 584f
        const val CAPTION_Y = 720f
        const val WAIT_MS = 3_000L
    }
}
