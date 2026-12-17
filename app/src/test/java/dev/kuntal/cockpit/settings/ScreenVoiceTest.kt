package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ScreenAccess
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Screen control's settings by voice in the real app, phrased as recognition hands them over: what she says is what the store
 * then holds, what Meg's host gives the loop ([ScreenPrefs]) follows at once, and a build without the service changes nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenVoiceTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = SettingsStore.get(app)
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        InstalledApps::class.java.getDeclaredField("lastQuery").apply { isAccessible = true }.set(InstalledApps, emptyList<Any>())
        Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { f -> (f.get(Meg) as? MegController)?.shutdown(); f.set(Meg, null) }
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false, bootSplash = false, megChat = false, screenSeeded = true) }
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.READ_CONTACTS)
    }

    @After fun end() { m?.finish(); Meg.get(app).cancel() }

    private fun open(screen: String = "Home"): MonkeyHarness {
        ComposeMain.unstick()
        FreshViewModels.reset()
        return MonkeyHarness(0).also { m = it; it.start(screen, mapOf("noboot" to true)) }
    }

    private fun say(words: String): String {
        val meg = Meg.get(m!!.activity)
        meg.inject(words)
        repeat(STEPS) { if (meg.ui.value is MegUi.Speaking) return@repeat; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
        val said = (meg.ui.value as? MegUi.Speaking)?.says ?: "(no reply: ${meg.ui.value})"
        meg.cancel(); m!!.idle(MonkeyHarness.FRAME_MS)
        return said
    }

    private val hostPrefs: ScreenPrefs? get() = Meg.get(app).host?.screenPrefs

    @Test fun `turn off screen control, said with Hey Meg, is stored, said, and given to the loop`() {
        ScreenServiceFake.declare(app)
        open("Drive")
        assertEquals(true, hostPrefs?.on)
        val said = say("Hey Meg turn off screen control")
        assertEquals("Screen control is off. I won't read or use other apps.", said)
        assertFalse(store.flow.value.screenControl)
        assertEquals("the loop reads it at once", false, hostPrefs?.on)
        assertEquals("Screen control is on. I can read and use other apps when you ask.", say("screen control on"))
        assertTrue(store.flow.value.screenControl)
    }

    @Test fun `don't use apps while driving, as recognition writes it`() {
        ScreenServiceFake.declare(app)
        open()
        val said = say("umm don't use apps while driving")
        assertEquals("I'll only use other apps while the car is parked.", said)
        assertFalse(store.flow.value.screenWhileMoving)
        assertEquals(false, hostPrefs?.whileMoving)
        say("you can use apps while driving")
        assertTrue(store.flow.value.screenWhileMoving)
    }

    @Test fun `unblock Paytm, then paytm ko block karo, then block phone pe which is already blocked`() {
        ScreenServiceFake.declare(app)
        open()
        assertEquals("Paytm isn't blocked any more.", say("unblock paytm"))
        assertFalse("net.one97.paytm" in store.flow.value.screenBlocked)
        assertFalse("net.one97.paytm" in hostPrefs!!.blocked)
        val hinglish = say("paytm ko block karo")
        assertTrue(hinglish, hinglish.contains("Paytm"))
        assertTrue("net.one97.paytm" in store.flow.value.screenBlocked)
        assertEquals("PhonePe is already blocked.", say("block phone pe"))
    }

    @Test fun `block WhatsApp, an installed app, by its name`() {
        ScreenServiceFake.declare(app)
        AppsFake.install(app, "com.whatsapp", "WhatsApp")
        open()
        assertEquals("I'll stay out of WhatsApp.", say("block whatsapp"))
        assertTrue("com.whatsapp" in store.flow.value.screenBlocked)
    }

    @Test fun `which apps are blocked names them as the driver knows them`() {
        ScreenServiceFake.declare(app)
        store.update { it.copy(screenBlocked = setOf("com.phonepe.app", "net.one97.paytm")) }
        open()
        assertEquals("Blocked: Paytm and PhonePe.", say("which apps are blocked"))
        store.update { it.copy(screenBlocked = emptySet()) }
        assertEquals("No apps are blocked.", say("kaunse apps blocked hain").let { if (it.startsWith("Koi")) "No apps are blocked." else it })
    }

    @Test fun `an app nobody has heard of is said so and nothing changes`() {
        ScreenServiceFake.declare(app)
        open()
        val before = store.flow.value.screenBlocked
        val said = say("block zorblax")
        assertTrue(said, said.contains("couldn't find an app called Zorblax"))
        assertEquals(before, store.flow.value.screenBlocked)
    }

    @Test fun `in a build without the service she says so and changes nothing`() {
        ScreenServiceFake.undeclare(app)
        assertFalse(ScreenAccess.inBuild(app))
        open()
        val said = say("turn off screen control")
        assertEquals("Screen control isn't in this build of Cockpit. It comes with the -media build.", said)
        assertTrue(store.flow.value.screenControl)
        assertEquals("Screen control isn't in this build of Cockpit. It comes with the -media build.", say("block whatsapp"))
    }

    @Test fun `open screen control opens its Settings page`() {
        ScreenServiceFake.declare(app)
        open("Media")
        assertEquals("Opening Settings, Screen control.", say("open screen control settings"))
        repeat(STEPS) { if ("Blocked apps" in screenText(m!!.activity.window.decorView)) return@repeat; Thread.sleep(STEP_MS); m!!.idle(STEP_MS) }
        assertTrue("Blocked apps" in screenText(m!!.activity.window.decorView))
    }

    private companion object {
        const val STEPS = 60
        const val STEP_MS = 50L
    }
}
