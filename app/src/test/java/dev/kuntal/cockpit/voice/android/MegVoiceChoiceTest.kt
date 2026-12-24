package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.media.AudioAttributes
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.android.speech.ElevenScribeTest
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.ElevenAnswer
import dev.kuntal.cockpit.voice.core.ElevenCredit
import dev.kuntal.cockpit.voice.core.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Her own voice when ElevenLabs will not speak: why, for how long, what the driver is told, and that it comes back by itself. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MegVoiceChoiceTest {
    private var clock = 1_000L
    private val settings = SettingsStore.get(ApplicationProvider.getApplicationContext<Application>())
    private val choice = MegVoiceChoice(settings, key = { "test-key" }, now = { clock })

    @After fun tearDown() { ElevenCredit.back(); settings.update { it.copy(megVoice = CloudVoices.DEFAULT) } }

    @Test fun usedUpCreditsRestHerVoiceAndItComesBackByItself() {
        assertNotNull(choice.cloudVoice())
        choice.said(ElevenAnswer.NO_CREDIT)
        assertNull("no reply waits for the same refusal", choice.cloudVoice())
        assertTrue(choice.status.value.line(), "credits are used up" in choice.status.value.line())
        clock += ElevenCredit.VOICE_REST_MS
        assertEquals(CloudVoices.ALL[0].id, choice.cloudVoice()?.second)
        choice.said(null)
        assertEquals("Speaking as Meg (ElevenLabs)", choice.status.value.line())
    }

    @Test fun sheSaysWhyOncePerTime() {
        assertNull(choice.notice(Lang.En))
        choice.said("SocketTimeoutException")
        assertNull("a bad moment is not worth a word", choice.notice(Lang.En))
        choice.said(ElevenAnswer.NO_CREDIT)
        assertTrue("credits" in choice.notice(Lang.En)!!)
        choice.said(ElevenAnswer.NO_CREDIT)
        assertNull("said once", choice.notice(Lang.En))
        choice.said(null)
        choice.said("http 401")
        assertTrue("key" in choice.notice(Lang.Hinglish)!!)
    }

    @Test fun tappingAVoiceTriesItAtOnce() {
        listOf(ElevenAnswer.NO_CREDIT, "http 401", "ConnectException").forEach {
            choice.said(it)
            assertNull(it, choice.cloudVoice())
            assertEquals(CloudVoices.SAMPLE, choice.pick(CloudVoices.DEFAULT))
            assertNotNull(it, choice.cloudVoice())
        }
    }

    /** The answer as it came on 24 December, to a sentence asked for now and to one fetched ahead. */
    @Test fun theSpeakingClientTellsUsedUpCreditsFromABadKey() = ServerSocket(0).use { server ->
        var body = ElevenScribeTest.QUOTA
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { s ->
                    val input = s.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    repeat(Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()) { input.read() }
                    s.getOutputStream().write("HTTP/1.1 401 X\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                }
            }
        }
        val cloud = CloudSpeech(AudioAttributes.Builder().build(), "http://127.0.0.1:${server.localPort}")
        fun ask(ahead: Boolean): String? {
            val end = LinkedBlockingQueue<String>()
            if (ahead) cloud.prefetch("k", "v", "Hello")
            cloud.speak("k", "v", "Hello", onDone = { end += "spoke" }, onFail = { end += it })
            return end.poll(10, TimeUnit.SECONDS)
        }
        assertEquals(ElevenAnswer.NO_CREDIT, ask(ahead = false))
        assertEquals(ElevenAnswer.NO_CREDIT, ask(ahead = true))
        body = """{"detail":{"status":"invalid_api_key"}}"""
        assertEquals("http 401", ask(ahead = false))
    }

    /** The tests once spoke with the owner's own key, and used up the month's credits. */
    @Test fun noTestReachesElevenLabs() {
        if (System.getProperty("megBench").isNullOrEmpty() && System.getProperty("megRecord").isNullOrEmpty()) {
            assertThrows(IOException::class.java) { URL("https://api.elevenlabs.io/v1/models").openConnection().apply { connectTimeout = 2_000 }.connect() }
        }
    }
}
