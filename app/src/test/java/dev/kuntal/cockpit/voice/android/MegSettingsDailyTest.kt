package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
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
import java.time.Duration

/**
 * Every setting and Home's layout by voice, end to end (meg-daily P1–P8): the words as recognition writes them, through MegController
 * with the real grammar, planner and effects, into the real SettingsStore, and what she says read back from it. The chat is out of
 * reach throughout: none of this may depend on it. Settings are put back after each test (the store is one per process).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegSettingsDailyTest {
    private class Host : MegHost {
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
    }

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = MegTurnTest.FakeBrain().apply { answer = { chatted += it; BrainAnswer.Unreachable } }
    private val chatted = mutableListOf<String>()
    private val meg = MegController(app, MegParts(ears, mouth, wake, brain, online = { true }) { false })
    private val store get() = SettingsStore.get(app)
    private lateinit var before: Settings

    @Before fun setUp() { before = store.flow.value; store.update { Settings(carData = it.carData) }; meg.host = Host() }
    @After fun end() { meg.shutdown(); store.update { before } }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun say(heard: String): String {
        meg.begin()
        val n = mouth.said.size
        ears.hear(heard)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size <= n && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("no answer to \"$heard\"; ui=${meg.ui.value}", mouth.said.size > n)
        val s = mouth.said.last()
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        return s
    }

    /** A turn that ends in her question: she then listens for the answer ([reply]). */
    private fun ask(heard: String): String {
        meg.begin()
        val n = mouth.said.size
        ears.hear(heard)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size <= n && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        mouth.finish(); idle()
        return mouth.said.last()
    }

    private fun reply(heard: String): String {
        val n = mouth.said.size
        ears.hear(heard)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size <= n && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("no answer to \"$heard\"", mouth.said.size > n)
        val s = mouth.said.last()
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        return s
    }

    private fun assertNoChat() = assertTrue("went to the chat: $chatted", chatted.isEmpty())

    @Test fun switchToMilesChangesTheUnitAndSaysWhatItNowIs() {
        assertEquals("Speed is now in miles.", say("umm switch to miles"))
        assertEquals(SpeedUnit.MPH, store.flow.value.speedUnit)
        assertEquals("Speed is already in miles.", say("switch to miles"))
        assertNoChat()
    }

    @Test fun chatBandKaroTurnsTheChatOffAndTheQuestionReadsItBack() {
        assertEquals("Chat ab off hai.", say("chat band karo"))
        assertFalse(store.flow.value.megChat)
        assertEquals("Chat is off.", say("is chat on"))
        assertEquals("Chat is now on.", say("turn on chat"))
    }

    @Test fun clockAndStandbyAsRecognitionWritesThem() {
        assertEquals("The clock is now 12-hour.", say("make the clock 12 hour"))
        assertEquals(dev.kuntal.cockpit.data.ClockFormat.H12, store.flow.value.clock)
        assertEquals("The clock is 12-hour.", say("what is the clock set to"))
        assertEquals("Standby is now 10 minutes.", say("standby 10 minutes"))
        assertEquals(10, store.flow.value.standbyMin)
        assertEquals("Standby ab off hai.", say("standby band karo"))
    }

    /** P9: said the way people say it, not the way the table writes it (the word rules, PrefRules). */
    @Test fun settingsSaidAnyWayAreUnderstood() {
        assertEquals("Spoken alerts are now off.", say("stop telling me car warnings"))
        assertFalse(store.flow.value.spokenAlerts)
        assertEquals("Speed is now in miles.", say("show speed in miles"))
        assertEquals("The redline is now 5500 rpm.", say("make redline five thousand five hundred"))
        assertEquals("The redline is now 5600 rpm.", say("raise the redline a bit"))
        assertEquals(5600, store.flow.value.redlineRpm)
        assertEquals("The redline ab 5500 rpm hai.", say("redline thoda kam karo"))
        assertEquals("Videos in a window is now on.", say("open videos in a window"))
        assertEquals("Videos in a window is now off.", say("don't open videos in a window"))
        assertNoChat()
    }

    @Test fun herVoiceChangesAtOnce() {
        assertEquals("My voice is now the phone's voice.", say("use the phone voice"))
        assertEquals("phone", store.flow.value.megVoice)
    }

    @Test fun turningOffTheOnlyWakePhraseIsAllowedAndSaidPlainly() {
        // "Hey girl ..." at the start of a sentence is the wake phrase itself (cut off as such): drivers name it mid-sentence
        val s = say("turn on the hey girl wake word")
        assertTrue(s, s.startsWith("\"Hey girl\" as a wake phrase is now on."))
        say("turn off the hey girl wake word")
        val last = say("turn off the meg wake word")              // already off: nothing changes
        assertTrue(last, last.contains("already off"))
        assertEquals(setOf("hey_meg"), store.flow.value.wakePhrases)
    }

    @Test fun homeLayoutByVoiceSaysWhatItReplaced() {
        val s = say("remove Trips from Home")
        assertTrue(s, s.startsWith("Trips is off Home;"))
        assertFalse(HomeLink.Trips.name in store.flow.value.home.links)
        val put = say("put trips on home")
        assertTrue(put, put.startsWith("Trips is on Home now, in place of"))
        // the driver's own layout goes: she asks first, and the yes resets it
        assertEquals("Put Home back to its original layout? Your changes to it go.", ask("reset home"))
        assertEquals("Home is back to its original layout.", reply("yes"))
        assertEquals(HomeLayout.defaultFor(store.flow.value.carData), store.flow.value.home)
        assertEquals("Home pehle se original layout mein hai.", say("home screen reset karo"))
    }

    @Test fun replacingATileWithATile() {
        val s = say("replace Radio with Last trip on Home")
        assertEquals("Last trip is on Home now, in place of Radio.", s)
        assertTrue(dev.kuntal.cockpit.data.HomeTile.LastTrip in store.flow.value.home.tiles)
        assertFalse(meg.ui.value is MegUi.Asking)
    }

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 20L
    }
}
