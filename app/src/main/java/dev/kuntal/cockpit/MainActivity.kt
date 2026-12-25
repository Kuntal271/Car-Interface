package dev.kuntal.cockpit

import dev.kuntal.cockpit.ui.components.NeedleSweep
import android.Manifest
import androidx.lifecycle.Lifecycle.State.STARTED
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegService
import android.content.pm.ApplicationInfo
import android.os.Bundle
import dev.kuntal.cockpit.ui.shell.VolumeKeys
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.perf.FrameMeter
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.data.SessionRecorder
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.shell.Dest
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private var meter: FrameMeter? = null
    private val homePresses = mutableIntStateOf(0)         // bumped when HOME is pressed while we are already running (singleTask delivers it here)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(SavedState.mine(savedInstanceState))
        lifecycle.addObserver(micBack)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()            // now, not only at the first window focus: the bars were drawn over the boot splash until then
        // The one place launch extras are read for dev hooks; see DevLaunch for what a release build ignores.
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val dev = DevLaunch.parse(debuggable, bool = { intent.getBooleanExtra(it, false) }, str = { intent.getStringExtra(it) })
        val nav = Nav.of(intent)
        DebugHooks.snapshot = dev.snapshot
        if (dev.snapshot) NeedleSweep.skip()
        DebugHooks.perf = dev.perf
        DebugHooks.freeze = dev.freeze
        DebugHooks.flatten = dev.flatten
        DebugHooks.replayFile = dev.replay?.let { java.io.File(java.io.File(filesDir, SessionRecorder.DIR), it) }
        DebugHooks.pinMode = dev.perfMode?.let { n -> PerfMode.entries.firstOrNull { it.name.equals(n, ignoreCase = true) } }
        DebugHooks.pinMode?.let { Perf.publish(Perf.summary.value, it) }
        // The screen fixtures it selects ("overlay7", "quick"...) show made-up content: debuggable builds only. A release build takes
        // only real screen names (below).
        DebugHooks.screen = if (debuggable) nav.screen.orEmpty() else ""
        meter = FrameMeter(window, log = DebugHooks.perf)
        // the volume keys change the music with Cockpit's own card, never Android's panel over the screen (S23); in a call, Android's
        window.callback = VolumeKeys.wrap(window.callback, getSystemService(android.media.AudioManager::class.java))
        applyDevSettings(dev)
        // Screen control: installed payment and banking apps join the blocked list, once each. At the very first start now; later
        // after the first frames, since reading every app's name takes the few cores those are drawn with. Off the main thread.
        val app = applicationContext
        val seedWait = if (SettingsStore.get(app).flow.value.screenSeeded) MEG_START_DELAY_MS else 0L
        android.os.Handler(mainLooper).postDelayed({
            val seed = { ScreenAccess.seed(SettingsStore.get(app), { InstalledApps.query(app) }, app.packageName, ScreenAccess.SeenApps(app)) }
            Thread(seed, "screen-seed").start()
        }, seedWait)
        // `adb shell am start -n dev.kuntal.cockpit/.MainActivity --es screen drive` opens a given screen (used by tools/shot.sh and tests)
        val start = nav.screen?.let { n -> Dest.entries.firstOrNull { it.name.equals(n, ignoreCase = true) } } ?: Dest.Home
        val page = nav.page?.let { n -> SettingsPage.entries.firstOrNull { it.name.equals(n, ignoreCase = true) } } ?: SettingsPage.Display
        // the boot splash plays on a plain launch; an explicit --es screen (tests, tools) or --ez noboot true skips it
        val boot = nav.screen == null && !nav.noBoot && splashDue(this)
        startMeg(debuggable)
        setContent { CockpitApp(startOn = start, startPage = page, boot = boot, homePresses = homePresses.intValue) }
    }

    /**
     * Dev hook for scripted runs: `--es set "theme=Midnight,source=ObdTcp,tcpHost=10.0.2.2"` (keys as in Settings.toMap) changes and
     * stores settings, `--ez reset true` restores the defaults first. Snapshot mode always starts from the defaults. Debuggable builds only (DevLaunch).
     */
    private fun applyDevSettings(dev: DevLaunch) {
        val store = SettingsStore.get(this)
        if (dev.reset || dev.snapshot) store.update { Settings(carData = it.carData) }
        if (dev.set.isNotEmpty()) store.update { Settings.fromMap(it.toMap() + dev.set, it.carData) }
    }

    /**
     * Meg needs the microphone (and contacts and calls for "call Aarav"); ask once, then start the service that keeps "Hey Meg" hearing
     * while another app is in front. A debuggable build also takes typed commands, as if they had been heard:
     * `adb shell am broadcast -a dev.kuntal.cockpit.MEG_SAY --es text "set destination to Phoenix"`. Only senders holding DUMP may
     * send it: adb's shell (uid 2000) and root hold it, no installed app can (signature|privileged|development), so another app on
     * the unit cannot make Meg call or navigate. (The sender's uid is not visible in onReceive; a broadcast permission is the check.)
     */
    private fun startMeg(debuggable: Boolean) {
        // Night round S25: no system question at start. Three questions at once, before the first screen and with no reason, could
        // be talked over by Meg and never asked location. Home's "... to set up" leads to Ready to drive, the one calm list:
        // each row says why in one line and asks for its own permission when touched; a No is not asked again by itself.
        // After the first frames: a service started while the main thread is still building the UI can miss Android's 20 s service
        // deadline on a slow unit (seen on the emulator as an ANR kill on every cold start).
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            megStart?.let { window.decorView.removeCallbacks(it) }
            megStart = Runnable { megStart = null; if (lifecycle.currentState.isAtLeast(STARTED)) MegService.start(this) }
                .also { window.decorView.postDelayed(it, MEG_START_DELAY_MS) }
        }
        if (debuggable && megSay == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) { i.getStringExtra("text")?.let { Meg.get(c).inject(it) } }
            }
            registerReceiver(r, IntentFilter(MEG_SAY), Manifest.permission.DUMP, null)
            megSay = r
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MEG) ReadyAccess.answered(this, cancelled = permissions.isEmpty())
        if (requestCode == REQ_MEG && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) MegService.start(this)
    }

    private var megSay: BroadcastReceiver? = null

    companion object {
        const val REQ_MEG = 41
        /** Meg waits this long after start (service and wake word) so the model load stays out of the first frames. */
        const val MEG_START_DELAY_MS = 5_000L
        const val MEG_SAY = "dev.kuntal.cockpit.MEG_SAY"
    }

    /**
     * A launcher answers the HOME key with its home screen. Before this, HOME on Drive/Apps/Settings did nothing (the intent was dropped).
     * The map is the one other screen taken here (a shared place's Go showed whatever was up last): any app can send this intent.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val screen = Nav.of(intent).screen
        if (screen.equals(Dest.Split.name, ignoreCase = true)) MapAsks.ask()
        else if (screen == null && intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.intValue++
    }

    // The same ViewModel CockpitApp gets from viewModel(). Media access and YouTube Music are re-checked when the app comes back
    // (from Settings, the store, a full-screen app), never on a timer.
    private val vm: CockpitViewModel by viewModels()
    /**
     * Also starts Meg's service each time the app comes to the front (idempotent), so "Hey Meg" works after the microphone was
     * allowed later in system settings, and after Android stopped a service it would not let run from the background. The first
     * start waits for the first frames, as in [startMeg].
     */
    /** The microphone at the last look: allowed in a dialog or Android's page, which only paused this screen, Meg starts on return. */
    private var micAllowed: Boolean? = null
    /**
     * The delayed first start of Meg's service (night round S44), one at a time. Leaving within those 5 s used to leave "Hey Meg" deaf:
     * Android gives a microphone service started from the background no microphone. On a pause it starts at once, while the screen
     * is still visible; a start that comes due after the stop does nothing (the next onStart posts it again).
     */
    private var megStart: Runnable? = null
    private val micBack = androidx.lifecycle.LifecycleEventObserver { _, e ->
        val pending = megStart
        if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE && pending != null) {
            window.decorView.removeCallbacks(pending); megStart = null
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { MegService.start(this); Meg.get(this).arm() }
        }
        if (e == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) megStart?.let { window.decorView.removeCallbacks(it); megStart = null }
        if (e != androidx.lifecycle.Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
        val now = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micAllowed == false && now && !DebugHooks.snapshot) MegService.start(this)
        micAllowed = now
    }

    override fun onStart() {
        super.onStart(); meter?.start(); vm.onForeground()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || DebugHooks.snapshot) return
        val wait = if (megPromoted) 0L else MEG_START_DELAY_MS
        megPromoted = true
        megStart?.let { window.decorView.removeCallbacks(it) }
        megStart = Runnable { megStart = null; if (lifecycle.currentState.isAtLeast(STARTED)) { MegService.start(this); Meg.get(this).arm() } }
            .also { window.decorView.postDelayed(it, wait) }
    }

    private var megPromoted = false
    // Behind another app the process can be killed at any moment: what is open of the trip is written now (off the main thread).
    override fun onStop() { meter?.stop(); CockpitCore.current()?.hub?.checkpointNow(); super.onStop() }
    override fun onDestroy() { meter?.release(); megSay?.let { runCatching { unregisterReceiver(it) } }; super.onDestroy() }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * A place shared to Cockpit ([LocationShareActivity]) started a route while the shell was already up: the shell shows the map. Kept
 * until a shell takes it, once: an activity Android had destroyed behind the other app gets the intent before its first composition.
 */
internal object MapAsks {
    private val pending = MutableStateFlow(false)
    fun ask() { pending.value = true }
    /** Runs [show] for each ask, one already waiting included. */
    suspend fun each(show: () -> Unit) { pending.collect { if (pending.compareAndSet(true, false)) show() } }
}

/**
 * The process's Application. It installs [CrashRecord] before anything else runs (and has [SavedState] marked): Meg's service can start the
 * process without the activity (Android restarts a sticky service on its own), and a crash there was lost with the process.
 */
class CockpitApplication : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        CrashRecord.install(java.io.File(filesDir, CrashRecord.FILE))
        registerActivityLifecycleCallbacks(SavedState)
    }

    /** Short of memory: the process may be killed next, so the trip in progress is written now (ADR-0008 part 4). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        CockpitCore.current()?.hub?.checkpointNow()
        dev.kuntal.cockpit.ui.theme.SkinArtCache.trim()
    }
}

/**
 * A crash is written to a file, then handed on to the handler that was there before, so the app still stops (a launcher that
 * carried on after an unknown error could show a frozen speed as live). Nothing is hidden: the next start tells the owner once,
 * logcat has the trace as always, and the file stays for `adb pull` (renamed to [SEEN] once told).
 */
object CrashRecord {
    const val FILE = "last-crash.txt"
    const val SEEN = "last-crash-seen.txt"
    private const val MAX_CHARS = 32_000

    fun install(file: java.io.File) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Recorder) return                        // once per process
        Thread.setDefaultUncaughtExceptionHandler(Recorder(file, previous))
    }

    /** What the file says: when, on which thread, and the whole chain of causes. Bounded, so a deep recursion cannot fill the disk. */
    fun text(thread: String, e: Throwable, atMs: Long): String {
        val trace = java.io.StringWriter().also { e.printStackTrace(java.io.PrintWriter(it)) }.toString()
        // which build and which Android, on top (night round S58): a crash is read against its own build's mapping
        val build = "build ${BuildConfig.VERSION_NAME}, ${BuildConfig.BUILD_TYPE}, Android ${android.os.Build.VERSION.RELEASE}"
        return "$build\ntime $atMs\nthread $thread\n$trace".take(MAX_CHARS)
    }

    /** True once after a run that crashed: the record is renamed to [SEEN] so it is told only once (and still there to read). */
    fun takeEarlier(dir: java.io.File): Boolean {
        val f = java.io.File(dir, FILE)
        if (!f.isFile) return false
        val seen = java.io.File(dir, SEEN)
        seen.delete()
        if (!f.renameTo(seen)) f.delete()
        return true
    }

    private class Recorder(private val file: java.io.File, private val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            // Writing must never replace the real crash with its own: a full or read-only disk is ignored here, and whatever else
            // goes wrong while writing (out of memory again), the crash is still handed on, so the app stops rather than freezes.
            try { file.writeText(text(t.name, e, System.currentTimeMillis())) } catch (_: java.io.IOException) { } catch (_: SecurityException) { }
            finally { previous?.uncaughtException(t, e) }
        }
    }
}

/**
 * The navigation extras of the launch intent, read once. MainActivity is exported (it is the HOME activity), so any app can start it
 * with a Bundle that does not unparcel; DevLaunch.parse survived that, but the extras read after it crashed the launcher.
 */
private data class Nav(val screen: String?, val page: String?, val noBoot: Boolean) {
    companion object {
        fun of(i: Intent): Nav = try {
            Nav(i.getStringExtra("screen")?.take(MAX), i.getStringExtra("page")?.take(MAX), i.getBooleanExtra("noboot", false))
        } catch (_: android.os.BadParcelableException) { Nav(null, null, noBoot = false) }
        private const val MAX = 64
    }
}

/**
 * The head unit plays the splash once per power-on. Its process can be killed while Maps is in front (memory, a vendor task killer,
 * a crash) and the next HOME press played the start-up animation again in the middle of a drive. The phone demo is an app opened
 * from its icon, so it plays on every fresh start there.
 */
private fun splashDue(ctx: Context): Boolean {
    if (BuildConfig.BUILD_TYPE == "demo") return true
    val boot = android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    val prefs = ctx.getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
    if (boot >= 0 && prefs.getInt(SPLASH_BOOT, -1) == boot) return false
    prefs.edit().putInt(SPLASH_BOOT, boot).apply()
    return true
}

private const val SPLASH_PREFS = "cockpit_boot"
private const val SPLASH_BOOT = "splashBoot"
