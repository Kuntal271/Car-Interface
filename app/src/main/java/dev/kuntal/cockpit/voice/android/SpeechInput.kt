package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * One utterance through the unit's speech recogniser (V0: Android's own; V1 swaps in ElevenLabs Scribe behind the same calls).
 * en-IN is used for every language: it writes Hinglish in Latin script, which is what the grammar and the captions expect.
 * Must be used from the main thread.
 */
class SpeechInput(private val ctx: Context) {
    private var rec: SpeechRecognizer? = null

    private var seenAvailable = false

    /**
     * Whether a recogniser is installed. isRecognitionAvailable is a PackageManager query on every wake; once one was found it is
     * remembered (a recogniser removed later fails in listen() with an error instead). While none is found it asks again each time,
     * so one installed later is picked up.
     */
    val available: Boolean get() = seenAvailable || SpeechRecognizer.isRecognitionAvailable(ctx).also { seenAvailable = it }

    fun listen(tag: String = "en-IN", onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) { best(b)?.let(onPartial) }
            override fun onResults(b: Bundle?) { val t = best(b); if (t.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else onFinal(t) }
            override fun onError(error: Int) { onError(error) }
            override fun onReadyForSpeech(p: Bundle?) = Unit                    // not needed: Meg only reacts to results and errors
            override fun onBeginningOfSpeech() = Unit                    // not needed: Meg only reacts to results and errors
            override fun onRmsChanged(v: Float) = Unit                    // not needed: Meg only reacts to results and errors
            override fun onBufferReceived(b: ByteArray?) = Unit                    // not needed: Meg only reacts to results and errors
            override fun onEndOfSpeech() = Unit                    // not needed: Meg only reacts to results and errors
            override fun onEvent(t: Int, p: Bundle?) = Unit                    // not needed: Meg only reacts to results and errors
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, END_SILENCE_MS)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName))
    }

    fun stop() { rec?.let { runCatching { it.cancel(); it.destroy() } }; rec = null }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    private companion object {
        const val END_SILENCE_MS = 800L             // a driver's pause mid-address is shorter than this; the end of a command is longer
    }
}
