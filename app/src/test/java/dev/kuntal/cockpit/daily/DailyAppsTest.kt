package dev.kuntal.cockpit.daily

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.InstalledApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Everyday journey 16 (docs/teams/home-daily.md): Apps. An installed app opens from its tile (the intent really goes out), joins the
 * recents, a launch that cannot happen says so truly, and Side by side opens the pair or says why not, matching what was started.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyAppsTest : DailyBase() {

    @Test fun anAppOpensFromItsTileAndJoinsTheRecents() {
        install(MUSIC, "Music Box"); install(MAPS, "Maps Pro")
        val d = drive("Apps")
        assertTrue("the installed apps are listed: ${d.texts()}", d.waitFor { d.has("Music Box") && d.has("Maps Pro") })
        assertFalse("nothing is recent yet", d.has("Recent"))
        drainStarted()
        d.tap("Music Box")
        val started = shadowOf(app).nextStartedActivity
        assertEquals("the tile opened the app's own activity", ComponentName(MUSIC, "$MUSIC.Main"), started?.component)
        assertEquals("it joined the recents", MUSIC, InstalledApps.recents(app).firstOrNull())
        assertTrue("the Apps screen marks it recent: ${d.texts()}", d.waitFor { d.has("Recent") })
        assertFalse("no notice said it failed", d.texts().any { it.startsWith("Couldn't open") })
        d.m.stopStart()                                           // back from the app
        assertTrue("still on Apps after coming back", d.has("Music Box") && d.has("Recent"))
    }

    @Test fun anAppThatCannotBeOpenedSaysSoTruly() {
        install(MUSIC, "Music Box")
        val d = drive("Apps")
        assertTrue(d.waitFor { d.has("Music Box") })
        shadowOf(app.packageManager).removePackage(MUSIC)       // removed while the list is on screen
        shadowOf(app).checkActivities(true)
        drainStarted()
        d.tap("Music Box", settle = MonkeyHarness.FRAME_MS * 2)
        assertTrue("the notice says it could not open: ${d.texts()}", d.waitFor { d.has("Couldn't open Music Box") })
        assertEquals("and truly nothing was started", null, shadowOf(app).nextStartedActivity?.takeIf { it.action != PERMISSIONS })
        assertFalse("it did not join the recents", MUSIC in InstalledApps.recents(app))
    }

    @Test fun sideBySideOpensThePairOrSaysWhyNotAndWhatItSaysIsWhatHappened() {
        install(MUSIC, "Music Box"); install(MAPS, "Maps Pro")
        val d = drive("Apps")
        assertTrue(d.waitFor { d.has("Music Box") && d.has("Maps Pro") })
        d.tap("Side by side")
        assertTrue("it asks for the left app: ${d.texts()}", d.has("Pick the left app") || d.has("or pick two"))
        d.tap("Music Box")
        assertTrue("then for the right one: ${d.texts()}", d.has("Now pick the right app") && d.has("Left: Music Box"))
        drainStarted()
        d.tap("Maps Pro", settle = MonkeyHarness.FRAME_MS * 2)
        val started = generateSequence { shadowOf(app).nextStartedActivity }.filter { it.action != PERMISSIONS }
            .mapNotNull { it.component?.packageName ?: it.`package` }.toList()
        d.waitFor(MonkeyHarness.SETTLE_MS) { false }
        val said = d.texts().firstOrNull { "side by side" in it || "Pick two" in it || "installed" in it || " on the left" in it }
        when {
            said == null -> assertEquals("no notice: the pair opened in two windows", setOf(MUSIC, MAPS), started.toSet())
            "I've asked Android" in said -> assertEquals("\"$said\": both apps were really started", setOf(MUSIC, MAPS), started.toSet())
            else -> assertTrue("\"$said\": then nothing should claim to have opened: $started", started.size < 2)
        }
        if (started.toSet() == setOf(MUSIC, MAPS)) assertEquals("the pair is kept for next time", MUSIC to MAPS, stored.splitLeft to stored.splitRight)
        assertFalse("the picking hint went away", d.has("Now pick the right app"))
    }

    // ------------------------------------------------------------------ helpers

    private fun drainStarted() { while (shadowOf(app).nextStartedActivity != null) Unit }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai })
        val c = ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private companion object {
        const val MUSIC = "com.example.music"
        const val MAPS = "com.example.maps"
        const val PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"
    }
}
