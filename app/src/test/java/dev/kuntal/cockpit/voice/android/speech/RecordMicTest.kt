package dev.kuntal.cockpit.voice.android.speech

import android.media.AudioRecord
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The microphone's opening and closing, on a simulated AudioRecord. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class RecordMicTest {
    @After fun tearDown() = ShadowAudioRecord.clearSource()

    @Test fun opensAndReads() {
        val mic = RecordMic.open()!!
        assertEquals(1_280, mic.read(ShortArray(1_280)))
        mic.close()
        assertEquals("closed: nothing more", 0, mic.read(ShortArray(1_280)))
        mic.close()                                        // twice is harmless
    }

    /** Closed by the main thread while the reading thread is inside a read: that read ends as closed, without an error. */
    @Test fun closingDuringAReadIsSafe() {
        val inside = CountDownLatch(1)
        val go = CountDownLatch(1)
        ShadowAudioRecord.setSource(object : ShadowAudioRecord.AudioRecordSource {
            override fun readInShortArray(audioData: ShortArray, offsetInShorts: Int, sizeInShorts: Int, isBlocking: Boolean): Int {
                inside.countDown()
                go.await(5, TimeUnit.SECONDS)
                return sizeInShorts
            }
        })
        val mic = RecordMic.open()!!
        var n = -1
        val reader = Thread { n = mic.read(ShortArray(1_280)) }.apply { start() }
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        mic.close()
        go.countDown()
        reader.join(5_000)
        assertEquals(0, n)
    }

    /** A recorder already let go of (AudioRecord throws or reports an error then) is a lost microphone, not a crash. */
    @Test fun aReleasedRecorderReadsAsLost() {
        val rec = AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000, android.media.AudioFormat.CHANNEL_IN_MONO,
            android.media.AudioFormat.ENCODING_PCM_16BIT, 32_000)
        rec.release()
        assertTrue(RecordMic(rec).read(ShortArray(1_280)) <= 0)
    }
}
