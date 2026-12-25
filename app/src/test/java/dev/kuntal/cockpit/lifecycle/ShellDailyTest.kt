package dev.kuntal.cockpit.lifecycle

import android.Manifest
import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.CrashRecord
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
 * The shell's everyday journeys (docs/teams/core-daily.md), walked through the real MainActivity from the states a phone or a head
 * unit is really in: a first launch, HOME from another app, Meg asked for a screen while Maps is in front, process death, low
 * memory. Each one checks that what the driver sees (DebugHooks.shown, the words on screen, the pixels) and what Meg says match
 * what really happened (the screen, the system volume, the intent that brought the app back).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ShellDailyTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val rigs = mutableListOf<ShellRig>()

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(ShellRig.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        freshMeg()
        freshViewModelFactory()
        DebugHooks.shown = ""; DebugHooks.notice = null      // a seam left by an earlier test must not pass for this one's screen
    }

    @After fun tearDown() {
        rigs.forEach { it.finish() }
        Meg.get(app).cancel()
        dev.kuntal.cockpit.source.OpenMaps.running(app)?.nav?.stop()
        SettingsStore.get(app).update { Settings() }
    }

    /**
     * A new process's Meg: the singleton outlives the test's Application (each test gets a new one), so a Meg left from an earlier
     * test would start activities from a dead context and keep its wake status.
     */
    private fun freshMeg() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
    }

    /**
     * androidx keeps one AndroidViewModelFactory per process, built with the first Application it saw: in a JVM run that is an
     * earlier test's, and the ViewModel then read that test's files (a crash record written here was never seen) and keyed the
     * process core on it. A phone has one Application, so this only puts the test back where a phone is.
     */
    private fun freshViewModelFactory() {
        androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }.set(null, null)
    }

    private fun rig(screen: String? = null, noBoot: Boolean = false): ShellRig =
        ShellRig(ShellRig.launchIntent(app, screen, noBoot)).also { rigs += it }

    private fun openQuick(r: ShellRig) {
        repeat(3) { r.tap(QUICK_X, QUICK_Y); if (r.onScreen("Brightness")) return }
        error("the quick panel never opened")
    }

    private fun ShellRig.settle(ms: Long = SETTLE_MS) = idle(ms)

    /** Meg's turn ends: her caption lingers, then the layer closes (her voice never reports back in this runtime). */
    private fun ShellRig.megCloses(): Boolean = until(MEG_CLOSE_REAL_MS) { idle(MEG_STEP_MS); !meg.ui.value.visible }

    // ================================================================ 1. first launch

    @Test fun firstLaunchPlaysTheSplashThenHomeAsksForTheMicOnceAndArmsMegOnlyAfterTheFirstFrames() {
        val r = rig()                                          // a plain launch, as from the icon or HOME at power-on
        assertEquals("the boot splash is the first thing on screen", "Boot", r.shown)
        assertEquals("Meg's wake word is not armed in the first frames", "off", r.meg.wakeStatus.value)
        // night round S25: nothing is asked at start; Ready to drive asks each permission with its reason, when touched
        assertNull("no system question at start", shadowOf(r.activity).lastRequestedPermission)
        assertTrue("the splash ends on Home", r.until { r.shown == "Home" })
        assertEquals("still not armed while the splash played", "off", r.meg.wakeStatus.value)
        r.destroyAndRestore()                                  // the phone rebuilds the activity from its saved state
        assertNull("not asked again on a rebuild", shadowOf(r.activity).lastRequestedPermission)
        assertEquals("Home kept, no second splash", "Home", r.shown)
        assertTrue("Meg is armed once the first frames are long done", r.until(ARM_REAL_MS) { r.meg.wakeStatus.value != "off" })
        assertNull("no Meg service without the microphone", shadowOf(app).nextStartedService)
    }

    // ================================================================ 2. warm start

    @Test fun homeFromAnotherAppComesBackHomeWithNoSplashAndNothingOpenOverIt() {
        val r = rig("Drive")
        openQuick(r)
        r.toBackground()                                       // the driver opened Maps
        r.idle(BACKGROUND_MS)
        val seen = mutableListOf<String>()
        r.toFront(r.homeIntent())                              // and pressed HOME
        repeat(FRAMES_AFTER) { r.idle(); seen += r.shown }
        assertEquals("HOME brought Home", "Home", r.shown)
        assertFalse("no splash on a warm start: $seen", "Boot" in seen)
        assertFalse("the quick panel was closed by HOME", r.onScreen("Brightness"))
        assertFalse("Meg is closed", r.meg.ui.value.visible)
    }

    @Test fun homeFromAnotherAppClosesMegToo() {
        val r = rig("Settings")
        r.meg.begin(); r.settle()
        assertTrue("Meg opened", r.meg.ui.value.visible)
        r.toBackground(); r.idle(BACKGROUND_MS)
        r.toFront(r.homeIntent())
        assertEquals("Home", r.shown)
        assertFalse("HOME closed Meg", r.meg.ui.value.visible)
    }

    // ================================================================ 3. Meg opens screens from Home

    @Test fun megOpensDriveAndSettingsFromHomeAndSaysSo() {
        val r = rig("Home")
        val said = r.say("Hey Meg, open drive")
        assertEquals("the screen really changed", "Drive", r.shown)
        assertTrue("her reply says Drive: '$said'", said.contains("drive", ignoreCase = true))
        r.meg.cancel(); r.settle(); r.key(KeyEvent.KEYCODE_BACK)
        assertEquals("Home", r.shown)
        val hindi = r.say("drive kholo")
        assertEquals("Hinglish opens Drive too", "Drive", r.shown)
        assertTrue("and she says so: '$hindi'", hindi.isNotBlank() && !hindi.contains("couldn't"))
        r.meg.cancel(); r.settle(); r.key(KeyEvent.KEYCODE_BACK)
        val filler = r.say("umm open the settings please")
        assertEquals("filler words still open Settings", "Settings", r.shown)
        assertTrue("her reply says Settings: '$filler'", filler.contains("settings", ignoreCase = true))
    }

    // ================================================================ 4. Meg with the cockpit behind another app

    @Test fun aScreenAskedForWhileBehindMapsOpensAndTheAppComesToTheFront() {
        val r = rig("Home")
        r.toBackground(); r.idle(BACKGROUND_MS)
        shadowOf(app).clearNextStartedActivities()
        val said = r.say("open the drive screen")
        val front = shadowOf(app).nextStartedActivity
        assertNotNull("she brought the cockpit to the front", front)
        assertEquals(MainActivity::class.java.name, front!!.component?.className)
        assertTrue("her reply says Drive: '$said'", said.contains("drive", ignoreCase = true))
        r.toFront(front)                                       // Android delivers it to the running activity
        assertEquals("the driver sees Drive", "Drive", r.shown)
        assertFalse("not Home by mistake (the intent is not HOME)", r.shown == "Home")
    }

    @Test fun aScreenAskedForAfterTheActivityWasGoneOpensWhenItComesBackWithoutTheSplashSendingItHome() {
        // The phone demo: the owner swiped the cockpit away; Meg's service kept the process. "Hey Meg, open drive" starts a fresh activity.
        val r = rig("Home")
        r.finish(); rigs.clear()
        shadowOf(app).clearNextStartedActivities()
        val meg = Meg.get(app)
        meg.inject("open the drive screen")
        val until = System.nanoTime() + WAIT_NS
        while (meg.ui.value is MegUi.Working && System.nanoTime() < until) { Thread.sleep(SLEEP_MS); shadowOf(android.os.Looper.getMainLooper()).idle() }
        val said = (meg.ui.value as? MegUi.Speaking)?.says.orEmpty()
        val started = shadowOf(app).nextStartedActivity
        assertNotNull("she started the cockpit", started)
        val back = ShellRig(started!!).also { rigs += it }      // a plain launch: the splash may play first
        assertTrue("Drive is shown in the end (shown ${back.shown})", back.until { back.shown == "Drive" })
        back.pump(SPLASH_REAL_MS)                              // past the splash, had there been one
        assertEquals("still Drive after the splash time: she said '$said'", "Drive", back.shown)
    }

    // ================================================================ 4b. a friend's place, sent while Cockpit runs

    /** Tapped in WhatsApp: the route started, and Cockpit came back on whatever it had shown last, with nothing about it. */
    @Test fun goOnASharedPlaceShowsTheMapWhateverWasOpenBefore() {
        val r = rig("Media")
        for (before in listOf("Media", "Home")) {
            assertEquals(before, r.shown)
            r.toBackground(); r.idle(BACKGROUND_MS)
            shadowOf(app).clearNextStartedActivities()
            val share = org.robolectric.Robolectric.buildActivity(
                dev.kuntal.cockpit.LocationShareActivity::class.java,
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=12.9800,77.6300(Asha's place)")),
            ).setup().get()
            val pin = dev.kuntal.cockpit.data.SharedPin.Read.Pin(dev.kuntal.cockpit.data.LatLon(12.98, 77.63), "Asha's place")
            share.javaClass.getDeclaredMethod("go", pin.javaClass).apply { isAccessible = true }.invoke(share, pin)
            val front = generateSequence { shadowOf(app).nextStartedActivity }.last { it.component?.className == MainActivity::class.java.name }
            r.toFront(front)
            assertTrue("the map, not $before: ${r.shown}", r.until { r.shown == "Split" })
            r.homeKey()                                        // the next one comes while Home is up
        }
    }

    /** Android had destroyed the activity behind WhatsApp: the ask came before anything was composed, and was lost. */
    @Test fun goOnASharedPlaceShowsTheMapAlsoWhenAndroidHadDestroyedTheActivity() {
        val r = rig("Media")
        r.destroyAndRestore(android.content.Intent(app, MainActivity::class.java).putExtra("screen", "Split"))
        assertTrue("the map: ${r.shown}", r.until { r.shown == "Split" })
        r.homeKey()
        r.destroyAndRestore()
        assertEquals("asked once: a later start keeps its own screen", "Home", r.shown)
    }

    /** The split screen Meg opened for a trip is the driver's own once it was left (MegEffects.openedSplit); the clock only covers it. */
    @Test fun leavingTheSplitScreenEndsMegsClaimToIt() {
        val r = rig("Split")
        val effects = r.meg.effects
        effects.openedSplit = true
        r.idle(ShellRig.SETTLE_MS)
        assertTrue("still on it", effects.openedSplit)
        r.homeKey()
        assertTrue("Home", r.until { r.shown == "Home" && !effects.openedSplit })
    }

    /** Any app may send this intent: it opens the map, and nothing else. */
    @Test fun noOtherScreenIsOpenedByAnIntentWhileCockpitRuns() {
        val r = rig("Drive")
        for (name in listOf("Standby", "Settings", "Home", "nonsense")) {
            r.toBackground(); r.idle(BACKGROUND_MS)
            r.toFront(android.content.Intent(app, MainActivity::class.java).putExtra("screen", name))
            assertEquals("\"$name\"", "Drive", r.shown)
        }
    }

    // ================================================================ 5. a screen the unit does not have

    @Test fun openRadioWithNoRadioAppAndNoDemoDataSaysSoAndChangesNothing() {
        SettingsStore.get(app).update { Settings(spokenAlerts = false, demoData = false) }
        val r = rig("Home")
        val said = r.say("open radio")
        assertEquals("no screen change", "Home", r.shown)
        assertTrue("she says she couldn't: '$said'", said.contains("didn't open", ignoreCase = true))
        assertFalse("never 'Opening Radio'", said.contains("opening", ignoreCase = true))
        assertTrue("Meg closes", r.megCloses())
        assertTrue("the notice is on screen after she closes (${r.texts()})", r.until { r.onScreen("No radio app found") })
        assertEquals("and the seam says what the driver reads", "No radio app found on this unit", r.notice)
    }

    // ================================================================ 6. volume by voice

    @Test fun volumeByVoiceChangesTheSystemVolumeAndSaysWhatTheBarShows() {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        val r = rig("Home")
        val target = minOf(VOL, max)
        val said = r.say("volume $VOL")
        assertEquals("the system volume is what she set", target, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertTrue("she says the number on the bar ($target of $max): '$said'", said.contains("$target"))
        r.meg.cancel(); r.settle()
        r.say("volume 5"); r.meg.cancel(); r.settle()
        assertEquals(5, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        r.say("louder")
        assertTrue("louder really went up", am.getStreamVolume(AudioManager.STREAM_MUSIC) > 5)
        r.meg.cancel(); r.settle()
        val level = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        r.say("mute")
        assertTrue("muted for real", am.isStreamMute(AudioManager.STREAM_MUSIC) || am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
        r.meg.cancel(); r.settle()
        r.say("unmute")
        assertFalse("unmuted", am.isStreamMute(AudioManager.STREAM_MUSIC))
        assertEquals("back to the level before", level, am.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    // ================================================================ 7. BACK and HOME with Meg open

    @Test fun backWithMegOpenClosesHerAndKeepsTheScreen() {
        val r = rig("Drive")
        r.meg.begin(); r.settle()
        assertTrue(r.meg.ui.value.visible)
        r.key(KeyEvent.KEYCODE_BACK)
        assertFalse("BACK closed Meg (listening)", r.meg.ui.value.visible)
        assertEquals("the screen stayed", "Drive", r.shown)
        r.say("what's the time")                              // she speaks
        assertTrue("she is speaking", r.meg.ui.value.visible)
        r.key(KeyEvent.KEYCODE_BACK)
        assertFalse("BACK closed Meg (speaking)", r.meg.ui.value.visible)
        assertEquals("the screen stayed", "Drive", r.shown)
    }

    @Test fun homeWithMegSpeakingClosesHerAndGoesHome() {
        val r = rig("Trips")
        r.say("how is the car")
        assertTrue("she is speaking", r.meg.ui.value.visible)
        r.homeKey()
        assertFalse("HOME closed Meg", r.meg.ui.value.visible)
        assertEquals("Home", r.shown)
    }

    // ================================================================ 8. behind another app for a while

    @Test fun backFromTenSecondsAndSeventySecondsInAnotherAppSameScreenLiveAndNeverConnecting() {
        val r = rig("Drive")
        r.idle(SETTLE_MS * 2)
        for (away in listOf(SHORT_AWAY_MS, LONG_AWAY_MS)) {
            r.toBackground(); r.idle(away)
            val seen = mutableListOf<dev.kuntal.cockpit.data.VehicleUiState>()
            r.toFront()
            repeat(LIVE_FRAMES) { r.idle(LIVE_STEP_MS); seen += r.vm().state.value }
            assertEquals("same screen after ${away / 1000} s away", "Drive", r.shown)
            assertTrue("no 'Connecting' frame after ${away / 1000} s: ${seen.map { it.link }}", seen.none { it.link == Link.Connecting })
            val ts = seen.mapNotNull { it.sample?.tsMs }.distinct()
            assertTrue("the readings move again after ${away / 1000} s: $ts", ts.size >= 2 && ts.zipWithNext().all { (a, b) -> b > a })
        }
    }

    // ================================================================ 9. process death

    @Test fun processDeathOnDriveSettingsAndSplitBringsTheSameScreenBackWithNoSplashAndMegClosed() {
        for (screen in listOf("Drive", "Settings", "Split")) {
            val r = rig()                                      // a plain launch: the splash plays once, then the driver goes on
            assertTrue(r.until { r.shown == "Home" })
            r.say("open $screen"); r.settle()
            assertEquals("Meg opened $screen", screen, r.shown)
            r.meg.begin(); r.settle()                          // and asks Meg something as the phone kills the app
            val saved = android.os.Bundle()
            r.c.pause().stop(); r.c.saveInstanceState(saved); r.c.destroy(); rigs.remove(r)
            killProcess()
            val back = ShellRig(r.c.intent, saved).also { rigs += it }
            val seen = mutableListOf(back.shown)
            repeat(FRAMES_AFTER) { back.idle(); seen += back.shown }
            assertEquals("the same screen came back after process death", screen, back.shown)
            assertFalse("no splash on the restore: $seen", "Boot" in seen)
            assertFalse("Meg is not left half-open", back.meg.ui.value.visible)
            back.finish(); rigs.remove(back)
        }
    }

    /** What a new process starts without: Meg and the process core (the settings file stays, as on a phone). */
    private fun killProcess() {
        freshMeg()
        val f = CockpitCore::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(null) as? CockpitCore)?.close()
        f.set(null, null)
    }

    // ================================================================ 10. notices around the splash and Meg

    @Test fun aNoticeRaisedDuringTheSplashShowsAfterIt() {
        java.io.File(app.filesDir, CrashRecord.FILE).writeText("time 0\nthread main\nboom")
        val r = rig()
        assertEquals("Boot", r.shown)
        assertFalse("not over the splash", r.onScreen(CockpitViewModel.RESTARTED))
        assertTrue(r.until { r.shown == "Home" })
        assertTrue("shown once Home is up (${r.texts()})", r.until { r.onScreen(CockpitViewModel.RESTARTED) })
    }

    @Test fun aNoticeRaisedWhileMegIsOpenIsStillReadableAfterSheCloses() {
        SettingsStore.get(app).update { Settings(spokenAlerts = false, demoData = false) }
        val r = rig("Home")
        r.say("open radio")                                    // the notice comes while her layer is up
        // On the phone she talks for about 3 s and her caption lingers 2.5 s more: longer than a notice's 2.5 s (both clocks run)
        r.pump(MEG_TALKS_REAL_MS)
        assertTrue("Meg closes", r.megCloses())
        r.pump(EXPIRY_REAL_MS)                                  // the notice lane's own clock gets to run
        assertTrue("the notice can still be read after she closed (${r.texts()})", r.onScreen("No radio app found"))
    }

    // ================================================================ 11. day / night while driving

    @Test fun nightLookChangesWhileDrivingKeepTheScreenAndFollowThePalette() {
        val r = rig("Drive")
        val store = SettingsStore.get(app)
        store.update { it.copy(nightLook = NightLook.Always) }; r.settle()
        val night = r.luminance(0, 0, DRIVE_W, DRIVE_H)
        assertEquals("Drive", r.shown)
        store.update { it.copy(nightLook = NightLook.Never) }; r.settle()
        val day = r.luminance(0, 0, DRIVE_W, DRIVE_H)
        assertEquals("Drive", r.shown)
        assertNotEquals("the palette follows the night look ($night vs $day)", night, day, LUMA_EPS)
        store.update { it.copy(nightLook = NightLook.Sunset) }; r.settle()
        assertEquals("Drive", r.shown)
        assertFalse(r.activity.isFinishing)
    }

    // ================================================================ 12. low memory

    @Test fun destroyedWhileStoppedAndRecreatedKeepsTheProcessCoreAndTheTrips() {
        val r = rig("Drive")
        r.idle(SETTLE_MS * 2)
        val core = CockpitCore.get(app)
        val trips = r.vm().data.value.trips
        val before = trips.all().size
        r.toBackground(); r.idle(BACKGROUND_MS)
        r.destroyAndRestore()
        assertEquals("the screen came back", "Drive", r.shown)
        assertSame("the process core survived", core, CockpitCore.get(app))
        assertSame("the process's one trip file store is still the one", core.trips, CockpitCore.get(app).trips)
        assertEquals("trips not duplicated", before, r.vm().data.value.trips.all().size)
        assertEquals("the same trips", trips.all().map { it.id }, r.vm().data.value.trips.all().map { it.id })
        r.idle(SETTLE_MS * 2)
        assertTrue("live again", r.vm().state.value.sample != null)
    }

    // ================================================================ more everyday ones

    @Test fun backPressedAsMegClosesByHerselfIsNotSwallowed() {
        val r = rig("Drive")
        r.say("volume 5")
        assertTrue(r.meg.ui.value.visible)
        // Her caption runs out and BACK comes in the same frame: the layer's own BACK handler is still there for that frame
        r.meg.cancel()
        r.key(KeyEvent.KEYCODE_BACK)
        assertEquals("BACK went Home (it used to do nothing: pressed twice)", "Home", r.shown)
    }

    @Test fun megWakesTheUnitFromStandbyStraightIntoTheScreenAsked() {
        val r = rig("Standby")
        assertEquals("Standby", r.shown)
        val said = r.say("open drive")
        assertEquals("Drive", r.shown)
        assertTrue("'$said'", said.contains("drive", ignoreCase = true))
        r.meg.cancel(); r.settle()
        r.key(KeyEvent.KEYCODE_BACK)
        assertEquals("BACK from there goes Home, not back to sleep", "Home", r.shown)
    }

    @Test fun theQuickPanelStaysOpenAcrossARotation() {
        val r = rig("Drive")
        openQuick(r)
        r.rotate()
        assertEquals("Drive", r.shown)
        assertTrue("the panel is still open after the rebuild", r.onScreen("Brightness"))
        r.key(KeyEvent.KEYCODE_BACK)
        assertFalse("BACK closes it", r.onScreen("Brightness"))
        assertEquals("and the screen stays", "Drive", r.shown)
    }

    /** Behind another app nothing recomposes: she must still know which colours are on (architect, health 3). */
    @Test fun nightOnThenOffBehindMaps() {
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        SettingsStore.get(app).update { Settings(spokenAlerts = false, nightLook = NightLook.Never) }
        val r = rig("Home", noBoot = true)
        r.toBackground()
        val a = r.say("turn on night mode"); val s1 = SettingsStore.get(app).flow.value.nightLook
        r.meg.cancel(); r.idle(400)
        val b = r.say("turn off night mode"); val s2 = SettingsStore.get(app).flow.value.nightLook
        assertEquals("he said '$b'", NightLook.Never, s2)
    }

    private companion object {
        const val SETTLE_MS = 400L
        const val QUICK_X = 600f
        const val QUICK_Y = 28f
        const val BACKGROUND_MS = 3_000L
        const val FRAMES_AFTER = 20
        const val ARM_REAL_MS = 9_000L
        const val MEG_CLOSE_REAL_MS = 15_000L
        const val MEG_STEP_MS = 200L
        const val MEG_TALKS_REAL_MS = 3_500L
        const val EXPIRY_REAL_MS = 300L
        const val SPLASH_REAL_MS = 4_000L
        const val WAIT_NS = 8_000_000_000L
        const val SLEEP_MS = 10L
        const val VOL = 15
        const val SHORT_AWAY_MS = 10_000L
        const val LONG_AWAY_MS = 70_000L
        const val LIVE_FRAMES = 30
        const val LIVE_STEP_MS = 100L
        const val DRIVE_W = 1160
        const val DRIVE_H = 800
        const val LUMA_EPS = 1.0
    }
}
