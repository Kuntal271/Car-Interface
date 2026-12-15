package dev.kuntal.cockpit.ui.screens

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Home's own taps, on the 1280 x 800 design grid (PM round 1: #3 transport, #15 missing app, #18 Edit Home, #1 Radio). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {
    private val actions = mutableListOf<HomeAction>()
    private val calls = mutableListOf<String>()
    private var ctl: ActivityController<ComponentActivity>? = null

    private fun host(content: HomeContent, settings: Settings = Settings(), pair: (() -> Unit)? = null) {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl = c
        val s = mutableStateOf(VehicleUiState())
        c.get().setContent {
            DesignCanvas {
                CompositionLocalProvider(LocalSettings provides settings) {
                    HomeScreen(
                        s, content, { actions += it },
                        onPrev = { calls += "prev" }, onPlayPause = { calls += "play" }, onNext = { calls += "next" }, onSplitPair = pair,
                    )
                }
            }
        }
        idle()
    }

    @org.junit.Before fun setUp() = dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave it asleep

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy(); idle(16) }      // idle after destroy, or the next test's activity wedges

    private fun idle(ms: Long = 300) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    /** Lets the app lookup (a real background thread) finish and its answer reach the main thread. */
    private fun settle() = repeat(20) { Thread.sleep(20); idle(50); ctl!!.get().window.decorView.let { v -> v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(64, 40, android.graphics.Bitmap.Config.ARGB_8888))) } }

    private fun tap(x: Float, y: Float) {
        val root = ctl!!.get().window.decorView
        val s = min(root.width / 1280f, root.height / 800f)
        val px = (root.width - 1280 * s) / 2f + x * s; val py = (root.height - 800 * s) / 2f + y * s
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0).also { root.dispatchTouchEvent(it); it.recycle() }
        idle(60)
        MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, px, py, 0).also { root.dispatchTouchEvent(it); it.recycle() }
        idle()
    }

    @Test fun withNothingPlayingTheTransportOpensMedia() {
        host(HomeContent.EMPTY)
        tap(391f, 382f); tap(510f, 382f); tap(630f, 382f)
        assertEquals("no transport tap is a no-op", List(3) { HomeAction.Go(Dest.Media) }, actions)
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun withATrackTheTransportDrivesTheSource() {
        host(HomeContent.EMPTY.copy(media = NowPlaying("Song", "Artist", "", "Bluetooth audio", 10, 200, playing = true)))
        tap(391f, 382f); tap(510f, 382f); tap(630f, 382f)
        assertEquals(listOf("prev", "play", "next"), calls)
        assertEquals(emptyList<HomeAction>(), actions)
    }

    // The gap between the tiles (bottom 624) and the shortcuts (top 666) is 42 px: the target takes all of it, 200 wide (design r1 #11).
    @Test fun editHomeTakesTheWholeGapAndDoesNotReachTheShortcuts() {
        host(HomeContent.EMPTY)
        tap(510f, 627f); tap(700f, 663f)
        assertEquals(List(2) { HomeAction.Edit }, actions)
        actions.clear()
        tap(640f, 700f)                                   // the fifth shortcut just below it
        assertEquals(1, actions.size)
        assertEquals(false, actions[0] == HomeAction.Edit)
    }

    @Test fun theRadioTileFollowsTheDemoSetting() {
        host(HomeContent.EMPTY, Settings(demoData = true))
        tap(365f, 540f)
        assertEquals(listOf<HomeAction>(HomeAction.Go(Dest.RadioDemo)), actions)
    }

    @Test fun anUninstalledShortcutOpensSettingsHomeInsteadOfFailing() {
        host(HomeContent.EMPTY, Settings(home = HomeLayout().withLink(0, "app:com.example.gone")))
        assertEquals(null, appLabel(ctl!!.get(), "com.example.gone"))
        settle()
        tap(87f, 720f)
        assertEquals(listOf<HomeAction>(HomeAction.Edit), actions)
    }

    @Test fun anInstalledShortcutOpensTheApp() {
        val app = ApplicationInfo().apply { packageName = "com.example.music"; name = "Music"; nonLocalizedLabel = "Music Box" }
        shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().packageManager)
            .installPackage(PackageInfo().apply { packageName = app.packageName; applicationInfo = app })
        host(HomeContent.EMPTY, Settings(home = HomeLayout().withLink(0, "app:com.example.music")))
        settle()
        assertEquals("Music Box", appLabel(ctl!!.get(), "com.example.music"))
        tap(87f, 720f)
        assertEquals(listOf<HomeAction>(HomeAction.OpenApp("com.example.music")), actions)
    }

    @Test fun sideBySideOpensTheSavedPairAndOtherwiseApps() {
        val home = HomeLayout().withTile(0, HomeTile.SideBySide).withLink(1, "SideBySide")
        host(HomeContent.EMPTY, Settings(home = home), pair = { calls += "pair" })
        tap(134f, 540f); tap(225f, 720f)                  // the tile, the shortcut
        assertEquals(listOf("pair", "pair"), calls)
        assertEquals(emptyList<HomeAction>(), actions)
    }

    @Test fun sideBySideWithoutAPairHandlerOpensApps() {
        host(HomeContent.EMPTY, Settings(home = HomeLayout().withTile(0, HomeTile.SideBySide)))
        tap(134f, 540f)
        assertEquals(listOf<HomeAction>(HomeAction.Go(Dest.Apps)), actions)
    }
}
