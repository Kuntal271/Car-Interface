package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.NavStore
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import dev.kuntal.cockpit.ui.screens.SplitHost
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaSessionManager

/** Findings 1, 2, 5 and 11 of docs/teams/findings/drive.md: the shell's part of the everyday drives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekShellTest : DriveWeekRig() {
    private fun access(on: Boolean) = shadowOf(app.getSystemService(NotificationManager::class.java))
        .setNotificationListenerAccessGranted(ComponentName(app, MediaListener::class.java), on)

    @Before fun clean() { ShadowMediaSessionManager.reset(); cleanRecords() }
    @After fun quiet() = ShadowMediaSessionManager.reset()

    @Test fun standbyNeverCoversARouteBeingGuided() {
        settings { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }      // no adapter answers: the GPS alone knows the car moves
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        repeat(12) { d.settle(30_000); fix(40f) }                              // six minutes at 40 km/h, no hand on the screen
        d.waitReal(LOOP_REAL_MS) { fix(40f); !d.has("Turn left onto 100 Feet Road") }
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertTrue("the clock covers the next turn: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
    }

    @Test fun afterAPowerCutTheDriveGoesOnByItself() {
        gpsOn()
        // what OpenNav left on disk a minute before the power went
        NavStore(app.getSharedPreferences("opennav", Context.MODE_PRIVATE)) { System.currentTimeMillis() - 60_000 }.save(SplitHost.TO)
        val d = drive("Home")                                                  // the unit boots to Home
        repeat(5) { fix(50f); d.settle(1_000) }
        val told = d.texts().any { "Toit" in it }
        val on = gps.locationUpdateListeners.isNotEmpty()
        assertTrue("the drive to Toit is neither resumed (GPS on: $on) nor offered: ${d.texts()}", told || on)
    }

    /** Android stops asking after two refusals: it answers "no" at once, with no dialog. The driver comes back the next day and taps. */
    @Test fun locationRefusedForGoodTheTapStillLeadsSomewhere() {
        lite()
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Tap to allow location") })
        d.tap("Tap to allow location")
        val ask = checkNotNull(shadowOf(d.m.activity).lastRequestedPermission)
        val no = IntArray(ask.requestedPermissions.size) { PackageManager.PERMISSION_DENIED }
        d.m.activity.onRequestPermissionsResult(ask.requestCode, ask.requestedPermissions, no)      // no dialog was shown
        d.settle(1_000)
        val settings = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        assertTrue("the tap did nothing the driver can see: ${d.texts()}", settings || d.texts().any { "Settings" in it && "ocation" in it })
    }

    /** The button says YouTube Music; the unit has another music app as its default player. */
    @Test fun openYouTubeMusicOpensYouTubeMusic() {
        access(true)
        YtmFixtures.install(app, YtmFixtures.YTM, "YouTube Music")
        val main = ComponentName(YtmFixtures.YTM, "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val d = drive("Split")
        assertTrue("${d.texts()}", d.waitFor { d.has("Open YouTube Music") })
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        d.tap("Open YouTube Music")
        val started = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue("opened $started", started.any { it.`package` == YtmFixtures.YTM || it.component?.packageName == YtmFixtures.YTM })
    }

    private companion object { const val LOOP_REAL_MS = 12_500L }
}
