package dev.kuntal.cockpit.voice.android

import android.media.AudioAttributes
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A link that is up but dead: the phone's voice is asked for once, in time, and the cloud's audio does not come over it later. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class CloudFirstSoundTest {
    private val server = ServerSocket(0)
    /** How long the server waits before its audio. */
    @Volatile private var delayMs = 0L
    private val written = AtomicInteger()
    private val end = LinkedBlockingQueue<String>()
    private val say = CloudSpeech.Say("Hello", CloudVoices.ALL.first(), Mood.Warm)

    init {
        ShadowAudioTrack.addAudioDataListener { _, bytes, _ -> written.addAndGet(bytes.size) }
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s ->
                thread(isDaemon = true) {
                    runCatching {
                        s.use {
                            Thread.sleep(delayMs)
                            val head = "HTTP/1.1 200 OK\r\nContent-Length: $BYTES\r\nConnection: close\r\n\r\n"
                            it.getOutputStream().write(head.toByteArray() + ByteArray(BYTES))
                            it.getOutputStream().flush()
                            Thread.sleep(500)
                        }
                    }
                }
            }
        }
    }

    @After fun tearDown() { server.close(); ShadowAudioTrack.resetTest() }

    private fun cloud(limitMs: Long) = CloudSpeech(AudioAttributes.Builder().build(), "http://127.0.0.1:${server.localPort}", limitMs)
    private fun CloudSpeech.say() = speak("k", say, onDone = { end += "spoke" }, onFail = { end += it })

    @Test fun noSoundInTimeFailsOnceAndTheLateAudioIsNotPlayed() = listOf(false, true).forEach { ahead ->
        delayMs = 1_200
        val c = cloud(limitMs = 400)
        val t0 = System.nanoTime()
        if (ahead) c.prefetch("k", say)
        c.say()
        assertEquals("fetched ahead: $ahead", "Timeout", end.poll(5, TimeUnit.SECONDS))
        assertTrue("within the limit", System.nanoTime() - t0 < 1_100_000_000L)
        assertNull("once, and never \"spoke\"", end.poll(1_500, TimeUnit.MILLISECONDS))
        assertEquals("nothing over the phone's voice", 0, written.get())
    }

    @Test fun soundThatComesInTimeIsHeardWhole() {
        delayMs = 300
        cloud(limitMs = 3_000).say()
        assertEquals("spoke", end.poll(10, TimeUnit.SECONDS))
        assertEquals(BYTES, written.get())
        assertNull(end.poll(3_000, TimeUnit.MILLISECONDS))
    }

    @Test fun aStoppedReplyReportsNothing() {
        delayMs = 1_200
        val c = cloud(limitMs = 400)
        c.say()
        c.stop()
        assertNull(end.poll(1_800, TimeUnit.MILLISECONDS))
        assertEquals(0, written.get())
    }

    private companion object { const val BYTES = 8_192 }
}
