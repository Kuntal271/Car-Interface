package dev.kuntal.cockpit.voice.android.speech

import android.Manifest
import android.app.Application
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.core.CloudCredit
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Which ears listen, and how a listen passes from the cloud to the phone's recogniser without the driver doing anything. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BestEarsTest {
    private class FakeMic : Mic {
        @Volatile var closed = false
        override fun read(buf: ShortArray): Int { Thread.sleep(1); return if (closed) 0 else buf.size }
        override fun close() { closed = true }
    }
    private class FakePhone(override var available: Boolean = true) : Ears {
        var listens = 0
        var says = "phone heard"
        var stops = 0
        var fails: Int? = null
        override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
            listens++
            fails?.let(onError) ?: onFinal(says)
        }
        override fun stop() { stops++ }
    }

    private var answer: () -> Transcript = { Transcript("next song", 100) }
    private val scribe = object : Scribe {
        override fun write(wav: ByteArray, hints: List<String>, first: Boolean): Transcript { requests++; return answer() }
        override fun cancel() = Unit
    }
    @Volatile private var requests = 0
    private val main = LinkedBlockingQueue<Runnable>()
    private val phone = FakePhone()
    private var ready = true
    private var chosen = true
    private var left = true
    private var clock = 0L
    private var micWorks = true
    private var allowed = true
    private val ears = BestEars(phone, CloudEars(scribe, MicBaton::take, { if (micWorks) OpenMic(FakeMic()) else null }, { main.put(it) }), { resting ->
        HearingNow.of(chosen = chosen, key = true, refused = HearingStatus.refused.value, internet = ready, left = left, resting = resting)
    }, { ready }, { clock }, { open -> mic += open }, { allowed })
    private val mic = mutableListOf<Boolean>()
    private val heard = mutableListOf<String>()

    private fun listen(): String {
        heard.clear()
        ears.listen({}, { heard += it }, { heard += "error $it" })
        while (heard.isEmpty()) main.poll(5, TimeUnit.SECONDS)?.run() ?: throw AssertionError("nothing came")
        return heard.single()
    }

    @After fun tearDown() { ears.stop(); MicBaton.drop(); HearingStatus.chosenAnew() }

    @Test fun theCloudListensWhenItCan() { assertEquals("next song", listen()); assertEquals(0, phone.listens) }

    /** A head unit without a recogniser of its own: she asks for the microphone instead of "I couldn't hear that". */
    @Test fun aRefusedMicrophoneIsNamedWhoeverWouldListen() {
        allowed = false; micWorks = false; phone.available = false
        assertEquals("error ${SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS}", listen())
        assertEquals(0, requests)
        assertTrue("the music is left alone", mic.none { it })
    }

    /** The cloud failed while the driver spoke; the phone's recogniser, begun after, hears only silence: the words were lost. */
    @Test fun wordsLostWithTheConnectionAreNotAPlainSilence() {
        answer = { throw IOException("down") }
        phone.fails = SpeechRecognizer.ERROR_NO_MATCH
        assertEquals("error ${Ears.LOST_WORDS}", listen())
        assertEquals("the next listen begins with the phone: silence is silence", "error ${SpeechRecognizer.ERROR_NO_MATCH}", listen())
    }

    /** With "Phone's own" (or no key, no internet): not one request leaves the unit. */
    @Test fun thePhoneListensWhenTheCloudCannot() { ready = false; assertEquals("phone heard", listen()); assertEquals(0, requests) }

    @Test fun whatThePhoneWritesInHindiLettersIsSpelledForMegToo() {
        ready = false
        phone.says = "Volume थोड़ा कम करो"
        assertEquals("Volume thoda kam karo", listen())
    }

    @Test fun anHourOfAudioADayAndNoMore() {
        var now = 86_400_000L * 20_000
        val app = ApplicationProvider.getApplicationContext<Application>()
        val meter = SpeechMeter(app) { now }
        repeat(359) { meter.sent(10_000) }
        assertTrue(meter.left())
        meter.sent(10_000)
        assertFalse(meter.left())
        assertFalse("kept over a restart", SpeechMeter(app) { now }.left())
        val used = now
        now = 0
        assertFalse("the clock lost its date: not a new day", meter.left())
        now = used + 86_400_000L
        assertTrue("a new day", meter.left())
    }

    @Test fun aLostConnectionGoesOnWithThePhoneAndRestsAMinute() {
        answer = { throw IOException("no route") }
        assertEquals("phone heard", listen())
        answer = { Transcript("next song", 100) }
        clock = BestEars.REST_NETWORK_MS - 1
        assertEquals("phone heard", listen())
        clock = BestEars.REST_NETWORK_MS
        assertEquals("next song", listen())
    }

    /** Settings > Hearing at each of these moments, looked at without anyone speaking. */
    @Test fun saysWhoListensNowAndWhy() {
        fun now() = HearingStatus.run { look(); now.value }
        assertEquals(HearingNow.Online, now())
        ready = false
        assertEquals(HearingNow.NoInternet, now())
        ready = true; left = false
        assertEquals(HearingNow.UsedUp, now())
        assertEquals("phone heard", listen())
        left = true; chosen = false
        assertEquals(HearingNow.PhoneChosen, now())
        chosen = true
        answer = { throw IOException("reset") }
        listen()
        assertEquals("she says so while it rests", HearingNow.Unreachable, now())
        clock = BestEars.REST_NETWORK_MS
        assertEquals("and stops saying it by herself", HearingNow.Online, now())
        answer = { throw KeyRefused("http 401") }
        listen()
        assertEquals(HearingNow.Refused, now())
    }

    @Test fun thePhoneWithoutItsLanguageIsToldFromSilence() {
        ready = false
        listOf(12, 13, SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT).forEach {
            phone.fails = it
            assertEquals("$it with no internet", "error ${Ears.NO_LANGUAGE}", listen())
        }
        phone.fails = SpeechRecognizer.ERROR_NO_MATCH
        assertEquals("silence is silence", "error ${SpeechRecognizer.ERROR_NO_MATCH}", listen())
        ready = true; chosen = false
        phone.fails = SpeechRecognizer.ERROR_NETWORK
        assertEquals("a bad moment online is no missing language", "error ${SpeechRecognizer.ERROR_NETWORK}", listen())
        phone.fails = 13
        assertEquals("error ${Ears.NO_LANGUAGE}", listen())
    }

    /** Used-up credits come back: she hears online again by herself, without a restart. */
    @Test fun usedUpCreditsAreTriedAgainByThemselves() {
        answer = { throw OutOfCredit() }
        assertEquals("phone heard", listen())
        HearingStatus.look()
        assertEquals(HearingNow.NoCredit, HearingStatus.now.value)
        assertFalse("not a bad key", HearingStatus.refused.value)
        val sent = requests
        answer = { Transcript("next song", 100) }
        clock = CloudCredit.EARS_REST_MS - 1
        assertEquals("phone heard", listen())
        assertEquals("nothing is sent meanwhile", sent, requests)
        clock = CloudCredit.EARS_REST_MS
        assertEquals("next song", listen())
    }

    /** One account: her voice finds the credits gone, or back, and her hearing follows without losing a word to a failed try. */
    @Test fun herVoiceTellsHerEars() {
        CloudCredit.out(clock)
        assertEquals("phone heard", listen())
        assertEquals(0, requests)
        CloudCredit.back()
        assertEquals("next song", listen())
    }

    /** Nothing is sent with a key that was refused, however long ago, until the driver chooses again. */
    @Test fun aRefusedKeyIsNotTriedAgain() {
        answer = { throw KeyRefused("http 401") }
        assertEquals("phone heard", listen())
        assertTrue("Settings can say so", HearingStatus.refused.value)
        val sent = requests
        clock = 86_400_000L * 30
        assertEquals("phone heard", listen())
        assertEquals(sent, requests)
        HearingStatus.chosenAnew()
        answer = { Transcript("next song", 100) }
        assertEquals("next song", listen())
    }

    @Test fun noRecogniserOnThePhoneIsAnErrorNotSilence() {
        phone.available = false
        answer = { throw IOException() }
        assertEquals("error ${SpeechRecognizer.ERROR_NETWORK}", listen())
        assertFalse("nothing to listen with until the cloud is tried again", ears.available)
        clock = BestEars.REST_NETWORK_MS
        assertTrue(ears.available)
    }

    @Test fun silenceIsReportedAsThePhoneReportsIt() {
        answer = { Transcript("", 0) }
        assertEquals("error ${SpeechRecognizer.ERROR_NO_MATCH}", listen())
    }

    /** The music goes down while the cloud listens, and comes back however the listen ends. The phone's recogniser sees to its own. */
    @Test fun theMusicIsDownExactlyWhileTheCloudListens() {
        fun ends(how: () -> Unit): List<Boolean> { mic.clear(); how(); return mic.dropWhile { !it } }
        assertEquals("a sentence", listOf(true, false), ends { listen() })
        answer = { Transcript("", 0) }
        assertEquals("nothing said", listOf(true, false), ends { listen() })
        assertEquals("stopped", listOf(true, false), ends { ears.listen({}, {}, {}); ears.stop() })
        answer = { throw IOException("reset") }
        assertEquals("handed to the phone", listOf(true, false), ends { listen() })
        assertEquals("the phone alone", emptyList<Boolean>(), ends { listen() })
    }

    /** The wake word's microphone: used by the cloud, and closed before the phone's recogniser opens its own. One owner at a time. */
    @Test fun theHandedMicrophoneIsUsedOrClosedNeverLeftOpen() {
        val handed = FakeMic()
        micWorks = false                                         // only the handed one can work
        MicBaton.offer(OpenMic(handed, ShortArray(1_600)))
        answer = { Transcript("Hey Meg, next song", 100) }
        assertEquals("next song", listen())
        assertTrue(handed.closed)
        ready = false
        val second = FakeMic()
        MicBaton.offer(OpenMic(second))
        listen()
        assertTrue(second.closed)
        assertNull(MicBaton.take())
    }

    @Test fun anUntakenMicrophoneIsClosedByTheNextOne() {
        val a = FakeMic()
        MicBaton.offer(OpenMic(a))
        MicBaton.offer(OpenMic(FakeMic()))
        assertTrue(a.closed)
    }

    /** Online by the owner's decision; with the phone chosen, or a damaged file, no sound of a sentence leaves the unit. */
    @Test fun theCloudIsTheDefaultAndThePhoneAChoiceThatIsKept() {
        assertEquals(Hearing.Best, Settings().hearing)
        assertEquals(Hearing.Phone, Settings.fromMap(Settings(hearing = Hearing.Phone).toMap()).hearing)
        assertEquals(Hearing.Phone, Settings.fromMap(mapOf("hearing" to "nonsense")).hearing)
    }

    /** The build's switch that keeps every test's sound at home, off for [t]. */
    private fun withoutTheTestGuard(t: () -> Unit) {
        val was = System.clearProperty(BestEars.NO_CLOUD)
        try { t() } finally { System.setProperty(BestEars.NO_CLOUD, was ?: "1") }
    }

    @Test fun noTestSendsSoundToTheService() = assertTrue(System.getProperty(BestEars.NO_CLOUD) != null)

    /** The unit's own ears with the phone chosen: Android's recogniser is started, no microphone of ours. */
    @Test fun withThePhoneChosenAndroidsRecogniserListens() = withoutTheTestGuard {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        SettingsStore.get(app).update { it.copy(hearing = Hearing.Phone) }
        val e = BestEars.of(app)
        e.listen({}, {}, {})
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer() != null)
        e.stop()
    }
}
