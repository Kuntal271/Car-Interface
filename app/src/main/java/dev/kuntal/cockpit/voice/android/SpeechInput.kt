package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.Unfinished

/**
 * One utterance through the unit's speech recogniser (Android's own; the cloud one is [dev.kuntal.cockpit.voice.android.speech.CloudEars]).
 * en-IN is used for every language: it writes Hinglish in Latin script, which is what the grammar and the captions expect.
 * Must be used from the main thread.
 */
class SpeechInput(private val ctx: Context) : Ears {
    private var rec: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0                  // bumps on every listen and stop, so callbacks of an older one are ignored

    private var seenAvailable = false

    /**
     * Whether a recogniser is installed. isRecognitionAvailable is a PackageManager query on every wake; once one was found it is
     * remembered (a recogniser removed later fails in listen() with an error instead). While none is found it asks again each time,
     * so one installed later is picked up.
     */
    override val available: Boolean get() = seenAvailable || SpeechRecognizer.isRecognitionAvailable(ctx).also { seenAvailable = it }

    /**
     * Listens once. Only the first result or error counts: some recogniser builds send an error after the result, and that late
     * error closed a turn whose command was already being carried out. A "busy" or client error right after starting (the previous
     * recogniser of a quick barge-in still letting go) is tried again once, a moment later, instead of "I couldn't hear you".
     *
     * A pause in the middle of a sentence ([Unfinished]: "set the destination to …") does not end it: the microphone stays open for
     * the rest, at most [MORE_ROUNDS] times, and the parts come back as one sentence. Nothing more within [MORE_WAIT_MS]: what was
     * said so far is the sentence.
     */
    override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
        stop()
        round("", 0, onPartial, onFinal, onError)
    }

    private fun round(said: String, n: Int, onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
        val g = ++generation
        val startedAt = SystemClock.elapsedRealtime()
        var retried = false
        var heard = false
        fun whole(more: String?) = listOf(said, more.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
        lateinit var start: () -> Unit
        val listener = object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) {
                if (g != generation) return
                best(b)?.takeIf { it.isNotBlank() }?.let { heard = true; onPartial(whole(it)) }
            }
            override fun onResults(b: Bundle?) {
                if (g != generation) return
                val all = whole(best(b))
                stop()
                when {
                    all.isBlank() -> onError(SpeechRecognizer.ERROR_NO_MATCH)
                    n < MORE_ROUNDS && Unfinished.isUnfinished(all) -> { onPartial(all); round(all, n + 1, onPartial, onFinal, onError) }
                    else -> onFinal(all)
                }
            }
            override fun onError(error: Int) {
                if (g != generation) return
                val early = SystemClock.elapsedRealtime() - startedAt < BUSY_WINDOW_MS
                if (!retried && early && error in BUSY) {
                    retried = true
                    main.postDelayed({ if (g == generation) start() }, BUSY_RETRY_MS)
                    return
                }
                stop()
                // In the rest of a sentence, silence (or any failure) leaves the part already said: that is the sentence.
                if (said.isNotBlank()) onFinal(said) else onError(error)
            }
            override fun onReadyForSpeech(p: Bundle?) = Unit                    // not needed: Meg only reacts to results and errors
            override fun onBeginningOfSpeech() { if (g == generation) heard = true }
            override fun onRmsChanged(v: Float) { if (g == generation) MegLevel.mic(v) }    // her mark follows the driver's voice
            override fun onBufferReceived(b: ByteArray?) = Unit                    // not needed: Meg only reacts to results and errors
            override fun onEndOfSpeech() = Unit                    // not needed: Meg only reacts to results and errors
            override fun onEvent(t: Int, p: Bundle?) = Unit                    // not needed: Meg only reacts to results and errors
        }
        start = {
            rec?.let { runCatching { it.cancel(); it.destroy() } }
            val r = SpeechRecognizer.createSpeechRecognizer(ctx)
            rec = r
            r.setRecognitionListener(listener)
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, TAG)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, END_SILENCE_MS)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, END_SILENCE_MS)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName))
        }
        start()
        // The rest of a sentence that never comes: the recogniser's own no-speech timeout is about 5 s, too long to sit waiting.
        if (n > 0) main.postDelayed({ if (g == generation && !heard) { stop(); onFinal(said) } }, MORE_WAIT_MS)
    }

    /** Stops listening; nothing more comes from the listen in progress. */
    override fun stop() { generation++; MegLevel.quiet(); rec?.let { runCatching { it.cancel(); it.destroy() } }; rec = null }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    private companion object {
        const val TAG = "en-IN"
        val BUSY = setOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT)
        const val BUSY_WINDOW_MS = 600L             // an error this soon after starting is the old recogniser, not the driver
        const val BUSY_RETRY_MS = 300L
        // Silence that ends an utterance: a driver thinking of a name pauses a second or more (0.8 s cut them off). Some phones'
        // recognisers ignore it and stop sooner anyway: [Unfinished] then keeps the microphone open for the rest.
        const val END_SILENCE_MS = 1_500L
        const val MORE_ROUNDS = 2
        const val MORE_WAIT_MS = 3_000L             // how long the rest of a sentence may take to start
    }
}
