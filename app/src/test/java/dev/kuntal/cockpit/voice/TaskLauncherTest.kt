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
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AppWindow
import dev.kuntal.cockpit.voice.android.Handoff
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.Did
import dev.kuntal.cockpit.voice.android.message
import dev.kuntal.cockpit.voice.android.whatsApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * TaskLauncher's hand-offs and fallbacks against Robolectric's package manager (SDK 30). Robolectric is told to refuse activities
 * nothing declares (checkActivities), so a missing app behaves as on the unit: ActivityNotFoundException.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
class TaskLauncherTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val pm get() = shadowOf(app.packageManager)
    private var windowOn = false
    /** Every launch attempt: the intent and the options it went with. */
    private val attempts = mutableListOf<Pair<Intent, Bundle?>>()
    /** How many launches that carry window options the "system" refuses before it accepts one. */
    private var refuseOptions = 0

    private val launcher by lazy {
        TaskLauncher(app, windowed = { windowOn }) { i, opts ->
            attempts += i to opts
            if (opts != null && refuseOptions-- > 0) throw IllegalArgumentException("windowing mode not supported")
            app.startActivity(i, opts)
        }
    }

    @Before fun setUp() {
        shadowOf(app).checkActivities(true)
    }

    private fun installs(intent: Intent, pkg: String, cls: String = "$pkg.Main") {
        val ri = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg; name = cls; exported = true
                applicationInfo = ApplicationInfo().apply { packageName = pkg }
            }
        }
        pm.addResolveInfoForIntent(intent, ri)
        pm.addActivityIfNotPresent(ComponentName(pkg, cls))
    }

    private fun browser() {
        installs(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=lofi%20beats")), "org.browser")
        installs(Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=lofi%20beats")), "org.browser")
    }

    private fun youTube() = installs(Intent(Intent.ACTION_SEARCH).setPackage(TaskLauncher.YOUTUBE), TaskLauncher.YOUTUBE)

    private fun freeformOn() = Settings.Global.putInt(app.contentResolver, "enable_freeform_support", 1)

    private fun expectedBounds(): Rect {
        val size = Point()
        @Suppress("DEPRECATION")
        app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size)
        val b = requireNotNull(AppWindow.contentBounds(size.x, size.y))
        return Rect(b.left, b.top, b.right, b.bottom)
    }

    @Suppress("DEPRECATION")
    private fun Bundle.launchBounds(): Rect? = getParcelable("android:activity.launchBounds")

    @Test fun youTubeMissingOpensTheWebSearchAndNeedsATap() {
        browser()
        assertEquals(Handoff.NeedsTap, launcher.youTubeSearch("lofi beats"))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://www.youtube.com/results?search_query=lofi%20beats", started.dataString)
    }

    @Test fun nothingThatOpensEitherIsNoApp() {
        assertEquals(Handoff.NoApp, launcher.youTubeSearch("lofi beats"))
        assertEquals(Handoff.NoApp, launcher.playFromSearch("lofi beats", TaskLauncher.YOUTUBE_MUSIC))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun youTubeInstalledGetsItsOwnSearch() {
        youTube()
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SEARCH, started.action)
        assertEquals(TaskLauncher.YOUTUBE, started.`package`)
        assertEquals("lofi beats", started.getStringExtra("query"))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun youTubeMusicMissingFallsBackToItsWebSearch() {
        browser()
        assertEquals(Handoff.NeedsTap, launcher.playFromSearch("lofi beats", TaskLauncher.YOUTUBE_MUSIC))
        assertEquals("https://music.youtube.com/search?q=lofi%20beats", shadowOf(app).nextStartedActivity.dataString)
    }

    @Test fun withFreeformAndTheSettingOnItOpensInTheContentArea() {
        youTube(); freeformOn(); windowOn = true
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        val opts = attempts.single().second
        assertNotNull("the window options were not passed", opts)
        assertTrue("no freeform windowing mode", opts!!.keySet().any { it.contains("windowingMode", ignoreCase = true) })
        assertEquals(expectedBounds(), opts!!.launchBounds())
    }

    @Test fun withoutFreeformSupportItIsThePlainLaunch() {
        youTube(); windowOn = true                  // the setting alone is not enough
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        assertNull(attempts.single().second)
    }

    private fun Bundle.mode() = keySet().single { it.contains("windowingMode", ignoreCase = true) }.let { getInt(it) }

    @Test fun withTheSettingOffItIsFullScreenEvenIfTheAppWasLastInAWindow() {
        youTube(); freeformOn(); windowOn = false
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        val opts = requireNotNull(attempts.single().second)
        assertEquals("full screen is asked for", 1, opts.mode())
        assertNull(opts.launchBounds())
    }

    /** The owner's bug: "play …" opened YouTube Music in a pop-up over the whole of Cockpit, Meg included. */
    @Test fun aSongNeverOpensInAWindowWhateverTheSettingSays() {
        val play = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(TaskLauncher.YOUTUBE_MUSIC)
        installs(play, TaskLauncher.YOUTUBE_MUSIC); freeformOn(); windowOn = true
        assertEquals(Handoff.Done, launcher.playFromSearch("kesariya", TaskLauncher.YOUTUBE_MUSIC))
        val opts = requireNotNull(attempts.single().second)
        assertEquals(1, opts.mode())
        assertNull(opts.launchBounds())
    }

    @Test fun aSystemThatRefusesFullScreenOptionsStillPlaysTheSong() {
        val play = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(TaskLauncher.YOUTUBE_MUSIC)
        installs(play, TaskLauncher.YOUTUBE_MUSIC); freeformOn(); refuseOptions = 1
        assertEquals(Handoff.Done, launcher.playFromSearch("kesariya", TaskLauncher.YOUTUBE_MUSIC))
        assertEquals(2, attempts.size)
        assertNull(attempts[1].second)
    }

    @Test fun aSystemThatRefusesTheFreeformModeStillGetsTheBounds() {
        youTube(); freeformOn(); windowOn = true; refuseOptions = 1
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        assertEquals(2, attempts.size)
        assertEquals(expectedBounds(), attempts[1].second!!.launchBounds())
    }

    @Test fun aSystemThatRefusesTheWindowGetsTheFullScreenLaunch() {
        youTube(); freeformOn(); windowOn = true; refuseOptions = Int.MAX_VALUE
        assertEquals(Handoff.Done, launcher.youTubeSearch("lofi beats"))
        assertEquals(3, attempts.size)                 // bounds + freeform mode, bounds alone, then full screen
        assertNotNull(attempts[0].second); assertNotNull(attempts[1].second); assertNull(attempts[2].second)
        assertEquals(TaskLauncher.YOUTUBE, shadowOf(app).nextStartedActivity.`package`)
    }

    @Test fun aMissingAppInTheWindowPathIsNotRetriedFullScreen() {
        browser(); freeformOn(); windowOn = true
        assertEquals(Handoff.NeedsTap, launcher.youTubeSearch("lofi beats"))     // ActivityNotFound in the window, then the web page
        assertNotNull(attempts[0].second)
        assertEquals(2, attempts.size)
        assertEquals(Intent.ACTION_VIEW, attempts[1].first.action)
    }

    @Test fun aStarterThatThrowsSecurityExceptionNeverCrashes() {
        val hostile = TaskLauncher(app, windowed = { true }) { _, _ -> throw SecurityException("not allowed") }
        assertEquals(Handoff.NoApp, hostile.youTubeSearch("x"))
        assertEquals(Handoff.NoApp, hostile.playFromSearch("x", TaskLauncher.YOUTUBE_MUSIC))
        assertFalse(hostile.openStore(TaskLauncher.YOUTUBE_MUSIC))
    }

    @Test fun showAppNeedsTheAppAndBringsItsLauncherEntry() {
        assertFalse(launcher.showApp(TaskLauncher.YOUTUBE_MUSIC))
        assertFalse(launcher.isInstalled(TaskLauncher.YOUTUBE_MUSIC))
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(TaskLauncher.YOUTUBE_MUSIC)
        installs(main, TaskLauncher.YOUTUBE_MUSIC)
        assertTrue(launcher.isInstalled(TaskLauncher.YOUTUBE_MUSIC))
        assertTrue(launcher.showApp(TaskLauncher.YOUTUBE_MUSIC))
        assertEquals(TaskLauncher.YOUTUBE_MUSIC, shadowOf(app).nextStartedActivity.component?.packageName)
    }

    @Test fun theStorePageFallsBackToTheWeb() {
        val web = "https://play.google.com/store/apps/details?id=${TaskLauncher.YOUTUBE_MUSIC}"
        installs(Intent(Intent.ACTION_VIEW, Uri.parse(web)), "org.browser")
        assertTrue(launcher.openStore(TaskLauncher.YOUTUBE_MUSIC))
        assertEquals(web, shadowOf(app).nextStartedActivity.dataString)
        val market = "market://details?id=${TaskLauncher.YOUTUBE_MUSIC}"
        installs(Intent(Intent.ACTION_VIEW, Uri.parse(market)), "com.android.vending")
        assertTrue(launcher.openStore(TaskLauncher.YOUTUBE_MUSIC))
        assertEquals(market, shadowOf(app).nextStartedActivity.dataString)
    }

    /** FINDINGS (Platform): in the background Android drops the start silently; she must not say it worked. */
    @Test fun inTheBackgroundAHandOffIsBlockedNotDone() {
        val background = TaskLauncher(app, windowed = { false }, canStartUi = { false }) { i, opts -> attempts += i to opts; app.startActivity(i, opts) }
        org.junit.Assert.assertEquals(Handoff.Blocked, background.openUrl("https://maps.google.com", "com.google.android.apps.maps", null))
        org.junit.Assert.assertEquals(Handoff.Blocked, background.youTubeSearch("lofi"))
        org.junit.Assert.assertEquals(Handoff.Blocked, background.playFromSearch("arijit", TaskLauncher.YOUTUBE_MUSIC))
        org.junit.Assert.assertEquals(Handoff.Blocked, background.message("9845012345", "on my way"))
        org.junit.Assert.assertTrue("nothing was started", attempts.isEmpty())
    }

    /** WhatsApp's own link with its package named: no browser ever sees the number, also when WhatsApp cannot open. */
    @Test fun whatsAppOpensTheChatInItsOwnAppOrNotAtAll() {
        val say = dev.kuntal.cockpit.voice.core.Replies(dev.kuntal.cockpit.voice.core.Lang.En)
        val chat = dev.kuntal.cockpit.voice.core.WhatsAppChat("98450 11111", "I'm late & sorry.", "com.whatsapp")
        installs(Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send")), "org.browser")
        assertTrue(launcher.whatsApp(app, chat, say) is Did.Failed)
        assertTrue("only WhatsApp was asked", attempts.isNotEmpty() && attempts.all { it.first.`package` == "com.whatsapp" })
        assertNull(shadowOf(app).nextStartedActivity)

        val link = "whatsapp://send?phone=919845011111&text=I'm%20late%20%26%20sorry."
        installs(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage("com.whatsapp"), "com.whatsapp")
        assertEquals(Did.Done, launcher.whatsApp(app, chat, say))
        shadowOf(app).nextStartedActivity.let { assertEquals("com.whatsapp", it.`package`); assertEquals(link, it.dataString) }

        shadowOf(app.getSystemService(android.telephony.TelephonyManager::class.java)).setSimCountryIso("gb")
        attempts.clear()
        launcher.whatsApp(app, chat.copy(number = "07400 123456"), say)
        assertEquals("447400123456", attempts.first().first.dataString!!.substringAfter("phone=").substringBefore('&'))
        attempts.clear()
        assertTrue("a service number has no chat", launcher.whatsApp(app, chat.copy(number = "139"), say) is Did.Failed)
        assertTrue(attempts.isEmpty())
    }
}
