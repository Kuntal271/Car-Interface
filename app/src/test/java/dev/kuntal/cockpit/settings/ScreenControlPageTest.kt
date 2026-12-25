package dev.kuntal.cockpit.settings

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.provider.Settings as AndroidSettings
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ScreenAccess
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.ScreenBlocking
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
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
import java.time.Duration

/**
 * Settings > Screen control in the real app, in each state the driver can meet: a build without the service (the plain phone demo),
 * the service in the build but switched off, switched on, and Android 13+ (a sideloaded app's switch is greyed out until "Allow
 * restricted settings"). Every switch is stored and survives a restart; the blocked list ticks and searches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenControlPageTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = SettingsStore.get(app)
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        InstalledApps::class.java.getDeclaredField("lastQuery").apply { isAccessible = true }.set(InstalledApps, emptyList<Any>())
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
    }

    @After fun end() { m?.finish() }

    private fun open(): MonkeyHarness {
        ComposeMain.unstick()
        FreshViewModels.reset()
        return MonkeyHarness(0).also { m = it; it.start("Settings", mapOf("page" to "Screen", "noboot" to true)) }
    }

    private val text get() = screenText(m!!.activity.window.decorView)

    /** Taps the text [label]; with [row], the one on the same line as that row's title (a chip, a button). */
    private fun tap(label: String, row: String? = null) {
        val nodes = textNodes(m!!.activity.window.decorView)
        val y = row?.let { r -> nodes.first { it.first == r }.second.boundsInRoot.center.y }
        val node = nodes.filter { it.first == label }.minByOrNull { if (y == null) 0f else Math.abs(it.second.boundsInRoot.center.y - y - ROW_TO_CHIP) }
            ?: error("no \"$label\" on the page: $text")
        val c = node.second.boundsInRoot.center
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
    }

    private fun restarted(): Settings {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        return SettingsStore.get(app).flow.value
    }

    // ---- the build and Android's switches ---------------------------------------------------------------------------------------

    @Test fun thePlainDemoSaysWhereScreenControlIsAndShowsNoDeadSwitch() {
        ScreenServiceFake.undeclare(app)
        assertFalse(ScreenAccess.inBuild(app))
        open()
        assertTrue(text.toString(), text.any { it.startsWith("Screen control comes with the -media build") })
        for (dead in listOf("While driving", "Blocked apps", "Android's Accessibility switch", "On", "Off")) {
            assertFalse("a switch that could do nothing: $dead", dead in text)
        }
    }

    @Test fun serviceOffSaysSoAndItsButtonOpensAndroidsAccessibilitySettings() {
        ScreenServiceFake.declare(app)
        open()
        assertTrue(text.toString(), "Off: switch Cockpit on there for Meg" in text)
        tap("Switch on")
        assertEquals(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(app).nextStartedActivity?.action)
        assertFalse("no Android 13 note on Android 11", "Greyed out?" in text)
    }

    /** Night round M15, M37: the page says what goes online, in its own space, overlapping nothing; the chat names the model's maker. */
    @Test fun thePageSaysWhatIsSentAndOverlapsNothing() {
        ScreenServiceFake.declare(app); ScreenServiceFake.switchOn(app)
        open()
        assertTrue(text.toString(), dev.kuntal.cockpit.ui.screens.SCREEN_ON in text)
        assertTrue(text.toString(), text.any { it.startsWith("She sends the words on that screen") })
        val nodes = textNodes(m!!.activity.window.decorView).distinctBy { it.first }
        val sent = nodes.first { it.first.startsWith("She sends") }.second.boundsInRoot
        val clash = nodes.filter { it.first != dev.kuntal.cockpit.ui.screens.SENT && it.second.boundsInRoot.overlaps(sent) }.map { it.first }
        assertEquals("overlapping the sent line", emptyList<String>(), clash)
        assertTrue("the page's card holds it", sent.bottom <= m!!.activity.window.decorView.height)
        store.update { it.copy(screenControl = false) }; m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue(text.toString(), dev.kuntal.cockpit.ui.screens.SCREEN_OFF in text)
        assertTrue("the maker matches the model", dev.kuntal.cockpit.voice.core.MegBrain.MODEL.startsWith(
            dev.kuntal.cockpit.voice.core.MegBrain.MODEL_MAKER.lowercase() + "/"))
    }

    @Test fun serviceOnSaysSo() {
        ScreenServiceFake.declare(app); ScreenServiceFake.switchOn(app)
        open()
        assertTrue(text.toString(), "On: Meg can read and use the app in front" in text)
    }

    @Test fun comingBackFromAndroidsSettingsShowsTheNewState() {
        ScreenServiceFake.declare(app)
        open()
        assertTrue("Switch on" in text)
        ScreenServiceFake.switchOn(app)
        m!!.pauseResume(); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue("read again on return: $text", "On: Meg can read and use the app in front" in text)
    }

    @Config(sdk = [35])
    @Test fun androidThirteenAndLaterExplainsRestrictedSettingsAndOpensAppInfo() {
        ScreenServiceFake.declare(app)
        open()
        assertTrue(text.toString(), "Greyed out?" in text)
        tap("App info")
        val i = shadowOf(app).nextStartedActivity
        assertEquals(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, i?.action)
        assertEquals(app.packageName, i?.data?.schemeSpecificPart)
    }

    @Test fun notificationAccessIsOnTheSamePage() {
        ScreenServiceFake.declare(app)
        open()
        if (ScreenAccess.listenerInBuild(app)) {
            assertTrue(text.toString(), "Notification access" in text)
            tap("Allow", row = "Notification access")
            assertEquals(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS, shadowOf(app).nextStartedActivity?.action)
        } else assertFalse("Notification access" in text)
    }

    // ---- the driver's switches -------------------------------------------------------------------------------------------------

    @Test fun bothSwitchesAreStoredAndSurviveARestart() {
        ScreenServiceFake.declare(app)
        open()
        tap("On", row = "Screen control")       // the switch says its state; tapping it turns it off
        tap("Parked only", row = "While driving")
        assertFalse(store.flow.value.screenControl)
        assertFalse(store.flow.value.screenWhileMoving)
        val after = restarted()
        assertFalse(after.screenControl)
        assertFalse(after.screenWhileMoving)
    }

    @Test fun theBlockedListTicksSearchesAndSurvivesARestart() {
        ScreenServiceFake.declare(app)
        AppsFake.install(app, "com.whatsapp", "WhatsApp")
        AppsFake.install(app, "com.phonepe.app", "PhonePe")
        open()
        assertTrue(text.toString(), "${ScreenBlocking.DEFAULT_PKGS.size} apps she never reads or touches" in text)
        tap("Choose")
        // the blocked ones come first; the rest are found by searching, as a driver does with 300 apps
        repeat(STEPS) { if ("PayZapp" in text || "Axis Mobile" in text) return@repeat; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
        tap("Search apps"); m!!.type("whats"); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue(text.toString(), "WhatsApp" in text)
        assertFalse("the search keeps only what matches: $text", "PhonePe" in text)
        tap("WhatsApp")
        assertTrue("com.whatsapp" in store.flow.value.screenBlocked)
        m!!.deleteAll(); m!!.type("phone"); m!!.idle(MonkeyHarness.SETTLE_MS)
        tap("PhonePe")
        assertFalse("com.phonepe.app" in store.flow.value.screenBlocked)
        val after = restarted().screenBlocked
        assertTrue("com.whatsapp" in after)
        assertFalse("com.phonepe.app" in after)
    }

    // ---- the first run ----------------------------------------------------------------------------------------------------------

    @Test fun theFirstRunTicksInstalledMoneyAppsOnceAndAnUntickStays() {
        store.update { it.copy(screenSeeded = false) }
        AppsFake.install(app, "com.canarabank.mobility", "Canara ai1 Banking")
        AppsFake.install(app, "com.whatsapp", "WhatsApp")
        ScreenAccess.seed(store, { InstalledApps.query(app) }, app.packageName)
        assertTrue("com.canarabank.mobility" in store.flow.value.screenBlocked)
        assertFalse("com.whatsapp" in store.flow.value.screenBlocked)
        assertTrue(store.flow.value.screenSeeded)
        store.update { it.copy(screenBlocked = it.screenBlocked - "com.canarabank.mobility") }
        ScreenAccess.seed(store, { InstalledApps.query(app) }, app.packageName)
        assertFalse("the driver's untick stays", "com.canarabank.mobility" in restarted().screenBlocked)
    }

    @Test fun aRealFirstLaunchSeedsTheList() {
        store.update { it.copy(screenSeeded = false) }
        AppsFake.install(app, "com.canarabank.mobility", "Canara ai1 Banking")
        open()
        repeat(STEPS) { if (store.flow.value.screenSeeded) return@repeat; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
        assertTrue(store.flow.value.screenSeeded)
        assertTrue("com.canarabank.mobility" in store.flow.value.screenBlocked)
    }

    /** A later start: every app's name is read once the first frames are drawn, and a money app installed since is still blocked. */
    @Test fun aLaterStartReadsTheAppsAfterTheFirstFramesAndBlocksANewMoneyApp() {
        val seen = ScreenAccess.SeenApps(app)
        store.update { it.copy(screenSeeded = true) }
        seen.save(setOf("com.whatsapp"))
        AppsFake.install(app, "com.canarabank.mobility", "Canara ai1 Banking")
        open()
        repeat(STEPS / 4) { Thread.sleep(STEP_MS); m!!.idle(1) }              // a thread started with the first frames would be done
        assertEquals("not read with the first frames", setOf("com.whatsapp"), seen.load())
        m!!.idle(dev.kuntal.cockpit.MainActivity.MEG_START_DELAY_MS)
        repeat(STEPS) { if (seen.load().orEmpty().size > 1) return@repeat; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
        assertTrue("read then: ${seen.load()}", "com.canarabank.mobility" in seen.load().orEmpty())
        assertTrue("com.canarabank.mobility" in store.flow.value.screenBlocked)
    }

    private companion object {
        const val ROW_TO_CHIP = 12f          // a row's title sits a little above the middle of its chips
        const val STEPS = 40
        const val STEP_MS = 50L
    }
}

/** The accessibility service as core's build declares it, and Android's switch for it. */
object ScreenServiceFake {
    fun declare(app: android.app.Application) {
        val cn = ComponentName(app.packageName, "dev.kuntal.cockpit.screen.ScreenService")
        val pm = shadowOf(app.packageManager)
        pm.addOrUpdateService(ServiceInfo().apply { packageName = cn.packageName; name = cn.className; applicationInfo = app.applicationInfo })
        pm.addIntentFilterForService(cn, IntentFilter("android.accessibilityservice.AccessibilityService"))
    }

    /**
     * The plain phone demo: its manifest removes the real service (src/demo), so here it is taken out of the package manager. Since
     * core's ScreenService is in the main manifest, the test runtime otherwise carries it like the head-unit build does.
     */
    fun undeclare(app: android.app.Application) {
        shadowOf(app.packageManager).removeService(ComponentName(app.packageName, "dev.kuntal.cockpit.source.ScreenService"))
    }

    fun switchOn(app: android.app.Application) {
        AndroidSettings.Secure.putString(app.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other.app/.Reader:${app.packageName}/dev.kuntal.cockpit.screen.ScreenService")
    }
}

/** Launchable apps in the package manager, as the launcher's query sees them. */
object AppsFake {
    fun install(app: android.app.Application, pkg: String, label: String) {
        val ai = android.content.pm.ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
        val ri = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = ai; nonLocalizedLabel = label }
            nonLocalizedLabel = label
        }
        val pm = shadowOf(app.packageManager)
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), ri)
        pm.addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
    }
}
