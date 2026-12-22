package dev.kuntal.cockpit.voice.android.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.kuntal.cockpit.voice.core.speech.SpeechWav

/** The open microphone, 16 kHz mono. [read] blocks until [buf] has something and returns 0 or less once it is closed or lost. */
interface Mic {
    fun read(buf: ShortArray): Int
    /** Any thread. A blocked [read] returns. */
    fun close()
}

/** A microphone already listening, with what it heard just before ([before]: the wake phrase, or nothing after a key or a tap). */
class OpenMic(val mic: Mic, val before: ShortArray = ShortArray(0))

/**
 * An [AudioRecord] that is recording. [close] stops it at once, which frees the microphone and makes a blocked read return; it is
 * released only when no read is in it any more, as the native recorder must not go away under one.
 */
class RecordMic(private val rec: AudioRecord) : Mic {
    private var closed = false          // both guarded by this
    private var reading = false

    override fun read(buf: ShortArray): Int {
        synchronized(this) {
            if (closed) return 0
            reading = true
        }
        val n = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(0)
        synchronized(this) {
            reading = false
            if (closed) rec.release()
            return if (closed) 0 else n
        }
    }

    override fun close() = synchronized(this) {
        if (closed) return
        closed = true
        runCatching { rec.stop() }
        if (!reading) rec.release()
    }

    companion object {
        /** Null when the microphone cannot be had (another app has it, no permission): the caller tries another way of listening. */
        @SuppressLint("MissingPermission")          // caught: without the permission the constructor or startRecording throws or leaves it uninitialised
        fun open(): Mic? = runCatching {
            val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SpeechWav.RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, SpeechWav.RATE * 2)
            if (rec.state == AudioRecord.STATE_INITIALIZED) rec.startRecording()
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) RecordMic(rec) else { rec.release(); null }
        }.getOrNull()
    }
}

/**
 * The microphone passed on from the wake word to what listens next, still recording: closing one and opening another loses a tenth of
 * a second or more, which is the first word of "Hey Meg, volume twelve". One owner at a time: the wake word [offer]s it as its last
 * act, the ears [take] it, and whoever finds it left over [drop]s it. It lives in memory only, for as long as that takes.
 */
object MicBaton {
    private var held: OpenMic? = null

    @Synchronized fun offer(m: OpenMic) { held?.mic?.close(); held = m }
    @Synchronized fun take(): OpenMic? = held.also { held = null }
    fun drop() { take()?.mic?.close() }
}
