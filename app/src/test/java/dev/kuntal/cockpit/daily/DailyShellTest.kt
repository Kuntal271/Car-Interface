package dev.kuntal.cockpit.daily

import android.app.Application
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.CrashRecord
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.answerNo
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
 * The shell as the owner uses it every day (docs/teams/home-daily.md, journeys 1-4, 7, 10, 11, 17-19), end to end through the real
 * MainActivity: the dock, BACK and HOME, the boot splash, Standby, themes, coming back from another app, a font change and the first
 * launch's permission dialogs. Each step checks what the driver SEES (the texts on screen, the lit dock slot, the colours) against
 * what really happened (the screen, the stored settings, the intents fired).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyShellTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val store get() = SettingsStore.get(app)
    private val harnesses = mutableListOf<MonkeyHarness>()

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false) }
        Meg.get(app).cancel()
        File(app.filesDir, CrashRecord.FILE).delete()
        DailyRig.freshViewModelFactory()
    }

    // The settings store and Meg are process-wide: what a test leaves there reaches every later UI test in the same JVM.
    @After fun tearDown() {
        harnesses.forEach { runCatching { it.finish() } }
        store.update { Settings() }
        Meg.get(app).cancel()
    }

    private fun rig(): DailyRig = DailyRig(MonkeyHarness(0).also { harnesses += it })

    private val DailyRig.onHome get() = HOME_MARK in texts()
    private fun DailyRig.shows(mark: String) = mark in texts()
    private fun DailyRig.chrome() = texts().containsAll(DOCK_LABELS)
    private fun DailyRig.panelOpen() = PANEL_MARK in texts()
    private fun grantMeg() = shadowOf(app).grantPermissions(*MEG_PERMISSIONS)
    private fun DailyRig.openPanel() { m.tapDesign(STATUS_X, STATUS_Y); m.idle(DailyRig.SETTLE) }

    // ------------------------------------------------------------------ 1. cold start

    @Test fun coldStartLandsOnHomeAfterTheSplash() {
        val r = rig()
        r.m.start(null)                                         // a plain launch, as from the launcher icon or power-on
        assertTrue("the splash shows first: ${r.texts()}", r.shows(SPLASH_MARK))
        assertFalse("no dock under the splash", r.chrome())
        assertTrue("the splash ends by itself on Home: ${r.texts()}", r.waitFor(SPLASH_REAL_MS) { r.onHome })
        r.m.idle(DailyRig.SETTLE)                              // the fade from the splash
        assertEquals("Home's dock slot is lit", 0, r.litSlot())
        assertTrue("live readings: the speed card has a number", r.texts().contains("km/h"))
    }

    @Test fun coldStartATouchSkipsTheSplash() {
        val r = rig()
        r.m.start(null)
        assertTrue(r.shows(SPLASH_MARK))
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("one touch skips it, straight to Home: ${r.texts()}", r.onHome)
        assertEquals(0, r.litSlot())
        // the touch that skipped the splash went no further: nothing opened on Home
        r.m.idle(DailyRig.SETTLE)
        assertTrue("still Home", r.onHome)
    }

    @Test fun coldStartWithTheSplashOffGoesStraightHome() {
        store.update { it.copy(bootSplash = false) }
        val r = rig()
        r.m.start(null)
        assertFalse(r.shows(SPLASH_MARK))
        assertTrue("Home at once: ${r.texts()}", r.onHome)
        assertEquals(0, r.litSlot())
    }

    @Test fun coldStartNoticeIsNotLostUnderTheSplash() {
        File(app.filesDir, CrashRecord.FILE).writeText("time 0\nthread main\nboom")      // the last run crashed
        val r = rig()
        r.m.start(null)
        assertTrue(r.shows(SPLASH_MARK))
        assertFalse("not under the splash", r.shows(CockpitViewModel.RESTARTED))
        r.m.tapDesign(640f, 400f)
        assertTrue("told once the first real screen is up: ${r.texts()}", r.waitFor(NOTICE_REAL_MS) { r.shows(CockpitViewModel.RESTARTED) })
        assertTrue(r.onHome)
    }

    // ------------------------------------------------------------------ 2. the dock

    @Test fun dockToEveryScreenAndBack() {
        // No dialer on this unit (as on the head unit) with Demo data on: Phone opens the in-app demo instead of failing.
        grantMeg()                                             // no permission dialog either: it is an activity too
        shadowOf(app).checkActivities(true)
        for (look in LOOKS) {
            store.update { look }
            val r = rig()
            r.m.start("Home")
            assertTrue(r.onHome)
            assertEquals("${look.theme}: Home lit", 0, r.litSlot())
            for ((slot, mark) in DOCK_MARKS) {
                r.dock(slot)
                assertTrue("${look.theme}: dock slot $slot shows \"$mark\": ${r.texts()}", r.shows(mark))
                assertEquals("${look.theme}: dock slot $slot is the lit one", slot, r.litSlot())
                assertTrue("${look.theme}: the dock and status bar stay", r.chrome())
                r.dock(0)
                assertTrue("${look.theme}: Home again from slot $slot", r.onHome)
                assertEquals(0, r.litSlot())
            }
            r.m.finish(); harnesses.remove(r.m)
        }
    }

    @Test fun dockPhoneOnAUnitWithADialerOpensCockpitsOwnPhoneScreen() {
        @Suppress("DEPRECATION")
        shadowOf(app.packageManager).addResolveInfoForIntent(
            android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:1")), android.content.pm.ResolveInfo(),
        )
        val r = rig()
        r.m.start("Home")
        shadowOf(app).clearNextStartedActivities()
        r.dock(PHONE_SLOT)
        assertNull("the dialer covered the screen (the owner)", shadowOf(app).nextStartedActivity)
        assertTrue("${r.texts()}", r.shows("Name or number"))
        assertEquals(PHONE_SLOT, r.litSlot())
    }

    @Test fun dockPhoneWithNoDialerAndDemoOffSaysSoAndStays() {
        store.update { it.copy(demoData = false) }
        grantMeg()
        shadowOf(app).checkActivities(true)                    // nothing on this unit answers the dial intent
        val r = rig()
        r.m.start("Home")
        r.dock(CAR_SLOT)
        r.dock(PHONE_SLOT)
        assertTrue("a true notice: ${r.texts()}", r.waitFor(NOTICE_REAL_MS) { r.shows("No phone app found on this unit") })
        assertTrue("the screen under it is unchanged: ${r.texts()}", r.shows(CAR_WAITING_MARK))
        assertEquals("and Car stays lit: Phone did not open", CAR_SLOT, r.litSlot())
    }

    // ------------------------------------------------------------------ 3. BACK at each depth

    @Test fun backAtEachDepth() {
        val r = rig()
        r.m.start("Home")
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertTrue("BACK on Home does nothing", r.onHome)
        assertFalse("and never finishes the launcher", r.m.activity.isFinishing)

        r.dock(SETTINGS_SLOT)
        r.openPanel()
        assertTrue("the quick panel opened", r.panelOpen())
        val meg = Meg.get(r.m.activity)
        r.m.act("Meg listens") { meg.begin() }; r.m.idle(DailyRig.SETTLE)
        val megUp = meg.ui.value.visible
        if (megUp) {
            r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
            assertFalse("BACK closes Meg first", meg.ui.value.visible)
            assertTrue("the panel stays under her", r.panelOpen())
        }
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertFalse("BACK closes the quick panel next", r.panelOpen())
        assertTrue("Settings stays under it", r.shows(SETTINGS_MARK))
        assertEquals(SETTINGS_SLOT, r.litSlot())
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertTrue("then Home: ${r.texts()}", r.onHome)
        assertEquals(0, r.litSlot())

        r.dock(CAR_SLOT)
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertTrue("BACK from Car goes Home", r.onHome)

        // Standby: BACK wakes
        r.openPanel(); r.tapText("Screen off")
        assertFalse("Standby has no dock", r.chrome())
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertTrue("BACK out of Standby: the dock is back", r.chrome())
    }

    // ------------------------------------------------------------------ 4. HOME at each depth

    @Test fun homeKeyAtEachDepth() {
        val r = rig()
        r.m.start("Home")
        r.m.home(); r.m.idle(DailyRig.SETTLE)
        assertTrue("HOME on Home: still Home", r.onHome)

        for (slot in listOf(DRIVE_SLOT, CAR_SLOT, MEDIA_SLOT, MAPS_SLOT, APPS_SLOT, SETTINGS_SLOT)) {
            r.dock(slot)
            r.openPanel()
            assertTrue("slot $slot: the panel is open", r.panelOpen())
            val meg = Meg.get(r.m.activity)
            r.m.act("Meg listens") { meg.begin() }; r.m.idle(DailyRig.SETTLE)
            r.m.home(); r.m.idle(DailyRig.SETTLE)
            assertTrue("slot $slot: one HOME press lands on Home: ${r.texts()}", r.onHome)
            assertFalse("slot $slot: the panel is closed", r.panelOpen())
            assertFalse("slot $slot: Meg is closed", meg.ui.value.visible)
            assertEquals(0, r.litSlot())
        }
    }

    @Test fun homeKeyFromStandbyWakesAndStaysAwake() {
        store.update { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }   // no speed: only the idle clock decides
        val r = rig()
        r.m.start("Drive")
        r.openPanel(); r.tapText("Screen off")
        assertFalse("Standby", r.chrome())
        r.m.idle(LONG_IDLE_MS)
        r.m.home(); r.m.idle(DailyRig.SETTLE)
        assertTrue("HOME woke the unit on Home: ${r.texts()}", r.onHome)
        r.pumpRealTime(LOOP_REAL_MS)                           // the standby loop runs its check at least once
        assertTrue("and it stays awake", r.onHome && r.chrome())
    }

    // ------------------------------------------------------------------ 7. quick panel Screen off, and wake

    @Test fun quickPanelStandbyAndWake() {
        val r = rig()
        r.m.start("Home")
        r.dock(SETTINGS_SLOT)
        r.tapText("Units and gauges")                                   // a page deep in Settings
        assertTrue(r.shows(VEHICLE_MARK))
        r.openPanel()
        r.tapText("Screen off")
        assertFalse("Standby shows: no dock, no status bar: ${r.texts()}", r.chrome())
        assertFalse("the panel is gone with it", r.panelOpen())
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("a tap wakes to the screen it left: ${r.texts()}", r.shows(VEHICLE_MARK))
        assertEquals(SETTINGS_SLOT, r.litSlot())
        assertFalse("the panel stays closed", r.panelOpen())
        // asleep a long time, and Android rebuilt the activity meanwhile: still the clock, and a tap still wakes to that page
        r.openPanel(); r.tapText("Screen off")
        r.m.processDeath()
        assertFalse("still asleep after the rebuild: ${r.texts()}", r.chrome())
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("wakes to the same page after a rebuild: ${r.texts()}", r.shows(VEHICLE_MARK))
    }

    @Test fun quickPanelStandbyAndWakeKeepsEditHome() {
        val r = rig()
        r.m.start("Drive")
        r.openPanel()
        r.tapText("Edit Home")                                 // Settings opens on its Home page
        assertTrue("Settings > Home: ${r.texts()}", r.shows(EDIT_HOME_MARK))
        r.openPanel()
        r.tapText("Screen off")
        assertFalse(r.chrome())
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("wakes on Settings > Home, not Display: ${r.texts()}", r.shows(EDIT_HOME_MARK))
        // leaving Settings by the dock still resets it: the next visit opens on Display, as before
        r.dock(0); r.dock(SETTINGS_SLOT)
        assertTrue("a later visit opens on Display", r.shows(SETTINGS_MARK) && !r.shows(EDIT_HOME_MARK))
    }

    // ------------------------------------------------------------------ 10. idle standby, and wake

    @Test fun idleStandbyAndWake() {
        store.update { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }
        val r = rig()
        r.m.start("Car")
        r.m.idle(START_DELAY_MS)
        assertTrue("Car, with the demo Canbox: ${r.texts()}", r.shows(CAR_MARK))
        r.m.idle(LONG_IDLE_MS)                                 // six idle minutes on the virtual clock
        assertTrue("after the idle minutes the clock shows: ${r.texts()}", r.waitFor(LOOP_REAL_MS) { !r.chrome() })
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("a tap wakes to the same screen: ${r.texts()}", r.shows(CAR_MARK))
        assertEquals(CAR_SLOT, r.litSlot())
        r.pumpRealTime(LOOP_REAL_MS)
        assertTrue("and stays awake after the tap", r.shows(CAR_MARK) && r.chrome())
    }

    // ------------------------------------------------------------------ 11. themes

    @Test fun switchThemes() {
        // Day colours whatever the hour: after sunset the automatic night look turned Daylight dark and two themes looked alike
        // and no usual trip offered: with made-up data "Heading to Office?" comes at any hour, and its card lay over the colours read here
        store.update { it.copy(nightLook = NightLook.Never, megRoutines = false) }
        val r = rig()
        r.m.start("Settings")
        val looks = mutableMapOf<String, List<Int>>()
        for (name in listOf("Midnight", "Daylight", "Ford")) {
            revealTheme(r, name)
            val before = colours(r)
            r.tapText(name)
            assertEquals("Settings stored $name", name, store.flow.value.theme.id)
            // on a loaded machine the frame in the new colours came after the look at them, and the old ones were compared with Home's
            r.waitFor(LOOP_REAL_MS) { colours(r).let { it[0] != before[0] && it[2] != before[2] } }
            val look = colours(r)
            looks[name] = look
            // the shell redraws in the theme at once, and Home too
            r.dock(0)
            assertTrue(r.onHome)
            val home = colours(r)
            val on = "${Meg.get(app).ui.value}; ${r.texts()}"             // a caption or a card over the corner is not a colour
            // the dock is see-through over the screen, so only the lit tile and the background are compared across screens
            assertEquals("$name: Home wears the colours Settings did (lit tile, background); on screen: $on", look[0] to look[2], home[0] to home[2])
            // survives a restart of the process
            r.m.processDeath()
            assertEquals("$name: after a restart", home, colours(r))
            r.dock(SETTINGS_SLOT)
        }
        assertEquals("three different looks", 3, looks.values.distinct().size)
    }

    /** Opens the page of all themes and swipes it, as the driver does, until [name] is fully in view. */
    private fun revealTheme(r: DailyRig, name: String) {
        if (!r.shows("Themes")) r.tapText("All ${ThemeChoices.all.size} themes")
        fun shown(n: String) = r.bounds(n)?.takeIf { it[3] > it[1] && it[1] > THEME_TOP && it[3] < THEME_BOTTOM }
        val order = ThemeChoices.all.map { it.name }
        repeat(THEME_SWIPES) {
            if (shown(name) != null) return
            val seen = order.filter { shown(it) != null }.map(order::indexOf)
            // slowly, so the page follows the finger and does not fling past
            val (from, to) = if (order.indexOf(name) > (seen.maxOrNull() ?: -1)) THEME_LOW to THEME_HIGH else THEME_HIGH to THEME_LOW
            r.m.drag(THEME_X to from, THEME_X to to, THEME_DRAG_STEPS, THEME_DRAG_STEP_MS)
            r.m.idle(DailyRig.SETTLE)
        }
        error("$name never came into view: ${r.texts()}")
    }

    /** The lit dock tile's fill, the dock's own fill and the screen's background, in that order. */
    private fun colours(r: DailyRig): List<Int> {
        val lit = checkNotNull(r.litSlot()) { "no lit slot" }
        val y = DailyRig.DOCK_TILE_Y + DailyRig.DOCK_STEP * lit + 42
        return listOf(r.pixel(DailyRig.DOCK_MARK_X, y), r.pixel(DailyRig.DOCK_GUTTER_X, y), r.pixel(BG_X, BG_Y))
    }

    // ------------------------------------------------------------------ 17. back from another app

    @Test fun backFromAnotherApp() {
        File(app.filesDir, CrashRecord.FILE).writeText("time 0\nthread main\nboom")
        store.update { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }
        val r = rig()
        r.m.start("Settings")
        assertTrue("the start notice shows once", r.waitFor(NOTICE_REAL_MS) { r.shows(CockpitViewModel.RESTARTED) })
        assertTrue("and goes", r.waitFor(NOTICE_REAL_MS * 2) { !r.shows(CockpitViewModel.RESTARTED) })
        r.tapText("Units and gauges")
        // YouTube Music for ten minutes (past the standby minutes), then back
        r.m.away(AWAY_MS)
        assertTrue("the screen and page the driver left: ${r.texts()}", r.shows(VEHICLE_MARK))
        assertEquals(SETTINGS_SLOT, r.litSlot())
        assertFalse("no replayed notice", r.shows(CockpitViewModel.RESTARTED))
        r.pumpRealTime(LOOP_REAL_MS)
        assertTrue("coming back counts as use: not asleep at once", r.shows(VEHICLE_MARK) && r.chrome())

        // Google Maps from the split screen, and back
        r.dock(MAPS_SLOT)
        shadowOf(app).clearNextStartedActivities()
        r.tapText("Google Maps")
        assertNotNull(shadowOf(app).nextStartedActivity)
        r.m.away(AWAY_MS)
        assertTrue("the split screen again: ${r.texts()}", r.shows(MAPS_MARK))
        assertEquals(MAPS_SLOT, r.litSlot())
        assertFalse(r.shows(CockpitViewModel.RESTARTED))
    }

    private fun assertNotNull(v: Any?) = assertTrue("something was started", v != null)

    // ------------------------------------------------------------------ 18. font size mid-screen

    @Test fun fontScaleMidScreen() {
        val r = rig()
        r.m.start("Home")
        r.dock(SETTINGS_SLOT)
        r.tapText("Units and gauges")
        r.openPanel()
        assertTrue(r.panelOpen())
        r.m.configChange(null, FONT_BIG)
        assertTrue("the same screen after the change: ${r.texts()}", r.shows(VEHICLE_MARK))
        assertTrue("the panel is still open", r.panelOpen())
        assertEquals(SETTINGS_SLOT, r.litSlot())
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertFalse("and BACK still closes it", r.panelOpen())
        r.m.configChange(null, 1f)
        assertTrue(r.shows(VEHICLE_MARK))
        // process death mid-screen, panel open
        r.openPanel()
        r.m.processDeath()
        assertTrue("after a process death: ${r.texts()}", r.shows(VEHICLE_MARK) && r.panelOpen())
    }

    // ------------------------------------------------------------------ 19. first launch with the permission dialogs

    /**
     * Night round S25: the first launch asks nothing; Home says what is left to set up, and Ready to drive asks for the microphone
     * with its reason when the driver touches it. Allowed there, Meg starts on the return to the screen.
     */
    @Test fun firstLaunchPermissionsMicNoThenYes() {
        val mic = android.Manifest.permission.RECORD_AUDIO
        shadowOf(app).denyPermissions(mic, android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.CALL_PHONE)
        val r = rig()
        shadowOf(app).clearStartedServices()
        r.m.start(null)
        assertNull("the first launch asks nothing by itself", shadowOf(r.m.activity).lastRequestedPermission)
        r.m.tapDesign(640f, 400f); r.m.idle(DailyRig.SETTLE)
        assertTrue("Home works", r.onHome)
        r.m.idle(START_DELAY_MS)
        assertNull("no microphone service without the microphone", shadowOf(app).peekNextStartedService())
        r.m.processDeath()                                     // rebuilt from its saved state (behind Maps, a language change)
        assertNull("not asked on a recreate either", shadowOf(r.m.activity).lastRequestedPermission)
        // later: the owner allows it (on Ready to drive, or in Android's settings) and comes back
        shadowOf(app).grantPermissions(mic)
        shadowOf(app).clearStartedServices()
        r.m.pauseResume(); r.m.idle(DailyRig.SETTLE)
        val started = shadowOf(app).peekNextStartedService()
        assertEquals("allowed: Meg's microphone service starts", "dev.kuntal.cockpit.voice.android.MegService", started?.component?.className)
    }

    @Test fun firstLaunchPermissionsLocationNoThenYes() {
        val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
        shadowOf(app).denyPermissions(fine, coarse)
        grantMeg()
        val r = rig()
        r.m.start("Home")
        r.dock(MAPS_SLOT)
        assertTrue("the map asks first: ${r.texts()}", r.shows("Allow location"))
        repeat(2) { n ->
            r.tapText("Allow location", last = true)
            val asked = checkNotNull(shadowOf(r.m.activity).lastRequestedPermission) { "refusal ${n + 1}: the dialog was asked for" }
            assertTrue(fine in asked.requestedPermissions)
            // Android explains the permission after the first no, and no more after the second (Robolectric never says so by itself)
            for (perm in listOf(fine, coarse)) shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(perm, n == 0)
            r.m.activity.answerNo()
            r.m.pauseResume(); r.m.idle(DailyRig.SETTLE)          // the dialog closes: the screen resumes
            assertTrue("answered no: an honest state, it still asks", r.shows("Allow location"))
        }
        // after two refusals Android no longer shows the dialog: the button opens the app's settings page
        shadowOf(app).clearNextStartedActivities()
        r.tapText("Allow location", last = true)
        assertEquals(
            "the third tap opens the app's settings", android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(app).nextStartedActivity?.action,
        )
        // the owner allows it there and comes back
        shadowOf(app).grantPermissions(fine, coarse)
        r.m.away(AWAY_SHORT_MS)
        assertFalse("allowed: the map no longer asks: ${r.texts()}", r.shows("Allow location"))
        assertEquals(MAPS_SLOT, r.litSlot())
    }

    private companion object {
        val MEG_PERMISSIONS = arrayOf(
            android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.CALL_PHONE,
        )
        const val HOME_MARK = "Edit Home ›"
        const val SPLASH_MARK = "Starting vehicle services"
        const val SETTINGS_MARK = "Start-up splash"
        const val EDIT_HOME_MARK = "Big tiles"
        const val VEHICLE_MARK = "Speed and distance"
        const val CAR_MARK = "Odometer"
        const val CAR_WAITING_MARK = "Waiting for Canbox"
        const val MAPS_MARK = "Google Maps"
        const val PANEL_MARK = "Screen off"
        val DOCK_LABELS = listOf("Home", "Drive", "Car", "Media", "Phone", "Maps", "Apps", "Settings")
        const val DRIVE_SLOT = 1
        const val CAR_SLOT = 2
        const val MEDIA_SLOT = 3
        const val PHONE_SLOT = 4
        const val MAPS_SLOT = 5
        const val APPS_SLOT = 6
        const val SETTINGS_SLOT = 7
        val DOCK_MARKS = listOf(
            DRIVE_SLOT to "0–100 km/h best", CAR_SLOT to CAR_MARK, MEDIA_SLOT to "Open the music player", PHONE_SLOT to "Recents",
            MAPS_SLOT to MAPS_MARK, APPS_SLOT to "Search apps", SETTINGS_SLOT to SETTINGS_MARK,
        )
        val LOOKS = listOf(
            Settings(spokenAlerts = false),
            Settings(spokenAlerts = false, theme = ThemeId("Midnight"), nightLook = NightLook.Always),
            Settings(spokenAlerts = false, theme = ThemeId("Daylight"), demoData = true),
        )
        const val STATUS_X = 600f
        const val STATUS_Y = 28f
        const val THEME_SWIPES = 20
        const val THEME_TOP = 190f             // the window the pictures scroll in
        const val THEME_BOTTOM = 768f
        const val THEME_X = 760f
        const val THEME_LOW = 640f
        const val THEME_HIGH = 460f
        const val THEME_DRAG_STEPS = 15
        const val THEME_DRAG_STEP_MS = 40L
        const val BG_X = 8
        const val BG_Y = 792
        const val SPLASH_REAL_MS = 6_000L
        const val NOTICE_REAL_MS = 4_000L
        const val LONG_IDLE_MS = 6 * 60_000L
        const val LOOP_REAL_MS = 12_500L
        const val AWAY_MS = 10 * 60_000L
        const val AWAY_SHORT_MS = 5_000L
        const val START_DELAY_MS = 6_000L
        const val FONT_BIG = 1.3f
    }
}
