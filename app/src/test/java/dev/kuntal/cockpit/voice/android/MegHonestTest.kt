package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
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

/** Night round three (docs/teams/findings/night/meg-android.md M21, M6, M25): what she says is what happened, and no more than is needed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegHonestTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val fake = MegTurnTest.FakeBrain()
    private val told get() = fake.happened
    private val meg = MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), fake, online = { true }, inCall = { false }))
    private val host = object : MegHost by MegDailyTest.Host() {
        val did = mutableListOf<String>()
        var level = 10
        var player = true
        override fun media(op: MediaOp): Boolean { if (player) did += "$op"; return player }
        override fun cockpit(act: CockpitAct): CockpitDid { did += "$act"; return CockpitDid.Done() }
        override val volumeLevel: Int get() = level
    }

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        org.robolectric.Robolectric.setupContentProvider(MegDailyTest.PhoneBook::class.java, android.provider.ContactsContract.AUTHORITY)
        meg.host = host
    }
    @After fun end() = meg.shutdown()

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(10); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }
    /** What is on the caption once the turn has its answer. */
    private fun say(words: String): String {
        meg.begin(); ears.hear(words)
        settle { meg.ui.value is MegUi.Speaking }
        return (meg.ui.value as MegUi.Speaking).says
    }
    private fun over() { mouth.finish(); idle(MegController.LINGER_MS + 1) }
    private val calls get() = shadowOf(app.getSystemService(TelecomManager::class.java)).allOutgoingCalls
    private fun dialerIsThere() = shadowOf(app.packageManager).addResolveInfoForIntent(
        Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:112")), android.content.pm.ResolveInfo())
    private fun music(on: Boolean) = shadowOf(app.getSystemService(AudioManager::class.java)).setActivePlaybackConfigurationsFor(
        if (on) listOf(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()) else emptyList())

    // ---- M21: an emergency number only opens the dialer --------------------------------------------------------------------------

    @Test fun anEmergencyNumberOpensTheDialerAndSheSaysTapCall() {
        for (n in listOf("112", "100", "101", "102", "108")) {
            dialerIsThere()
            val says = say("call $n")
            assertTrue(says, "Tap Call" in says)
            assertFalse(says, "Calling" in says)
            val i = generateSequence { shadowOf(app).nextStartedActivity }.last()
            assertEquals(Intent.ACTION_DIAL, i.action)
            assertEquals("tel:$n", i.dataString)
            assertTrue("never placed by us", calls.isEmpty())
            over(); idle(MegController.CALL_CHECK_MS + 1_000)
            assertFalse("${mouth.said}", mouth.said.any { "didn't go through" in it })
        }
    }

    @Test fun inHinglishToo() {
        val says = say("112 pe call karo")
        assertTrue(says, "Call dabaiye" in says)
        assertTrue(calls.isEmpty())
    }

    @Test fun anotherNumberStillRingsByItself() {
        assertTrue(say("call 98450 12345").startsWith("Calling"))
        assertEquals(1, calls.size)
    }

    // ---- M6: what worked is not a problem ----------------------------------------------------------------------------------------

    @Test fun nightModeAndASongAreBothReported() {
        val says = say("turn on night mode and play kesariya")
        assertTrue(says, "Night" in says)
        assertTrue(says, "Kesariya" in says || "YouTube Music" in says)
    }

    @Test fun nightModeAndNoPlayerSaysBoth() {
        host.player = false
        val says = say("night mode on and next song")
        assertTrue(says, "Night" in says)
        assertTrue(says, "player" in says || "playing" in says)
    }

    @Test fun herChatIsToldThatItWorked() {
        fake.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Dimming it."), listOf("night mode on")), listOf(BrainMessage("user", "x"))) }
        meg.begin(); ears.hear("my eyes hurt yaar")
        settle { told.isNotEmpty() }
        assertFalse(told.single(), "went to plan" in told.single())
        assertTrue(told.single(), told.single().startsWith("Done. "))
    }

    // ---- M25: not over the song ---------------------------------------------------------------------------------------------------

    @Test fun withMusicOnTheSkipThePauseAndTheVolumeAreOnlyShown() {
        music(true)
        for ((words, shown) in listOf("next song" to "Next song.", "pause" to "Paused.", "volume 12" to "Volume 12.", "previous song" to "Previous song.")) {
            assertEquals(shown, say(words))
            idle(500)
            assertEquals("$words: a caption, no voice", emptyList<String>(), mouth.said)
            idle(MegController.LINGER_MS + 1)
            assertEquals("the caption goes by itself", MegUi.Idle, meg.ui.value)
        }
        assertEquals("she still knows her last words", "Previous song.", say("say that again"))
    }

    @Test fun aFailureIsSpokenAndSoIsAVolumeInSilence() {
        music(true); host.player = false
        say("next song")
        assertEquals(1, mouth.said.size)
        over(); music(false); host.player = true
        assertEquals("Volume 12.", say("volume 12"))
        assertEquals("Volume 12.", mouth.said.last())
    }
}
