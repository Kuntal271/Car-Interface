package dev.kuntal.cockpit.voice.android

import android.media.AudioAttributes
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A sentence fetched ahead is heard to its end although it starts playing while it is still arriving. Slow local server, no service. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class CloudAheadTest {
    private val server = ServerSocket(0)
    private val chunk = ByteArray(4_096) { (it % 50).toByte() }

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s -> thread(isDaemon = true) { runCatching { s.use(::serve) } } }
        }
    }

    /** Six chunks, one every 80 ms, the first after 200 ms. */
    private fun serve(s: Socket) {
        val input = s.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) { val c = input.read(); if (c < 0) return; head.append(c.toChar()) }
        val n = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
        repeat(n) { input.read() }
        val out = s.getOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/pcm\r\nContent-Length: ${chunk.size * CHUNKS}\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
        Thread.sleep(200)
        repeat(CHUNKS) { out.write(chunk); out.flush(); Thread.sleep(80) }
    }

    @After fun tearDown() { server.close(); ShadowAudioTrack.resetTest() }

    private val url = "http://127.0.0.1:${server.localPort}"
    private fun say(text: String) = CloudSpeech.Say(text, CloudVoices.ALL.first(), Mood.Warm)
    private fun open() = URL(url).openConnection() as HttpURLConnection

    @Test fun everyByteArrivesWhenPlayingStartsAtTheFirst() {
        val a = CloudAhead(say("one"))
        thread { a.fetch(::open) }
        assertArrayEquals(ByteArray(chunk.size * CHUNKS) { chunk[it % chunk.size] }, a.stream().readBytes())
    }

    @Test fun oneNobodyWantsAnyMoreFailsAndIsNotTakenForAWholeSentence() {
        val a = CloudAhead(say("one"))
        thread { a.fetch(::open) }
        val s = a.stream()
        s.read()
        a.wanted = false
        assertThrows(CloudRefusal::class.java) { s.readBytes() }
    }

    /** As a streamed reply does it: the next sentence is asked for while this one plays, and playing starts before its audio came. */
    @Test fun aReplyOfThreeSentencesIsHeardWhole() {
        val written = AtomicInteger()
        ShadowAudioTrack.addAudioDataListener { _, bytes, _ -> written.addAndGet(bytes.size) }
        val cloud = CloudSpeech(AudioAttributes.Builder().build(), url)
        val end = LinkedBlockingQueue<String>()
        fun speak(t: String) = cloud.speak("k", say(t), onDone = { end += "spoke" }, onFail = { end += it })
        cloud.prefetch("k", say("two"))
        speak("two")                                       // nothing has arrived yet
        cloud.prefetch("k", say("three"))                  // asked for while "two" plays
        assertEquals("spoke", end.poll(10, TimeUnit.SECONDS))
        assertEquals("the whole of it", chunk.size * CHUNKS, written.get())
        speak("three")
        assertEquals("spoke", end.poll(10, TimeUnit.SECONDS))
        assertEquals(chunk.size * CHUNKS * 2, written.get())
    }

    private companion object { const val CHUNKS = 6 }
}
