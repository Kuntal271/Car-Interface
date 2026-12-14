package dev.kuntal.cockpit

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DayNight
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.Headlights
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.DriveScore
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeTiles
import dev.kuntal.cockpit.data.KeyPress
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.PhoneDemo
import dev.kuntal.cockpit.data.Place
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.ServiceDue
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.TripSelection
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.data.seekBy
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.ui.SnapshotFixtures
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.screens.AppsScreen
import dev.kuntal.cockpit.ui.screens.rememberInstalledApps
import dev.kuntal.cockpit.ui.screens.BootScreen
import dev.kuntal.cockpit.ui.screens.CarScreen
import dev.kuntal.cockpit.ui.screens.DemoCall
import dev.kuntal.cockpit.ui.screens.DiagnosticsScreen
import dev.kuntal.cockpit.ui.screens.DriveExtras
import dev.kuntal.cockpit.ui.screens.DriveHost
import dev.kuntal.cockpit.ui.screens.DriveScreen
import dev.kuntal.cockpit.ui.screens.EngineSoundUi
import dev.kuntal.cockpit.ui.screens.HomeAction
import dev.kuntal.cockpit.ui.screens.HomeParts
import dev.kuntal.cockpit.ui.screens.HomeScreen
import dev.kuntal.cockpit.ui.screens.MediaRoute
import dev.kuntal.cockpit.ui.screens.MusicApp
import dev.kuntal.cockpit.ui.screens.ParkingScreen
import dev.kuntal.cockpit.ui.screens.PhoneDemoScreen
import dev.kuntal.cockpit.ui.screens.ProjectionDemoScreen
import dev.kuntal.cockpit.ui.screens.QuickPanel
import dev.kuntal.cockpit.ui.screens.RadioDemoScreen
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.screens.MegHooks
import dev.kuntal.cockpit.ui.screens.SettingsScreen
import dev.kuntal.cockpit.ui.screens.LocationAccess
import dev.kuntal.cockpit.ui.screens.MapTiles
import dev.kuntal.cockpit.ui.screens.SplitMap
import dev.kuntal.cockpit.ui.screens.SplitScreen
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.source.TileCache
import dev.kuntal.cockpit.ui.screens.SoundScreen
import dev.kuntal.cockpit.ui.screens.StandbyScreen
import dev.kuntal.cockpit.ui.screens.TripsScreen
import dev.kuntal.cockpit.ui.shell.AppLauncher
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.Dock
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.ui.shell.OverlayLayer
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.ui.shell.SafetyLayer
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.ui.shell.StatusBar
import dev.kuntal.cockpit.ui.shell.TripExport
import dev.kuntal.cockpit.ui.shell.rememberBrightness
import dev.kuntal.cockpit.ui.shell.rememberOverlay
import dev.kuntal.cockpit.ui.shell.rememberPendingExport
import dev.kuntal.cockpit.ui.shell.rememberQuickControls
import dev.kuntal.cockpit.ui.shell.rememberSystemVolume
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.voice.MegLayer
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Loop
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.SplitOutcome
import dev.kuntal.cockpit.voice.core.SplitReplies
import dev.kuntal.cockpit.voice.core.SplitResult
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CockpitApp(startOn: Dest = Dest.Home, startPage: SettingsPage = SettingsPage.Display, homePresses: Int = 0, boot: Boolean = false, vm: CockpitViewModel = viewModel()) {
    val state = vm.state.collectAsStateWithLifecycle()      // pass the State itself: screens read .value in leaf/draw scopes
    val canbox = vm.canbox.collectAsStateWithLifecycle()
    val radar = vm.radar.collectAsStateWithLifecycle()
    val reverse = remember { derivedStateOf { canbox.value?.reverse == true } }
    val data by vm.data.collectAsStateWithLifecycle()
    val volume = rememberSystemVolume()
    val nowMs = remember { if (DebugHooks.snapshot) SnapshotFixtures.NOW_MS else System.currentTimeMillis() }
    val settings by vm.settings.flow.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var screen by rememberSaveable {
        mutableStateOf(when {
            (DebugHooks.snapshot && DebugHooks.screen.startsWith("overlay")) || DebugHooks.screen.startsWith("drive-") -> Dest.Drive
            DebugHooks.screen == "phone" || DebugHooks.screen == "phone-call" -> Dest.PhoneDemo
            DebugHooks.screen == "radio" -> Dest.RadioDemo
            DebugHooks.screen == "projection" -> Dest.Projection        // overlays are shot over the Drive screen
            boot && settings.bootSplash && !DebugHooks.snapshot -> Dest.Boot
            else -> startOn
        })
    }
    var returnTo by rememberSaveable { mutableStateOf(if (startOn == Dest.Boot || startOn == Dest.Standby) Dest.Home else startOn) }
    var driveView by rememberSaveable {
        mutableStateOf(when (DebugHooks.screen) { "drive-boost" -> DriveVariant.Boost; "drive-cruise" -> DriveVariant.Cruise; else -> DriveVariant.Cluster })
    }
    val driveExtras = remember { if (DebugHooks.snapshot) SnapshotFixtures.driveExtras() else DriveExtras() }
    var demoCall by remember { mutableStateOf(if (DebugHooks.screen == "phone-call") DemoCall(PhoneDemo.RECENTS[1].contact) else null) }
    var quick by remember { mutableStateOf(DebugHooks.screen == "quick") }
    var settingsPage by rememberSaveable { mutableStateOf(startPage) }       // "Edit Home" opens Settings on its Home page
    val touch = remember { longArrayOf(SystemClock.elapsedRealtime()) }
    val brightness = rememberBrightness()
    val controls = rememberQuickControls()
    val forcedOverlay = remember { if (DebugHooks.snapshot) SnapshotFixtures.overlayFor(DebugHooks.screen) else null }
    val overlay = rememberOverlay(state, canbox, data.demo, volume, screen, quick, forcedOverlay, settings)
    var notice by remember { mutableStateOf<String?>(null) }
    /** Android's notification-access page: the one grant that lets Cockpit read and control YouTube Music (Media and the split screen). */
    val grantMediaAccess: () -> Unit = {
        // this listener's own switch (Android 11+), else the list of listeners
        val pages = dev.kuntal.cockpit.source.MediaListener.let { listOf(it.accessPage(ctx), it.accessListPage()) }
        val opened = pages.any { page -> runCatching { ctx.startActivity(page.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        if (!opened) notice = "No access page on this unit: use adb (docs/INSTALL.md)"
    }
    // Trip export: the system save dialog (USB stick, Downloads...), or the app's own folder when the unit has no such dialog.
    // The pending trips are saved as ids (STRESS-17): the dialog's answer can arrive after a rotation or a process death.
    var pendingExport by rememberPendingExport()
    val csvDocument = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")
    // The CSV is written off the UI thread (PERF-18): the point of the feature is a USB stick, which can stall for hundreds of ms.
    val io = rememberCoroutineScope()
    val exportPicker = androidx.activity.compose.rememberLauncherForActivityResult(csvDocument) { uri ->
        val trips = TripSelection.resolve(pendingExport, data.trips); pendingExport = LongArray(0)
        when {
            uri == null -> notice = "Export cancelled"
            trips.isEmpty() -> notice = "Nothing to export: the trips are gone"
            else -> io.launch { notice = withContext(Dispatchers.IO) { TripExport.write(ctx, uri, trips) } }
        }
    }
    val exportTrips: (List<dev.kuntal.cockpit.data.TripRecord>) -> String = { trips ->
        try { pendingExport = TripSelection.ids(trips); exportPicker.launch(TripExport.fileName()); "Choose where to save the CSV" }
        catch (_: android.content.ActivityNotFoundException) {
            pendingExport = LongArray(0)
            io.launch { notice = withContext(Dispatchers.IO) { TripExport.save(ctx, trips) } }
            "Saving the CSV…"
        }
    }
    // HOME is a key, not a touch: it restarts the idle clock itself, or Standby put the unit back to sleep within 10 s
    LaunchedEffect(homePresses) { if (homePresses > 0) { touch[0] = SystemClock.elapsedRealtime(); quick = false; screen = Dest.Home } }
    val content = remember { if (DebugHooks.snapshot) HomeContent.DEMO else HomeContent.EMPTY }

    // The theme's window background is a full-screen fill under everything and is only needed until Compose has drawn its first frames
    // (it is what you see while the process starts). The canvas paints every pixel itself, so drop the fill: one full-screen draw less per frame.
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        (ctx as? Activity)?.window?.setBackgroundDrawable(null)
    }

    fun launch(what: String, nice: String) { if (!AppLauncher.launch(ctx, what)) notice = "No $nice app found on this unit" }
    val askLocation = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { }
    val splitMap = remember {
        val tiles = TileCache(ctx.applicationContext)
        val gps = LocationFeed(ctx.applicationContext)
        SplitMap(
            gps.fix, NavWatch.guide, NavWatch.arrow,
            object : MapTiles {
                override val loaded = tiles.loaded
                override fun tile(z: Int, x: Int, y: Int, dark: Boolean) = tiles.tile(z, x, y, dark)
            },
            LocationAccess(
                allowed = { gps.allowed },
                ask = { askLocation.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) },
                start = gps::start, stop = gps::stop,
            ),
            openMaps = { launch("maps", "navigation") },
        )
    }
    fun sleep() { returnTo = screen; screen = Dest.Standby; quick = false }
    LaunchedEffect(settings.standbyMin) {
        if (settings.standbyMin == 0) return@LaunchedEffect            // standby off (the default): no 10 s timer at all (PERF-23)
        while (true) {
            delay(10_000)
            val idleMs = SystemClock.elapsedRealtime() - touch[0]
            if (screen != Dest.Standby && screen != Dest.Boot && Standby.shouldSleep(idleMs, settings.standbyMin, standbySpeed(state.value))) sleep()
        }
    }
    fun go(d: Dest) = when (d) {
        Dest.Phone -> if (data.demo) screen = Dest.PhoneDemo else launch("phone", "phone")       // demo: the in-app stand-in; off: the unit's own app
        Dest.Maps -> screen = Dest.Split              // the cockpit's own map and music; Google Maps navigates behind it
        else -> screen = d
    }

    // Meg (docs/VOICE.md): she changes screens, volume and music in here; Maps, calls and YouTube Music she hands to their apps.
    val meg = remember { Meg.get(ctx) }
    // A launcher is never "finished" by BACK: from a sub-screen it goes Home, on Home it does nothing. Finishing the activity cleared the
    // ViewModel, which closed the adapter link and reset every trip counter (see docs/reviews/monkey.md, MONKEY-14).
    // BACK closes what is open over the screen first (Meg, the quick panel): it used to change the screen underneath and leave them up.
    BackHandler(enabled = true) {
        when {
            meg.ui.value.visible -> meg.cancel()
            quick -> quick = false
            screen == Dest.Parking && reverse.value -> Unit           // as the Exit button: the rear view stays while in reverse
            screen == Dest.Standby -> { touch[0] = SystemClock.elapsedRealtime(); screen = returnTo }      // as a tap, and awake again
            else -> screen = Dest.Home
        }
    }
    val tasks = remember { TaskLauncher(ctx.applicationContext) }       // YouTube Music from the Media screen (in the window when there is one)
    fun openShortcut(pkg: String) {
        if (InstalledApps.launch(ctx, AppEntry("", pkg, ""))) InstalledApps.remember(ctx, pkg) else notice = "That app isn't installed any more"
    }
    // Home's side-by-side tile: the saved pair, run as Apps' "last pair" runs it, or Apps to choose one
    fun splitPair() = io.launch {
        // after a cold start the app list has not been read yet: read it off the main thread, as Apps does
        val apps = InstalledApps.lastQuery.ifEmpty { withContext(Dispatchers.IO) { InstalledApps.query(ctx) } }
        val (l, r) = HomeParts.splitPair(apps, settings.splitLeft, settings.splitRight) ?: return@launch go(Dest.Apps)
        val out = tasks.splits.split(l.pkg, r.pkg)
        if (out != SplitOutcome.Windows) notice = SplitReplies(Lang.En).said(SplitResult(out, l.label, r.label))
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val host = object : MegHost {
        override fun openScreen(screen: String) {
            quick = false
            when (screen) {
                "radio" -> if (data.demo) go(Dest.RadioDemo) else launch("radio", "radio")
                else -> Dest.entries.firstOrNull { it.name.equals(screen, ignoreCase = true) }?.let { go(it) }
            }
        }
        override val volumeMax get() = volume.max
        override fun setVolume(level: Int) = volume.set(level)          // Meg already speaks the unit's own scale (PlanContext.volumeMax)
        override fun stepVolume(step: Int) {
            val scaled = Math.round(step * volume.max / 30f).let { if (it == 0) step.coerceIn(-1, 1) else it }      // at least one notch
            volume.set(volume.level.value + scaled)
        }
        override fun mute(on: Boolean) = volume.setMuted(on)
        override fun media(op: MediaOp): Boolean {
            val m = data.media?.takeIf { it.state.value != null } ?: return false      // no player: Meg must not say "done"
            when (op) { MediaOp.Play -> m.play(); MediaOp.Pause -> m.pause(); MediaOp.Next -> m.next(); MediaOp.Prev -> m.prev() }
            return true
        }
        override fun control(ctl: MediaCtl): Boolean {
            val m = data.media?.takeIf { it.state.value != null } ?: return false      // no player: Meg must not say "done"
            return when (ctl) {
                is MediaCtl.SeekBy -> m.seekBy(ctl.sec)
                MediaCtl.Restart -> m.state.value?.canSeek == true && run { m.seekTo(0); true }
                is MediaCtl.Shuffle -> { m.setShuffle(ctl.on); true }
                is MediaCtl.Repeat -> {
                    m.setRepeat(when (ctl.mode) { Loop.Off -> RepeatMode.Off; Loop.One -> RepeatMode.One; Loop.All -> RepeatMode.All })
                    true
                }
                is MediaCtl.Like -> m.like(ctl.up)
            }
        }
        override val inFront get() = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        override val onSplit get() = screen == Dest.Split
        override fun car() = MegCar.car(state.value, data)
        override fun fuel() = MegCar.fuel(data)
        override fun logFuel(litres: Double, rupees: Int?, odoKm: Int?): Boolean = MegCar.log(data, litres, rupees, odoKm)
        override fun service() = MegCar.service(data, canbox.value?.odometerKm)
        override fun markServiced(item: String): Boolean = MegCar.markServiced(data, item, canbox.value?.odometerKm)
        override fun clockSet(): Boolean = WallClock.plausible(System.currentTimeMillis())
        override fun drive() = DriveScore.facts(data.trips.all(), System.currentTimeMillis(), ZoneId.systemDefault())
    }
    meg.host = host
    val megHooks = remember(meg) {
        MegHooks(meg.memos, meg.wakeCheck, meg::retryWake, meg::pickVoice, meg::setChat, meg.voiceStatus, meg::refreshVoice)
    }
    DisposableEffect(meg) { onDispose { meg.host = null } }
    // Later than the first frames: arming loads the ~37 MB Vosk model, which competed with cold start on the unit's SoC.
    LaunchedEffect(meg) { if (!DebugHooks.snapshot) { delay(MainActivity.MEG_START_DELAY_MS); meg.arm() } }
    CarAlertsEffect(ctx, meg, state, data, settings.spokenAlerts) { canbox.value?.odometerKm }
    RoutinesEffect(ctx, meg, state, settings.megRoutines, data.demo)
    // Hold PICKUP on the steering wheel: Meg listens (the backup to "Hey Meg").
    LaunchedEffect(canbox) {
        var last: KeyPress? = null
        androidx.compose.runtime.snapshotFlow { canbox.value?.key }.collect { k ->
            if (k?.wakesMeg(last) == true) meg.begin()
            last = k
        }
    }

    val autoNight by rememberNight(settings.nightLook, canbox)
    // The quick panel's Night tile over an automatic look (Sunset, Lights) flips the colours until that look changes by itself, and
    // leaves the setting alone: one tap at night must not keep the next night in day colours. Saved as "look:automatic value".
    var flipped by rememberSaveable { mutableStateOf<String?>(null) }
    val flipKey = "${settings.nightLook}:$autoNight"
    LaunchedEffect(flipKey) { if (flipped != null && flipped != flipKey) flipped = null }
    val nightColours = if (flipped == flipKey) !autoNight else autoNight
    fun toggleNight() = when (settings.nightLook) {
        NightLook.Always, NightLook.Never -> vm.settings.update { it.copy(nightLook = if (nightColours) NightLook.Never else NightLook.Always) }
        else -> { flipped = if (flipped == flipKey) null else flipKey; notice = nightNotice(settings.nightLook, !nightColours, flipped != null) }
    }
    val palette = remember(settings.theme, nightColours) { ThemeChoices.resolve(settings.theme).palette.let { if (nightColours) it.night() else it } }
    DesignCanvas(palette) {
        CompositionLocalProvider(LocalSettings provides settings) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touch[0] = SystemClock.elapsedRealtime() } }
            }) {
                when (screen) {
                    Dest.Home -> HomeRoute(
                        state, content, data.media, canbox, settings.tempUnit, settings.home.tiles,
                        extras = { homeExtras(ctx, data, settings, canbox.value?.odometerKm, clockNow(nowMs)) },
                        onConnect = { settingsPage = SettingsPage.Connections; screen = Dest.Settings },
                    ) { a ->
                        when (a) {
                            is HomeAction.Go -> go(a.dest)
                            is HomeAction.Launch -> if (!AppLauncher.launch(ctx, a.what)) notice = AppLauncher.notFound(a.what)
                            is HomeAction.OpenApp -> openShortcut(a.pkg)
                            HomeAction.Split -> splitPair()
                            HomeAction.Edit -> { settingsPage = SettingsPage.Home; screen = Dest.Settings }
                        }
                    }
                    Dest.Drive -> DriveHost(state, driveView, { driveView = it }, driveExtras)
                    Dest.Car -> CarScreen(canbox) { screen = Dest.Parking }
                    Dest.Parking -> ParkingScreen(radar, reverse, onExit = { screen = Dest.Car }, onOpenCamera = { launch("camera", "camera") })
                    Dest.Diagnostics -> DiagnosticsScreen(
                        state, data.diag,
                        service = { odo -> ServiceDue.rows(data.service.all(), odo, data.trips.all(), clockNow(nowMs), java.time.ZoneId.systemDefault()) },
                        odoKm = { canbox.value?.odometerKm },
                        onMarkService = { item ->
                            notice = if (MegCar.markServiced(data, item, canbox.value?.odometerKm)) {
                                ServiceItems.name(item) + " recorded as done today"
                            } else MegCar.CLOCK_NOT_SET
                        },
                    )
                    Dest.Sound -> {
                        val engine = EngineSoundUi(
                            settings.engineStyle, settings.engineVolume,
                            onStyle = { st -> vm.settings.update { it.copy(engineStyle = st) } },
                            onLevel = { v -> vm.settings.update { it.copy(engineVolume = v) } },
                        )
                        SoundScreen(data.audio, volume, engine) { launch("eq", "equalizer") }
                    }
                    Dest.Trips -> TripsScreen(
                        state, data, nowMs, java.time.ZoneId.systemDefault(), { trips -> exportTrips(trips) }, { notice = it },
                        clock = { clockNow(nowMs) },
                    )
                    Dest.Media -> {
                        val eq = data.audio?.state?.collectAsStateWithLifecycle()
                        // YouTube Music's library and install state live in the ViewModel: asked once per session, re-checked on resume
                        // (a refused or missing service just hides the panel)
                        val library = remember { vm.musicLibrary() }
                        val installed by vm.musicInstalled.collectAsStateWithLifecycle()
                        val music = remember(library, installed) {
                            MusicApp(
                                installed = installed, library = library,
                                onShow = { if (!tasks.showApp(TaskLauncher.YOUTUBE_MUSIC)) notice = "Couldn't open YouTube Music" },
                                onGet = { if (!tasks.openStore(TaskLauncher.YOUTUBE_MUSIC)) notice = "No app store or browser on this unit" },
                                onSearch = { q ->
                                    val i = dev.kuntal.cockpit.source.playFromSearchIntent(TaskLauncher.YOUTUBE_MUSIC, q)
                                    if (i == null || runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                                        notice = "Couldn't search YouTube Music"
                                    }
                                },
                            )
                        }
                        MediaRoute(
                            data.media, volume, eq?.value?.preset,
                            onSound = { screen = Dest.Sound },
                            onRadio = { if (data.demo) screen = Dest.RadioDemo else launch("radio", "radio") },
                            onOpenPlayer = { launch("media", "media") },
                            music = music,
                            onGrantAccess = grantMediaAccess,
                        )
                    }
                    Dest.Apps -> {
                        val loaded by rememberInstalledApps()
                        val apps = loaded.orEmpty()
                        var recents by remember { mutableStateOf(InstalledApps.recents(ctx)) }
                        val pair = remember(apps, settings.splitLeft, settings.splitRight) {
                            val l = apps.firstOrNull { it.pkg == settings.splitLeft }
                            val r = apps.firstOrNull { it.pkg == settings.splitRight }
                            if (l != null && r != null) l to r else null
                        }
                        fun split(l: AppEntry, r: AppEntry) {
                            val out = tasks.splits.split(l.pkg, r.pkg)
                            if (out != SplitOutcome.Windows) notice = SplitReplies(Lang.En).said(SplitResult(out, l.label, r.label))
                        }
                        AppsScreen(
                            apps, recents, loading = loaded == null,
                            onLaunch = { a ->
                                if (InstalledApps.launch(ctx, a)) { InstalledApps.remember(ctx, a.pkg); recents = InstalledApps.recents(ctx) }
                                else notice = "Couldn't open ${a.label}"
                            },
                            lastPair = pair?.let { (l, r) -> l.label + " + " + r.label },
                            onLastPair = { pair?.let { (l, r) -> split(l, r) } },
                            onSplit = ::split,
                        )
                    }
                    Dest.Settings -> {
                        val link by remember { derivedStateOf { state.value.link } }        // only a link change recomposes the page
                        // keyed on the page asked for: Edit Home (quick panel) while Settings is already open must still land on Home
                        key(settingsPage) { SettingsScreen(settings, link, { change -> vm.settings.update(change) }, settingsPage, meg = megHooks) }
                        DisposableEffect(Unit) { onDispose { settingsPage = startPage } }       // the next visit opens where it used to
                    }
                    Dest.PhoneDemo -> PhoneDemoScreen(demoCall, { demoCall = DemoCall(it) }, { demoCall = null }, { notice = it })
                    Dest.RadioDemo -> RadioDemoScreen({ launch("radio", "radio") }, { notice = it })
                    Dest.Projection -> ProjectionDemoScreen({ launch("maps", "navigation") }) { notice = it }
                    Dest.Split -> SplitScreen(splitMap, data.media, grantAccess = grantMediaAccess) { launch("media", "media") }
                    Dest.Boot -> BootScreen { screen = returnTo.takeIf { it != Dest.Boot } ?: startOn.takeIf { it != Dest.Boot } ?: Dest.Home }
                    Dest.Standby -> StandbyScreen(state, canbox, remember(data) { data.trips.all().firstOrNull()?.distanceKm }) { touch[0] = SystemClock.elapsedRealtime(); screen = returnTo }
                    else -> NotYet(screen)
                }
                // What is open over the screen closes first: Meg, then the quick panel, then a call or coolant card (Decline / OK).
                // Composed only while one is open, so it registers after the screen's own handlers (the Home slot chooser has one)
                // and the newest handler, this one, wins.
                val card = overlay.shown.value.firstOrNull { it.lane == dev.kuntal.cockpit.data.Lane.Card }
                // Meg's visibility only, collected: reading meg.ui.value here would not recompose when she appears
                val megUp by remember(meg) { meg.ui.map { it.visible }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
                if (megUp || quick || card != null) BackHandler {
                    when {
                        meg.ui.value.visible -> meg.cancel()
                        quick -> quick = false
                        card != null -> overlay.dismiss(card)
                    }
                }
                val chrome = screen != Dest.Boot && screen != Dest.Standby
                if (chrome) StatusBar(state, volume.level, onMeg = { meg.begin() }) { quick = !quick }
                if (chrome && screen != Dest.Parking) Dock(screen) { quick = false; go(it) }      // the parking view uses the whole width (design: no dock)
                if (quick && chrome) QuickPanel(
                    brightness, volume, controls, nightColours,
                    // the tile shows the colours on screen; over an automatic look it flips them only until that look changes
                    onNight = ::toggleNight,
                    onStandby = { sleep() }, onSettings = { quick = false; screen = Dest.Settings },
                    onDashcam = { quick = false; launch("dashcam", "dash cam") },
                    onSimulator = {
                        val real = settings.realSource      // the adapter last used: the host is never blank, so it used to be Wi-Fi every time
                        if (settings.source == SourceKind.Simulator) { if (real == null) notice = "Choose an OBD adapter in Settings first" else vm.settings.update { it.copy(source = real) } }
                        else vm.settings.update { it.copy(source = SourceKind.Simulator) }
                    },
                    onEditHome = { quick = false; settingsPage = SettingsPage.Home; screen = Dest.Settings },
                    onNotice = { notice = it }, onClose = { quick = false }, bannerUp = overlay.banner.value != null,
                    dockShown = screen != Dest.Parking,
                )
                OverlayLayer(overlay, onAnswer = overlay.dismiss, onDecline = overlay.dismiss, safety = false)
                MegLayer(meg.ui, onDismiss = { meg.cancel() })        // collects inside: a partial transcript recomposes only the layer
                SafetyLayer(overlay)                                   // a door open while moving shows over Meg too
                if (DebugHooks.perf || settings.perfOverlay) PerfOverlay()
                // notices go through the overlay queue: their own lane, clear of the banners, cards, Meg and the quick panel's sliders
                LaunchedEffect(notice) { notice?.let { OverlayBus.post(Overlay.Notice(it)); notice = null } }
            }
        }
    }
}

@Composable
private fun NotYet(d: Dest) {
    val p = LocalPalette.current
    Txt(d.label, 96, 110, p.text, Modifier.at(24, 330).width(1120.dp), CockpitFonts.Condensed, FontWeight.SemiBold, TextAlign.Center)
    Txt("Not built yet", 24, 30, p.dim, Modifier.at(24, 450).width(1120.dp), align = TextAlign.Center)
}

/** Debug overlay (launch with --ez perf true): the live frame statistics and the gate verdict. */
@Composable
private fun PerfOverlay() {
    val p = LocalPalette.current
    val sum by Perf.summary.collectAsStateWithLifecycle()
    val mode by Perf.mode.collectAsStateWithLifecycle()
    val ok = sum.meetsGate()
    val idle = sum.count == 0                                  // nothing measured yet is not a failure
    // In the 24 px margin under the cards: covers nothing.
    Row(
        Modifier.at(24, 777).size(1120.dp, 22.dp).background(p.bg),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(
            "p50 %.1f   p99 %.1f   max %.1f ms   >12 ms %.1f%%   missed %.1f%%   %s   %s".format(sum.p50, sum.p99, sum.max, sum.over12Pct, sum.missedPct, if (idle) "WAITING" else if (ok) "PASS" else "FAIL", mode),
            18, 22, if (idle) p.dim else if (ok) p.cyan else p.warn, weight = FontWeight.SemiBold,
        )
    }
}

/**
 * Home with its tiles fed by the media and Canbox sources. A route of its own, so that a media position tick (once a second while
 * something plays) recomposes Home only, never the whole app. Snapshot mode keeps the design's fixed values.
 */
@Composable
private fun HomeRoute(
    state: State<VehicleUiState>, base: HomeContent, media: MediaSource?, canbox: State<CanboxState?>, tempUnit: TempUnit,
    tiles: List<HomeTile>, extras: () -> Map<HomeTile, Shortcut>, onConnect: () -> Unit, onAction: (HomeAction) -> Unit,
) {
    // Service, mileage, last trip and the side-by-side pair read files and the app list: once per visit to Home, off the main thread.
    val latestExtras = rememberUpdatedState(extras)
    var extra by remember { mutableStateOf(emptyMap<HomeTile, Shortcut>()) }
    LaunchedEffect(tiles) {
        extra = if (tiles.any { it !in HomeLayout.DEFAULT_TILES }) withContext(Dispatchers.IO) { latestExtras.value() } else emptyMap()
    }
    val playing = remember(media) { media?.state ?: MutableStateFlow<MediaState?>(null) }.collectAsStateWithLifecycle()
    // The card's text and buttons change with the track or play / pause only: the position (once a second) is left out here and read
    // by the live layer through [elapsed], so a tick redraws two leaves instead of recomposing Home and re-recording its static layer.
    val track by remember { derivedStateOf { playing.value?.nowPlaying?.copy(elapsedSec = 0) } }
    val content = (if (DebugHooks.snapshot) base else HomeContent.live(base, track, canbox.value, tempUnit)).copy(extra = extra)
    val elapsed = remember { { playing.value?.positionSec ?: 0 } }
    HomeScreen(
        state, content, onAction, onPrev = { media?.prev() }, onPlayPause = { media?.toggle() }, onNext = { media?.next() },
        elapsed = if (DebugHooks.snapshot) null else elapsed, onSplitPair = { onAction(HomeAction.Split) }, onConnect = onConnect,
    )
}

/**
 * Whether the night colours are on: re-checked every half minute and at once when the headlights change. Its value changes only when
 * day turns to night or back, so the tree recomposes twice a day, not every tick. Snapshot runs keep the day colours unless the
 * setting says Always, so screenshots do not depend on the hour they were taken.
 */
@Composable
private fun rememberNight(look: NightLook, canbox: State<CanboxState?>): State<Boolean> {
    val use = if (DebugHooks.snapshot && look != NightLook.Always) NightLook.Never else look
    fun now(lights: Headlights?): Boolean {
        val zone = ZoneId.systemDefault()
        val t = ZonedDateTime.now(zone)
        return DayNight.night(use, lights, t, Place.of(zone, t))
    }
    val night = remember { mutableStateOf(now(canbox.value?.headlights)) }
    LaunchedEffect(use) {
        androidx.compose.runtime.snapshotFlow { canbox.value?.headlights }.collectLatest { lights ->
            while (true) { night.value = now(lights); delay(NIGHT_CHECK_MS) }
        }
    }
    return night
}

private const val NIGHT_CHECK_MS = 30_000L

/** The speed Standby goes by: a link lost mid-drive counts as moving (no reading is not proof of being parked). */
private fun standbySpeed(s: VehicleUiState): Double? = s.sample?.speedKmh ?: if (s.link == Link.Lost) Standby.MOVING_KMH else null

/** What the Night tile says when it overrides an automatic look, so the driver knows it will not stay that way. */
private fun nightNotice(look: NightLook, night: Boolean, overridden: Boolean): String {
    val colours = if (night) "Night colours" else "Day colours"
    if (!overridden) return "$colours: back to automatic"
    val until = when { look == NightLook.Headlights -> "the headlights change"; night -> "sunset"; else -> "sunrise" }
    return "$colours until $until"
}

/** The words on the Home tiles that come from the app's own records. Off the main thread: it reads the stores and the app list. */
private fun homeExtras(ctx: android.content.Context, data: CockpitData, s: Settings, odoKm: Int?, nowMs: Long): Map<HomeTile, Shortcut> {
    val zone = ZoneId.systemDefault()
    val tiles = s.home.tiles
    return buildMap {
        if (HomeTile.Service in tiles) put(HomeTile.Service, HomeTiles.service(MegCar.service(data, odoKm, nowMs)))
        if (HomeTile.Mileage in tiles) put(HomeTile.Mileage, HomeTiles.mileage(MegCar.stats(data, nowMs)))
        if (HomeTile.LastTrip in tiles) {
            put(HomeTile.LastTrip, HomeTiles.lastTrip(data.trips.all().maxByOrNull { it.startMs }, nowMs, zone, s.speedUnit))
        }
        if (HomeTile.DriveScore in tiles) put(HomeTile.DriveScore, HomeTiles.driveScore(data.trips.all(), nowMs, zone))
        if (HomeTile.SideBySide in tiles) {
            val apps = InstalledApps.lastQuery.ifEmpty { InstalledApps.query(ctx) }
            fun label(pkg: String) = apps.firstOrNull { it.pkg == pkg }?.label
            put(HomeTile.SideBySide, HomeTiles.sideBySide(label(s.splitLeft), label(s.splitRight)))
        }
    }
}

/** Now, for the figures that follow the calendar (fuel this month, service due dates); frozen in snapshot mode like the rest. */
private fun clockNow(startMs: Long) = if (DebugHooks.snapshot) startMs else System.currentTimeMillis()
