package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.kuntal.cockpit.voice.core.WakePhrase
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * "Hey Meg", heard on the unit (docs/VOICE.md 3.2). V0 runs Vosk's small Indian-English model in free-form mode and looks for the
 * phrase in what it hears ([WakePhrase]); no audio leaves the unit. The model (~37 MB) is downloaded once into the app's files.
 * V2 replaces this with a custom-trained openWakeWord model behind the same start/pause calls.
 *
 * Threading: Vosk calls back on the main thread. [pause] releases the microphone so the command recogniser can use it.
 */
class WakeWord(private val ctx: Context, private val onWake: () -> Unit, private val onStatus: (String) -> Unit = {}) {
    private var model: Model? = null
    private var service: SpeechService? = null
    @Volatile private var loading = false

    private val dir get() = File(ctx.filesDir, "vosk/$MODEL_NAME")
    val modelReady: Boolean get() = File(dir, "am/final.mdl").exists()

    /** Loads (downloading the first time) on a background thread, then starts listening. Safe to call repeatedly. */
    fun start() {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { onStatus("no-mic-permission"); return }
        model?.let { listen(it); return }
        if (loading) return
        loading = true
        Thread({
            try {
                if (!modelReady) { onStatus("downloading"); download() }
                val m = Model(dir.absolutePath)
                android.os.Handler(android.os.Looper.getMainLooper()).post { model = m; loading = false; listen(m) }
            } catch (e: Exception) {
                loading = false; onStatus("unavailable: ${e.message}")
            }
        }, "meg-wake-load").start()
    }

    fun pause() { service?.let { runCatching { it.stop(); it.shutdown() } }; service = null }

    fun shutdown() { pause(); model?.close(); model = null }

    private fun listen(m: Model) {
        if (service != null) return
        runCatching {
            val s = SpeechService(Recognizer(m, 16000f), 16000f)
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) { check(hypothesis, "partial") }
                override fun onResult(hypothesis: String?) { check(hypothesis, "text") }
                override fun onFinalResult(hypothesis: String?) { check(hypothesis, "text") }
                override fun onError(exception: Exception?) { onStatus("error: ${exception?.message}"); pause() }
                override fun onTimeout() {}
            })
            service = s
            onStatus("listening")
        }.onFailure { onStatus("mic busy: ${it.message}") }
    }

    private fun check(json: String?, key: String) {
        val heard = runCatching { JSONObject(json ?: return).optString(key) }.getOrNull() ?: return
        if (WakePhrase.heard(heard)) { pause(); onWake() }
    }

    private fun download() {
        val tmp = File(ctx.cacheDir, "$MODEL_NAME.zip")
        (URL(MODEL_URL).openConnection() as HttpURLConnection).run {
            connectTimeout = 15_000; readTimeout = 30_000
            inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        val root = File(ctx.filesDir, "vosk").apply { mkdirs() }
        val rootPath = root.canonicalPath + File.separator
        ZipInputStream(tmp.inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val out = File(root, e.name)
                if (!out.canonicalPath.startsWith(rootPath)) continue          // no paths outside the folder (zip slip)
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
            }
        }
        tmp.delete()
        check(modelReady) { "model incomplete after unzip" }
    }

    companion object {
        const val MODEL_NAME = "vosk-model-small-en-in-0.4"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    }
}
