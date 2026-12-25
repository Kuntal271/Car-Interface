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

    @Test fun `wake phrases, said from Home, opens Meg's page, not a route`() {
        open("Home")
        val said = say("go to wake phrases")
        settle { "Answer when called" in text }
        assertEquals("Opening Settings, Meg.", said)
        assertTrue(text.toString(), text.any { "“Hey girl”" in it })
    }

    @Test fun `change the theme opens the page of all themes`() {
        open("Media")
        val said = say("change the theme")
        settle { "Themes" in text }
        assertEquals("Opening Settings, Themes.", said)
        assertTrue(text.toString(), dev.kuntal.cockpit.ui.screens.ThemeChoices.all.take(6).all { it.name in text })     // the grid of looks, from the first
    }

    @Test fun `switch to Midnight theme applies it, says so only then, and a restart keeps it`() {
        open("Home")
        val said = say("umm switch to midnight theme")
        assertEquals("Midnight. Navy, lime, and the old days.", said)
        assertEquals(ThemeId.Midnight, store.flow.value.theme)
        assertEquals(ThemeId.Midnight, restarted().theme)
    }

    @Test fun `a theme that does not exist changes nothing and never reads out the whole list`() {
        open("Home")
        val said = say("switch to purple theme")
        assertEquals(ThemeId.DEFAULT, store.flow.value.theme)
        assertEquals("There's no theme called Purple. Say next theme, or see them all in Settings, Themes.", said)
    }

    @Test fun `next theme steps on from the one that is on, and she says which it is now`() {
        open("Home")
        store.update { it.copy(theme = ThemeId.Ford) }
        assertEquals("Midnight. Navy, lime, and the old days.", say("next theme"))
        assertEquals(ThemeId.Midnight, store.flow.value.theme)
        assertEquals("Ford. Poora neela, dil se.", say("pichla theme lagao"))
        assertEquals(ThemeId.Ford, store.flow.value.theme)
        assertEquals("This is the Ford theme.", say("which theme is on"))
    }

    @Test fun `a theme picked by voice on the Themes page comes into view`() {
        open("Home")
        store.update { it.copy(theme = ThemeId.DEFAULT) }
        say("change the theme")
        settle { "Night Post" in text }
        assertTrue("Aurora is the last card: $text", "Aurora" !in text)
        say("switch to aurora theme")
        settle { "Aurora" in text }
        assertTrue("$text", "Aurora" in text)
    }

    @Test fun `a wallpaper is looked for in the browser with the words alone`() {
        open("Home")
        val said = say("find me a red fort wallpaper")
        val started = generateSequence { shadowOf(app).nextStartedActivity }.firstOrNull { it.action == Intent.ACTION_VIEW }
        assertEquals("https://www.google.com/search?tbm=isch&q=red+fort+wallpaper", started?.dataString)
        assertEquals("Looking for red fort pictures. Pick one, then tap Share and Cockpit.", said)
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

    @Test fun `answering when called, switched off in Settings, survives a restart`() {
        open("Settings", mapOf("page" to "Meg"))
        assertTrue(store.flow.value.wakeByVoice)
        m!!.tapDesign(SWITCH_X, WAKE_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertFalse(store.flow.value.wakeByVoice)
        assertFalse(restarted().wakeByVoice)
    }

    @Test fun `Meg's page opens her notes, and the arrow goes back`() {
        open("Settings", mapOf("page" to "Notes"))
        assertTrue(text.toString(), "Notes and reminders" in text)
        m!!.tapDesign(BACK_X, BACK_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        settle { "Answer when called" in text }
        assertTrue(text.toString(), "Answer when called" in text)
    }

    @Test fun `demo data off is stored, and the bar says so only while the readings are still made up`() {
        open("Settings", mapOf("page" to "Connections"))
        assertTrue(text.toString(), "Demo data" in text)
        m!!.tapDesign(DEMO_OFF_X, DEMO_ROW_Y); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertFalse(store.flow.value.demoData)
        store.update { it.copy(source = dev.kuntal.cockpit.data.SourceKind.ObdTcp) }      // the simulator was the other made-up source
        settle { "OBD" in text }
        assertTrue("the bar names the adapter: $text", "OBD" in text)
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
        say("open wake phrases"); settle { "Answer when called" in text }
        assertTrue("first time", "Answer when called" in text)
        Meg.get(app).cancel(); m!!.idle(400)
        m!!.tapDesign(200f, 120f); m!!.idle(400)                       // Display
        assertFalse("on Display now", "Answer when called" in text)
        val s = say("open wake phrases")
        settle { "Answer when called" in text }
        assertTrue("she said '$s'", "Answer when called" in text)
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
        const val SWITCH_X = 1070f         // Meg: the switch of a row
        const val WAKE_Y = 178f
        const val BACK_X = 426f            // the arrow before "Notes and reminders"
        const val BACK_Y = 116f
        const val DEMO_OFF_X = 1080f       // Connections > Doors, climate and media: Off (simulator: the row at 492)
        const val DEMO_ROW_Y = 492f + 36
    }
}
