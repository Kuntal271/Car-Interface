package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.media.AudioAttributes
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.android.speech.CloudScribeTest
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.CloudAnswer
import dev.kuntal.cockpit.voice.core.CloudCredit
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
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

/** Her own voice when the service will not speak: why, for how long, what the driver is told, and that it comes back by itself. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MegVoiceChoiceTest {
    private var clock = 1_000L
    private val settings = SettingsStore.get(ApplicationProvider.getApplicationContext<Application>())
    private val choice = MegVoiceChoice(settings, key = { "test-key" }, now = { clock })

    @After fun tearDown() { CloudCredit.back(); settings.update { it.copy(megVoice = CloudVoices.DEFAULT) } }

    @Test fun usedUpCreditsRestHerVoiceAndItComesBackByItself() {
        assertNotNull(choice.cloudVoice())
        choice.said(CloudAnswer.NO_CREDIT)
        assertNull("no reply waits for the same refusal", choice.cloudVoice())
        assertTrue(choice.status.value.line(), "credit is used up" in choice.status.value.line())
        clock += CloudCredit.VOICE_REST_MS
        assertEquals(CloudVoices.ALL[0], choice.cloudVoice()?.second)
        choice.said(null)
        assertEquals("Speaking as Priya (online)", choice.status.value.line())
    }

    @Test fun sheSaysWhyOncePerTime() {
        assertNull(choice.notice(Lang.En))
        choice.said("SocketTimeoutException")
        assertNull("a bad moment is not worth a word", choice.notice(Lang.En))
        choice.said(CloudAnswer.NO_CREDIT)
        assertTrue("credit" in choice.notice(Lang.En)!!)
        choice.said(CloudAnswer.NO_CREDIT)
        assertNull("said once", choice.notice(Lang.En))
        choice.said(null)
        choice.said("http 401")
        assertTrue("key" in choice.notice(Lang.Hinglish)!!)
    }

    @Test fun tappingAVoiceTriesItAtOnce() {
        listOf(CloudAnswer.NO_CREDIT, "http 401", "ConnectException").forEach {
            choice.said(it)
            assertNull(it, choice.cloudVoice())
            assertEquals(CloudVoices.SAMPLE, choice.pick(CloudVoices.DEFAULT))
            assertNotNull(it, choice.cloudVoice())
        }
    }

    /** One answer to a sentence asked for now and to one fetched ahead. */
    @Test fun theSpeakingClientTellsUsedUpCreditsFromABadKey() = ServerSocket(0).use { server ->
        var body = CloudScribeTest.LIMIT
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { s ->
                    val input = s.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    repeat(Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()) { input.read() }
                    s.getOutputStream().write("HTTP/1.1 403 X\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                }
            }
        }
        val cloud = CloudSpeech(AudioAttributes.Builder().build(), "http://127.0.0.1:${server.localPort}")
        val say = CloudSpeech.Say("Hello", CloudVoices.ALL[0], Mood.Warm)
        fun ask(ahead: Boolean): String? {
            val end = LinkedBlockingQueue<String>()
            if (ahead) cloud.prefetch("k", say)
            cloud.speak("k", say, onDone = { end += "spoke" }, onFail = { end += it })
            return end.poll(10, TimeUnit.SECONDS)
        }
        assertEquals(CloudAnswer.NO_CREDIT, ask(ahead = false))
        assertEquals(CloudAnswer.NO_CREDIT, ask(ahead = true))
        body = """{"error":{"message":"Not allowed","code":403}}"""
        assertEquals("http 403", ask(ahead = false))
    }

    /** Words on how to say it go only to a voice that takes them: another would refuse, or read them out. */
    @Test fun onlyAVoiceThatTakesDirectionGetsIt() {
        CloudVoices.ALL.forEach { v ->
            val o = org.json.JSONObject(CloudSpeech.body(CloudSpeech.Say("Pull over.", v, Mood.Concerned)))
            assertEquals("Pull over.", o.getString("input"))
            assertEquals(v.id, o.getString("voice"))
            assertEquals(v.key, v.directed, "concerned" in o.optString("instructions"))
        }
    }

    /** The tests once spoke with the owner's own key, and used up the month's credits. */
    @Test fun noTestReachesThePaidServices() {
        if (System.getProperty("megBench").isNullOrEmpty() && System.getProperty("megRecord").isNullOrEmpty()) {
            assertThrows(IOException::class.java) { URL("https://openrouter.ai/api/v1/models").openConnection().apply { connectTimeout = 2_000 }.connect() }
        }
    }
}
