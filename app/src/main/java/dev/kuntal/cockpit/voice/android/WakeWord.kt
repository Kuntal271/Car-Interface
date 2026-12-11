package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.WakeRetry
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Hey Meg", heard on the unit (docs/VOICE.md 3.2). V0 runs Vosk's small Indian-English model in free-form mode and looks for the
 * phrase in what it hears ([WakePhrase]); no audio leaves the unit. The model (~37 MB) is downloaded once into the app's files.
 * V2 replaces this with a custom-trained openWakeWord model behind the same start/pause calls.
 *
 * Threading: Vosk calls back on the main thread. [pause] releases the microphone so the command recogniser can use it.
 *
 * A mic error, a busy mic or a failed model load used to switch "Hey Meg" off until the next turn, which never came without the
 * steering key. Now it tries again after [WakeRetry.delayMs] (2 s, 5 s, 15 s, then every minute), and only while still [wanted]:
 * a retry never takes the mic while Meg is listening for a command.
 */
class WakeWord(private val ctx: Context, private val onWake: () -> Unit, private val onStatus: (String) -> Unit = {}) {
    private var model: Model? = null
    private var service: SpeechService? = null
    private var recognizer: Recognizer? = null
    @Volatile private var loading = false
    private var wanted = false                 // main thread: start() wants the mic, pause()/shutdown() gave it back
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var failures = 0                   // main thread: failures since the wake word last heard anything
    private val retry = Runnable { if (wanted) start() }

    private val dir get() = File(ctx.filesDir, "vosk/$MODEL_NAME")
    val modelReady: Boolean get() = File(dir, "am/final.mdl").exists()

    /** Loads (downloading the first time) on a background thread, then starts listening. Safe to call repeatedly. */
    fun start() {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { onStatus("no-mic-permission"); return }
        wanted = true
        model?.let { listen(it); return }
        if (loading) return
        loading = true
        Thread({
            try {
                if (!modelReady) { onStatus("downloading"); download() }
                val m = try { Model(dir.absolutePath) } catch (e: java.io.IOException) { dir.deleteRecursively(); throw e }   // corrupt: fetch again next time
                // Only open the mic if nobody paused meanwhile: a load that ends while Meg is listening must not take the mic from her.
                main.post {
                    loading = false
                    val ready = model ?: m.also { model = it }
                    if (ready !== m) m.close()
                    if (wanted) listen(ready)
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Last stop on a bare thread: anything uncaught here would crash the whole launcher, not just the wake word.
                main.post { loading = false; onStatus("unavailable: ${e.message}"); retryLater() }
            }
        }, "meg-wake-load").start()
    }

    /** Gives the mic back. The recogniser is native memory (JNA, no finaliser): closed here, after stop() has joined its thread. */
    fun pause() {
        wanted = false
        main.removeCallbacks(retry)
        drop()
    }

    fun shutdown() { pause(); model?.close(); model = null }

    private fun listen(m: Model) {
        if (service != null) return
        runCatching {
            val r = Recognizer(m, SAMPLE_RATE).also { recognizer = it }
            val s = SpeechService(r, SAMPLE_RATE)
            service = s
            s.startListening(object : RecognitionListener {
                // Vosk posts these to the main thread, and stop() still posts a final result (often the same "hey meg"): a callback
                // from a service that is no longer the current one is ignored, or one wake would start two turns.
                override fun onPartialResult(hypothesis: String?) { if (service === s) { failures = 0; check(hypothesis, "partial") } }
                override fun onResult(hypothesis: String?) { if (service === s) { failures = 0; check(hypothesis, "text") } }
                override fun onFinalResult(hypothesis: String?) { if (service === s) check(hypothesis, "text") }
                override fun onError(exception: Exception?) { if (service === s) { onStatus("error: ${exception?.message}"); drop(); retryLater() } }
                override fun onTimeout() = Unit                        // free-form listening has no timeout
            })
            onStatus("listening")
        }.onFailure { service = null; recognizer?.close(); recognizer = null; onStatus("mic busy: ${it.message}"); retryLater() }
    }

    /** Lets go of a failed recogniser but stays [wanted], so the retry may take the mic again. */
    private fun drop() {
        service?.let { runCatching { it.stop(); it.shutdown() } }; service = null
        recognizer?.let { runCatching { it.close() } }; recognizer = null
    }

    /** Main thread. Schedules one retry; pause() cancels it, and it does nothing if Meg took the mic meanwhile. */
    private fun retryLater() {
        if (!wanted) return
        main.removeCallbacks(retry)
        main.postDelayed(retry, WakeRetry.delayMs(failures++))
    }

    private fun check(json: String?, key: String) {
        val heard = runCatching { JSONObject(json ?: return).optString(key) }.getOrNull() ?: return
        if (WakePhrase.heard(heard)) { pause(); onWake() }
    }

    private fun download() {
        val tmp = File(ctx.cacheDir, "$MODEL_NAME.zip")
        (URL(MODEL_URL).openConnection() as HttpURLConnection).run {
            connectTimeout = CONNECT_TIMEOUT_MS; readTimeout = READ_TIMEOUT_MS
            inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        try { ModelInstall.install(tmp, File(ctx.filesDir, "vosk"), MODEL_NAME, "am/final.mdl") } finally { tmp.delete() }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000f                 // what the small Vosk models are trained on
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        const val MODEL_NAME = "vosk-model-small-en-in-0.4"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    }
}
