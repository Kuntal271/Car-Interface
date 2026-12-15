package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.TripRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioManager
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.ZoneId

/**
 * QA breaker #2, round 1 (team home): hostile inputs for the shell helpers that talk to Android (SystemVolume, InstalledApps,
 * TripExport). Failing tests are real breaks (see the QA report); the passing ones pin attacks that did not break anything.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class ShellHostileTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val am get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // ---- SystemVolume ----

    @Test fun volumeClampsEverythingIntoRange() {                    // did not break
        shadowOf(am).setStreamMaxVolume(0)
        val zero = SystemVolume(am, frozen = false)
        assertEquals(1, zero.max)
        shadowOf(am).setStreamMaxVolume(15)
        val v = SystemVolume(am, frozen = false)
        v.set(Int.MAX_VALUE); assertEquals(15, v.level.value); assertEquals(15, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        v.set(Int.MIN_VALUE); assertEquals(0, v.level.value); assertTrue(v.muted)
        v.set(-1); assertEquals(0, v.level.value)
    }

    @Test fun muteFlipsBackToTheLevelBeforeIt() {                      // did not break (on a unit with a real stream mute)
        shadowOf(am).setStreamMaxVolume(15)
        val v = SystemVolume(am, frozen = false)
        v.set(9)
        repeat(51) { v.toggleMute(restore = 4) }
        assertTrue(v.muted)
        v.setMuted(true); v.setMuted(true); assertTrue(v.muted)
        v.setMuted(false); assertFalse(v.muted); assertEquals(9, v.level.value)
    }

    @Test @Config(sdk = [30], shadows = [NoStreamMute::class])
    fun muteWorksOnAUnitWithoutARealStreamMute() {
        // SystemVolume.kt:42 promises "volume 0 (and back)" where the unit has no real mute, but setMuted(true) only sends ADJUST_MUTE:
        // on a unit that ignores it the level stays where it was, muted stays false, and the mute button does nothing.
        shadowOf(am).setStreamMaxVolume(15)
        val v = SystemVolume(am, frozen = false)
        v.set(9)
        v.toggleMute(restore = 4)
        assertTrue("mute did nothing: level ${v.level.value}", v.muted)
        v.toggleMute(restore = 4)
        assertFalse(v.muted); assertEquals(9, v.level.value)
    }

    @Test fun withoutAnAudioManagerUnmuteStillBringsTheSoundBack() {
        // No AudioManager (getSystemService returned null): set(0) makes muted true, but setMuted() returns at once on a null
        // manager, so the mute button can never unmute again.
        val v = SystemVolume(null, frozen = false)
        v.set(6); v.set(0)
        assertTrue(v.muted)
        v.toggleMute(restore = 4)
        assertFalse("stuck muted at ${v.level.value}", v.muted)
    }

    // ---- InstalledApps ----

    @Test fun noAppsAtAllIsAnEmptyList() {                              // did not break
        assertEquals(emptyList<AppEntry>(), InstalledApps.query(ctx))
        assertEquals(emptyList<AppEntry>(), InstalledApps.lastQuery)
        assertEquals(null, InstalledApps.icon(ctx, "com.not.there"))
        assertFalse(InstalledApps.launch(ctx, AppEntry("", "com.not.there", "")))
    }

    @Test fun anAppWithTwoLauncherIconsOpensTheOneTapped() {
        // AppsScreen keys tiles by pkg + "/" + activity, so an app with two launcher activities shows two tiles, but launch() asks the
        // package manager for the package's launch intent and ignores AppEntry.activity: both tiles open the first activity.
        val pm = shadowOf(ctx.packageManager)
        val a = ComponentName("com.multi.app", "com.multi.app.Main")
        val b = ComponentName("com.multi.app", "com.multi.app.Second")
        for (c in listOf(a, b)) {
            pm.addActivityIfNotPresent(c)
            pm.addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        val apps = InstalledApps.query(ctx)
        assertEquals(2, apps.count { it.pkg == "com.multi.app" })
        assertTrue(InstalledApps.launch(ctx, AppEntry("Second", b.packageName, b.className)))
        assertEquals(b, shadowOf(ctx).nextStartedActivity?.component)
    }

    @Test fun recentsSurviveADamagedFileAndRepeats() {                  // did not break (duplicates only mark a tile as recent)
        val sp = ctx.getSharedPreferences("cockpit", Context.MODE_PRIVATE)
        sp.edit().putInt("recent_apps", 7).commit()
        assertEquals(emptyList<String>(), InstalledApps.recents(ctx))
        InstalledApps.remember(ctx, "com.gone.app")
        repeat(20) { InstalledApps.remember(ctx, "com.x.y$it") }
        assertEquals(6, InstalledApps.recents(ctx).size)
        assertEquals("com.x.y19", InstalledApps.recents(ctx).first())
    }

    // ---- TripExport ----

    private fun trip(id: Long) = TripRecord(id, id * 60_000, id * 60_000 + 60_000, 1.0, 40.0, 80.0, null, null, emptyList(), emptyList())

    @Test fun twoSavesInTheSameMinuteKeepBothFiles() {
        // fileName() has minute precision: exporting "last week" and then "today" within a minute overwrites the first file, and both
        // notices say "Saved".
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "exports")
        dir.deleteRecursively()
        val z = ZoneId.of("Asia/Kolkata")
        TripExport.save(ctx, listOf(trip(1), trip(2), trip(3)), z)
        TripExport.save(ctx, listOf(trip(9)), z)
        assertEquals(2, dir.listFiles()?.size ?: 0)
    }

    @Test fun aWriteThatFailsHalfwaySaysSo() {                           // did not break
        val uri = Uri.parse("content://dev.test.docs/trips.csv")
        shadowOf(ctx.contentResolver).registerOutputStream(uri, object : OutputStream() {
            override fun write(b: Int) = throw IOException("USB stick pulled out")
        })
        assertEquals("Couldn't save the CSV file there", TripExport.write(ctx, uri, List(5_000) { trip(it.toLong()) }))
    }

    @Test fun aStorageFolderThatCannotBeCreatedSaysSo() {               // did not break
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        File(base, "exports").deleteRecursively(); File(base, "exports").writeText("a file where the folder should be")
        assertEquals("Couldn't save the CSV file", TripExport.save(ctx, listOf(trip(1))))
        File(base, "exports").delete()
    }
}

/** A head unit whose AudioManager ignores ADJUST_MUTE / ADJUST_UNMUTE (the case SystemVolume's volume-0 fallback is for). */
@Implements(AudioManager::class)
class NoStreamMute : ShadowAudioManager() {
    @Implementation
    override fun adjustStreamVolume(streamType: Int, direction: Int, flags: Int) {
        if (direction != AudioManager.ADJUST_MUTE && direction != AudioManager.ADJUST_UNMUTE) super.adjustStreamVolume(streamType, direction, flags)
    }
}
