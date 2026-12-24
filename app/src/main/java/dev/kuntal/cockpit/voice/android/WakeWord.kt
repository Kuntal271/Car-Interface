package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.android.speech.MicBaton
import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.WakeContest
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.WakeRetry
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * "Hey Meg", heard on the unit (docs/VOICE.md 3.2). Vosk's small Indian-English model, in two stages ([WakeMic]): a grammar of the wake
 * phrases proposes, the free-form model confirms on the last two seconds of audio ([WakePhrase]); no audio leaves the unit. The model
 * (~37 MB) is downloaded once into the app's files. V2 replaces this with a custom-trained openWakeWord model behind the same calls.
 *
 * Threading: the public calls are main-thread. Audio is read and checked on [WakeMic]'s own thread; only a hit comes back to the main
 * thread. [pause] releases the microphone at once (without waiting for that thread) so the command recogniser can use it.
 *
 * A mic error, a busy mic or a failed model load used to switch "Hey Meg" off until the next turn, which never came without the
 * steering key. Now it tries again after [WakeRetry.delayMs] (2 s, 5 s, 15 s, then every minute), and only while still [wanted]:
 * a retry never takes the mic while Meg is listening for a command.
 *
 * [phrases] gives the ids of the wake phrases turned on (Settings > Meg > Answer when called). It is read when the loop is armed, and the
 * loop checks it on every read of the mic: a change ends the loop and a new one starts with the new grammar, so it applies at once.
 * With every phrase off the mic stays closed, and the setting is looked at again every [RECHECK_MS].
 */
class WakeWord(
    private val ctx: Context,
    private val onWake: () -> Unit,
    private val onStatus: (String) -> Unit = {},
    private val phrases: () -> Set<String> = { if (SettingsStore.get(ctx).flow.value.wakeByVoice) WakePhrase.IDS else emptySet() },
) : WakeEar {
    private val fetch = ModelFetch.of(ctx, MODEL_NAME, MARKER, MODEL_URL)
    private var model: Model? = null
    private var mic: WakeMic? = null           // main thread: the running loop
    private var generation = 0                 // main thread: bumps when a loop is dropped, so its late callbacks are ignored
    /**
     * The recogniser a finished loop handed back, with its model: reused (reset) by the next loop on the same model, not a new native
     * recogniser (and grammar build) every turn.
     */
    private val spare = AtomicReference<Pair<Model, WakeRecognizers>?>(null)
    @Volatile private var loading = false
    private var wanted = false                 // main thread: start() wants the mic, pause()/shutdown() gave it back
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var failures = 0                   // main thread: failures since the wake word last heard anything
    private val retry = Runnable { if (wanted) start() }
    private val recheck = Runnable { model?.let { if (wanted) listen(it) } }
    private val _check = MutableStateFlow(WakeCheck())
    /** For Settings > Meg: status, mic level and the words last heard. Written from the mic thread too (update is atomic). */
    override val check: StateFlow<WakeCheck> = _check

    private val dir get() = File(ctx.filesDir, "vosk/$MODEL_NAME")
    val modelReady: Boolean get() = File(dir, MARKER).exists()

    /**
     * Loads (downloading the first time) on a background thread, then starts listening. Safe to call repeatedly. [now] (Settings >
     * Meg > Try again): starts over at once instead of waiting for the next retry.
     */
    override fun start(now: Boolean) {
        if (now) { failures = 0; fetch.forget(); main.removeCallbacks(retry) }
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { status("no-mic-permission"); return }
        wanted = true
        model?.let { listen(it); return }
        if (loading) return
        if (mustWait()) return
        loading = true
        Thread({
            try {
                if (!modelReady) { status("downloading"); fetch.fetch() }
                status("loading")
                val m = loadModel(dir, fetch)
                fetch.forget()
                // Only open the mic if nobody paused meanwhile: a load that ends while Meg is listening must not take the mic from her.
                main.post {
                    loading = false
                    val ready = model ?: m.also { model = it }
                    if (ready !== m) m.close()
                    if (wanted) listen(ready)
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Last stop on a bare thread: anything uncaught here would crash the whole launcher, not just the wake word.
                main.post { loading = false; status("unavailable: ${e.message}"); retryLater() }
            } catch (e: LinkageError) {
                // The recogniser's native library missing or unloadable (an ABI it was not built for): an Error, not an Exception,
                // and it took the whole launcher down. "Hey Meg" is unavailable; the key and the mic button still work.
                main.post { loading = false; status("unavailable: ${e.javaClass.simpleName}") }
            }
        }, "meg-wake-load").start()
    }

    /** The last downloads cost a lot and gave no model: the next one waits ([ModelFetch]), and this looks again by itself. */
    private fun mustWait(): Boolean {
        val wait = if (modelReady) 0L else fetch.waitMs()
        if (wait == 0L) return false
        status("unavailable: download failed, waiting")
        main.removeCallbacks(retry)
        main.postDelayed(retry, minOf(wait, LOOK_AGAIN_MS))
        return true
    }

    /** Gives the mic back without blocking: the loop's thread lets go of the AudioRecord and hands the recogniser back itself. */
    override fun pause() {
        if (wanted) status("paused")
        wanted = false
        main.removeCallbacks(retry)
        main.removeCallbacks(recheck)
        drop()
    }

    /**
     * The recogniser is native memory (JNA, no finaliser), so the spare one is closed here; one still in a stopping loop's hands is
     * closed or kept by that loop ([giveBack]). Vosk counts references to the model, so closing it under a live recogniser is safe.
     */
    override fun shutdown() { pause(); model?.close(); model = null; spare.getAndSet(null)?.second?.close() }

    /** Any thread. */
    private fun status(s: String) {
        onStatus(s)
        _check.update { it.copy(status = s, level = if (s == "listening") it.level else 0) }
    }

    private fun listen(m: Model) {
        if (mic != null) return
        val g = generation
        val ids = phrases()
        val enabled = WakePhrase.options(ids)
        _check.update { it.copy(phrases = enabled.map { o -> o.label }) }
        if (enabled.isEmpty()) {
            if (_check.value.status != NO_PHRASES) status(NO_PHRASES)
            main.removeCallbacks(recheck); main.postDelayed(recheck, RECHECK_MS); return
        }
        val grammar = WakePhrase.grammar(enabled)
        // Callbacks come on the loop thread; each hops to the main thread and is dropped once this loop is no longer the current one.
        val loop = WakeMic(
            arm = WakeArm(enabled, changed = { phrases() != ids }, onChanged = { main.post { if (g == generation) { drop(); if (wanted) listen(m) } } }),
            recognizers = {
                val rate = WakeMic.SAMPLE_RATE.toFloat()
                reuse(m, grammar) ?:
                    WakeRecognizers(
                        quick = Recognizer(m, rate, grammar),
                        full = Recognizer(m, rate).apply { setWords(true) },
                        contest = WakeContest.grammar(enabled)?.let { g -> Recognizer(m, rate, g).apply { setWords(true) } },
                        grammar = grammar,
                    )
            },
            // Whatever the turn did not take of the microphone is let go: she may not listen at all (a call), or with the phone's recogniser.
            onHit = {
                main.post {
                    if (g == generation) { pause(); onWake() }
                    MicBaton.drop()
                }
            },
            onHealthy = { main.post { if (g == generation) failures = 0 } },
            onError = { status -> main.post { if (g == generation) { onStatus(status); drop(); retryLater() } } },
            onExit = { r -> giveBack(m, r) },
            check = _check,
        )
        mic = loop
        loop.start()
        status("listening")
    }

    /**
     * Loop thread: the kept recogniser, reset, when it was built on [m] with the same [grammar]; one on an older model (after a
     * shutdown) or for other wake phrases is closed.
     */
    private fun reuse(m: Model, grammar: String): WakeRecognizers? {
        val (sm, r) = spare.getAndSet(null) ?: return null
        if (sm === m && r.grammar == grammar) { r.reset(); return r }
        r.close(); return null
    }

    /** Loop thread, last thing it does: keeps the recogniser for the next loop, or closes it when one is already kept. */
    private fun giveBack(m: Model, r: WakeRecognizers) { if (!spare.compareAndSet(null, m to r)) r.close() }

    /** Lets go of a failed loop but stays [wanted], so the retry may take the mic again. Never waits for the loop's thread. */
    private fun drop() {
        mic?.stop(); mic = null
        generation++
    }

    /** Main thread. Schedules one retry; pause() cancels it, and it does nothing if Meg took the mic meanwhile. */
    private fun retryLater() {
        if (!wanted) return
        main.removeCallbacks(retry)
        main.postDelayed(retry, WakeRetry.delayMs(failures++))
    }

    companion object {
        /** While the next download has to wait: how often to look at the clock again (it may be set meanwhile). */
        private const val LOOK_AGAIN_MS = 10 * 60_000L
        private const val NO_PHRASES = "no-phrases"
        private const val RECHECK_MS = 2_000L          // every phrase off: how often to look whether one was turned on
        private const val MARKER = "am/final.mdl"
        const val MODEL_NAME = "vosk-model-small-en-in-0.4"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    }
}

/** The model from its folder; a corrupt one is removed and downloaded again, in a while. */
private fun loadModel(dir: File, fetch: ModelFetch): Model = try {
    Model(dir.absolutePath)
} catch (e: java.io.IOException) {
    dir.deleteRecursively()
    fetch.failed()
    throw e
}
