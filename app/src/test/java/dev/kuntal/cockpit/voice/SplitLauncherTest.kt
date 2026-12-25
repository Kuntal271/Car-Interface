package dev.kuntal.cockpit.voice

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppWindow
import dev.kuntal.cockpit.data.Pane
import dev.kuntal.cockpit.voice.android.FreeformWindow
import dev.kuntal.cockpit.voice.android.SplitLauncher
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.core.SplitOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Two apps side by side: windows where freeform exists, Android's own split screen where not, and Meg finding apps by name. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
class SplitLauncherTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val attempts = mutableListOf<Pair<Intent, Bundle?>>()
    private var refuse = false
    private var kept: Pair<String, String>? = null
    private var last = MAPS to MUSIC
    private var known = emptyList<AppEntry>()

    private val splits by lazy {
        SplitLauncher(
            app, FreeformWindow(app),
            launch = { i, opts ->
                attempts += i to opts
                if (refuse && opts != null) TaskLauncher.Outcome.Refused else TaskLauncher.Outcome.Started
            },
            last = { last }, keep = { l, r -> kept = l to r }, known = { known },
        )
    }

    private fun installs(pkg: String, label: String) {
        val ri = ResolveInfo().apply {
            nonLocalizedLabel = label
            activityInfo = ActivityInfo().apply {
                packageName = pkg; name = "$pkg.Main"; exported = true
                applicationInfo = ApplicationInfo().apply { packageName = pkg }
            }
        }
        val pm = shadowOf(app.packageManager)
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), ri)
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), ri)
        pm.addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
    }

    private fun three() { installs(MAPS, "Maps"); installs(MUSIC, "YouTube Music"); installs(SPOTIFY, "Spotify") }

    private fun freeformOn() = Settings.Global.putInt(app.contentResolver, "enable_freeform_support", 1)

    private fun pane(p: Pane): Rect {
        val size = Point()
        @Suppress("DEPRECATION")
        app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size)
        val b = requireNotNull(AppWindow.pane(requireNotNull(AppWindow.contentBounds(size.x, size.y)), p))
        return Rect(b.left, b.top, b.right, b.bottom)
    }

    @Suppress("DEPRECATION")
    private fun Bundle.bounds(): Rect? = getParcelable("android:activity.launchBounds")

    @Test fun withFreeformTheRightAppOpensFirstThenTheLeftOneEachInItsHalf() {
        three(); freeformOn()
        assertEquals(SplitOutcome.Windows, splits.split(SPOTIFY, MAPS))
        assertEquals(listOf(MAPS, SPOTIFY), attempts.map { it.first.component?.packageName ?: it.first.`package` })
        assertEquals(pane(Pane.Right), attempts[0].second!!.bounds())
        assertEquals(pane(Pane.Left), attempts[1].second!!.bounds())
        assertEquals(SPOTIFY to MAPS, kept)
    }

    @Test fun withoutFreeformAndroidIsAskedForItsSplitScreen() {
        three()
        assertEquals(SplitOutcome.Adjacent, splits.split(MAPS, MUSIC))
        assertNull(attempts[0].second)
        assertTrue(attempts[1].first.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        assertEquals(MAPS to MUSIC, kept)
    }

    @Test fun aRefusedWindowIsReportedAndThePairIsNotKept() {
        three(); freeformOn(); refuse = true
        assertEquals(SplitOutcome.Refused, splits.split(MAPS, MUSIC))
        assertNull(kept)
    }

    @Test fun theSameAppTwiceOrAMissingAppOpensNothing() {
        three()
        assertEquals(SplitOutcome.SameApp, splits.split(MAPS, MAPS))
        assertEquals(SplitOutcome.NoApp, splits.split(MAPS, "org.not.installed"))
        assertTrue(attempts.isEmpty())
    }

    @Test fun megFindsAppsByNameOrUsesTheLastPair() {
        three(); freeformOn()
        val named = splits.open("spotify", "maps")
        assertEquals(SplitOutcome.Windows, named.outcome)
        assertEquals("Spotify" to "Maps", named.left to named.right)
        last = SPOTIFY to MUSIC
        assertEquals("Spotify" to "YouTube Music", splits.open(null, null).let { it.left to it.right })
        val unknown = splits.open("maps", "netflix")
        assertEquals(SplitOutcome.Unknown, unknown.outcome)
        assertEquals("netflix", unknown.unknown)
    }

    /** The list read off the main thread is enough: every app's name was read again on the main thread for each request. */
    @Test fun namesComeFromTheListAlreadyReadAndOnlyAMissReadsItAgain() {
        for (pkg in listOf(MAPS, SPOTIFY)) shadowOf(app.packageManager).apply {      // they open, but the package manager lists none of them
            val main = ComponentName(pkg, "$pkg.Main")
            addActivityIfNotPresent(main)
        }
        known = listOf(AppEntry("Maps", MAPS, "$MAPS.Main"), AppEntry("Spotify", SPOTIFY, "$SPOTIFY.Main"))
        assertEquals("Spotify" to "Maps", splits.open("spotify", "maps").let { it.left to it.right })
        installs(MUSIC, "YouTube Music")                                            // installed since
        assertEquals("Maps" to "YouTube Music", splits.open("maps", "youtube music").let { it.left to it.right })
    }

    private companion object {
        const val MAPS = "com.google.android.apps.maps"
        const val MUSIC = "com.google.android.apps.youtube.music"
        const val SPOTIFY = "com.spotify.music"
    }
}
