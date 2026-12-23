package dev.kuntal.cockpit.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.time.Duration

/**
 * The settings team's everyday journeys in the real app (MainActivity, CockpitApp and its Meg host), from the screen the driver is
 * on: Meg asked by voice (her typed-command hook, the text speech recognition would hand over), Settings tapped, and the app
 * restarted (a fresh store reading the file, as after the process dies). What she says, what the screen shows and what is stored
 * must agree. docs/teams/settings-daily.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SettingsDailyTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = SettingsStore.get(app)
    private val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        InstalledApps::class.java.getDeclaredField("lastQuery").apply { isAccessible = true }.set(InstalledApps, emptyList<Any>())
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false, bootSplash = false, megChat = false) }
        // a warm start: the first start's permission request is behind us (it was the "started activity" otherwise)
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.CALL_PHONE)
        // Meg is a process singleton holding the app it was made with; every test here has a fresh app
        Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { f -> (f.get(Meg) as? dev.kuntal.cockpit.voice.android.MegController)?.shutdown(); f.set(Meg, null) }
    }

    @After fun end() { m?.finish(); Meg.get(app).cancel() }

    private fun open(screen: String, extras: Map<String, Any> = emptyMap()): MonkeyHarness {
        ComposeMain.unstick()
        return MonkeyHarness(0).also { m = it; it.start(screen, extras + mapOf("noboot" to true)) }
    }

    private val text get() = screenText(m!!.activity.window.decorView)

    /** Real time for the planning thread, then the frames; until [done] or a few seconds. */
    private fun settle(done: () -> Boolean) {
        repeat(STEPS) { if (done()) return; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
    }

    /** Says [words] to Meg as recognition would hand them over; returns her caption. */
    private fun say(words: String): String {
        val meg = Meg.get(m!!.activity)
        meg.inject(words)
        settle { meg.ui.value is MegUi.Speaking }
        return (meg.ui.value as? MegUi.Speaking)?.says ?: "(no reply: ${meg.ui.value})"
    }

    /** A fresh store reading the file, as after a restart. */
    private fun restarted(): Settings {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        return SettingsStore.get(app).flow.value
    }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
        val ri = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = ai; nonLocalizedLabel = label }
            nonLocalizedLabel = label
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(launcher, ri)
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), ri)
    }

    // ---- Settings by voice -----------------------------------------------------------------------------------------------------

    @Test fun `open settings from Drive, said with Hey Meg and please`() {
        open("Drive")
        val said = say("Hey Meg open settings please")
        settle { "Theme" in text }
        assertTrue(said, said.startsWith("Opening Settings"))
        assertTrue("Settings shows: $text", "Theme" in text && "Clock" in text)
    }

    @Test fun `wake phrases, said from Home, opens that page, not a route`() {
        open("Home")
        val said = say("go to wake phrases")
        settle { "“Hey Meg”" in text }
        assertEquals("Opening Settings, Wake phrases.", said)
        assertTrue(text.toString(), "“Hey girl”" in text)
    }

    @Test fun `change the theme opens Display, where the theme is`() {
        open("Media")
        val said = say("change the theme")
        settle { "Theme" in text }
        assertEquals("Opening Settings, Display.", said)
        assertTrue("Midnight" in text)
    }

    @Test fun `switch to Midnight theme applies it, says so only then, and a restart keeps it`() {
        open("Home")
        val said = say("umm switch to midnight theme")
        assertEquals("Switched to the Midnight theme.", said)
        assertEquals(ThemeId.Midnight, store.flow.value.theme)
        assertEquals(ThemeId.Midnight, restarted().theme)
    }

    @Test fun `a theme that does not exist changes nothing and says which there are`() {
        open("Home")
        val said = say("switch to purple theme")
        assertEquals(ThemeId.Ford, store.flow.value.theme)
        assertTrue(said, said.contains("no theme called Purple") && said.contains("Ford") && said.contains("Midnight"))
    }

    // ---- apps by voice ---------------------------------------------------------------------------------------------------------

    @Test fun `open WhatsApp opens the installed app and says so`() {
        install("com.whatsapp", "WhatsApp")
        open("Home")
        val said = say("open whatsapp")
        val started = shadowOf(app).nextStartedActivity
        assertEquals("com.whatsapp", started?.component?.packageName ?: started?.`package`)
        assertEquals("Opening WhatsApp.", said)
    }

    @Test fun `WhatsApp kholo and go to WhatsApp open the app, not a route`() {
        install("com.whatsapp", "WhatsApp")
        open("Drive")
        for (words in listOf("whatsapp kholo", "go to whatsapp")) {
            val said = say(words)
            val started = shadowOf(app).nextStartedActivity
            assertEquals(words, "com.whatsapp", started?.component?.packageName ?: started?.`package`)
            assertTrue("$words -> $said", said == "Opening WhatsApp." || said == "WhatsApp khol rahi hoon.")     // Hinglish asked, Hinglish answered
            Meg.get(app).cancel(); m!!.idle(MonkeyHarness.SETTLE_MS)
        }
    }

    @Test fun `an app that is not installed opens nothing and says so`() {
        open("Home")
        val said = say("open spotify")
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals("There's no app called Spotify on this unit; Apps on Home shows every one there is.", said)
    }

    @Test fun `go to the airport is still a route`() {
        install("com.whatsapp", "WhatsApp")
        open("Home")
        val said = say("go to the airport")
        assertTrue(said, said.contains("airport", ignoreCase = true) && !said.contains("app", ignoreCase = true))
    }

    // ---- Settings by touch, and a restart ---------------------------------------------------------------------------------------

    @Test fun `miles chosen in Vehicle show on Drive at once and after a restart`() {
        open("Settings", mapOf("page" to "Vehicle"))
        m!!.tapDesign(MPH_X, SPEED_ROW_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals(SpeedUnit.MPH, store.flow.value.speedUnit)
        m!!.finish(); open("Drive"); settle { "mph" in text }
        assertTrue("Drive shows: $text", "mph" in text)
        assertEquals(SpeedUnit.MPH, restarted().speedUnit)
    }

    @Test fun `a wake phrase switched on in Settings is stored and survives a restart`() {
        open("Settings", mapOf("page" to "Wake"))
        assertFalse("girl" in store.flow.value.wakePhrases)
        m!!.tapDesign(ON_X, WAKE_GIRL_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue("girl" in store.flow.value.wakePhrases)
        assertTrue("girl" in restarted().wakePhrases)
    }

    @Test fun `demo data off takes the sim tags off Canbox, BT and Android Auto`() {
        open("Settings", mapOf("page" to "Connections"))
        // the status bar reads "Canbox sim": a label followed by its tag
        fun tagged(label: String) = text.let { t -> t.indexOf(label).let { i -> i >= 0 && t.getOrNull(i + 1) == "sim" } }
        val demo = listOf("Canbox", "BT", "Android Auto")
        assertTrue(text.toString(), demo.all { tagged(it) })
        m!!.tapDesign(DEMO_OFF_X, DEMO_ROW_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertFalse(store.flow.value.demoData)
        settle { demo.none { tagged(it) } }
        assertTrue("still tagged sim: $text", demo.none { tagged(it) })
        assertFalse(restarted().demoData)
    }

    @Test fun `an app tapped in Apps opens, and comes back marked recent`() {
        install("com.whatsapp", "WhatsApp")
        open("Apps"); settle { "WhatsApp" in text }
        assertFalse("no recents yet, no key to them", "Recent" in text)
        m!!.tapDesign(FIRST_TILE_X, FIRST_TILE_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        val started = shadowOf(m!!.activity).nextStartedActivity ?: shadowOf(app).nextStartedActivity      // the grid starts it from the activity
        assertEquals("com.whatsapp", started?.`package` ?: started?.component?.packageName)
        assertEquals(listOf("com.whatsapp"), InstalledApps.recents(app))
        m!!.finish(); open("Apps"); settle { "Recent" in text }
        assertTrue("the diamond's key shows once a tile carries one: $text", "Recent" in text)
    }

    @Test fun `the phone's voice picked in Settings is stored and survives a restart`() {
        open("Settings", mapOf("page" to "Meg"))
        m!!.tapDesign(PHONE_VOICE_X, VOICE_ROW_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals("phone", store.flow.value.megVoice)
        assertEquals("phone", restarted().megVoice)
        settle { "Speaking with the phone's own voice" in text }
        assertTrue("the line under the chips says what she uses: $text", "Speaking with the phone's own voice" in text)
    }

    /** Asked for the page again after a tap on another one (architect, health 6). */
    @Test fun samePageTwice() {
        open("Home")
        say("open wake phrases"); settle { "“Hey girl”" in text }
        assertTrue("first time", "“Hey girl”" in text)
        Meg.get(app).cancel(); m!!.idle(400)
        m!!.tapDesign(200f, 120f); m!!.idle(400)                       // Display
        assertFalse("on Display now", "“Hey girl”" in text)
        val s = say("open wake phrases")
        settle { "“Hey girl”" in text }
        assertTrue("she said '$s'", "“Hey girl”" in text)
    }

    /** "What's playing?" needs the player's facts from the app's own host (architect, health 1). */
    @Test fun whatIsPlaying() {
        store.update { it.copy(demoData = true) }
        open("Home")
        val host = Meg.get(app).host!!
        assertTrue("the app's host hands on the player's facts", host.playingFacts() != null)
    }

    private companion object {
        const val FIRST_TILE_X = 112f
        const val FIRST_TILE_Y = 222f
        const val PHONE_VOICE_X = 601f
        const val VOICE_ROW_Y = 283f
        const val STEPS = 60
        const val STEP_MS = 50L
        const val MPH_X = 1080f            // Vehicle > Speed and distance: the second chip, right-aligned at 1120
        const val SPEED_ROW_Y = 204f
        const val ON_X = 989f              // Wake phrases: the On chip of a row
        const val WAKE_GIRL_Y = 150f + 72 * 3 + 36
        const val DEMO_OFF_X = 1080f       // Connections > Canbox and media: Off (simulator: the row at 492)
        const val DEMO_ROW_Y = 492f + 36
    }
}
