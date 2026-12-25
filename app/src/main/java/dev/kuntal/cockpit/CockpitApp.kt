package dev.kuntal.cockpit

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.DriveScore
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.HomeTiles
import dev.kuntal.cockpit.data.KeyPress
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.PhoneDemo
import dev.kuntal.cockpit.data.ServiceDue
import dev.kuntal.cockpit.data.ServiceDates
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ShellNav
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.withMaps
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.KeepAwake
import dev.kuntal.cockpit.data.FuelEstimate
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.TripSelection
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.ui.SnapshotFixtures
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.screens.AppsScreen
import dev.kuntal.cockpit.ui.screens.rememberInstalledApps
import dev.kuntal.cockpit.ui.screens.BootScreen
import dev.kuntal.cockpit.ui.screens.CarScreen
import dev.kuntal.cockpit.ui.screens.DemoCall
import dev.kuntal.cockpit.ui.screens.DiagnosticsScreen
import dev.kuntal.cockpit.ui.screens.ServiceScreen
import dev.kuntal.cockpit.ui.screens.DriveExtras
import dev.kuntal.cockpit.ui.screens.DriveHost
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
import dev.kuntal.cockpit.ui.screens.SetupLine
import dev.kuntal.cockpit.ui.screens.MegHooks
import dev.kuntal.cockpit.ui.screens.SettingsScreen
import dev.kuntal.cockpit.ui.screens.LocationAccess
import dev.kuntal.cockpit.ui.screens.SplitMap
import dev.kuntal.cockpit.ui.screens.SplitScreen
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.ui.screens.SoundScreen
import dev.kuntal.cockpit.ui.screens.LouderUi
import dev.kuntal.cockpit.ui.screens.StandbyFace
import dev.kuntal.cockpit.ui.screens.StandbyScreen
import dev.kuntal.cockpit.ui.screens.TripsScreen
import dev.kuntal.cockpit.ui.shell.AppLauncher
import dev.kuntal.cockpit.ui.shell.CallChip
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
import dev.kuntal.cockpit.ui.theme.ready
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.setupLine
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.voice.MegLayer
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.UiStarts
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.ui.shell.FrontAccessCard
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.SplitOutcome
import dev.kuntal.cockpit.voice.core.SplitReplies
import dev.kuntal.cockpit.voice.core.SplitResult
import java.time.ZoneId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CockpitApp(startOn: Dest = Dest.Home, startPage: SettingsPage = SettingsPage.Display, homePresses: Int = 0, boot: Boolean = false, vm: CockpitViewModel = viewModel()) {
    FollowFront()
    val state = vm.state.collectAsStateWithLifecycle()      // pass the State itself: screens read .value in leaf/draw scopes
    val canbox = vm.canbox.collectAsStateWithLifecycle()
    val radar = vm.radar.collectAsStateWithLifecycle()
    val reverse = remember { derivedStateOf { canbox.value?.reverse == true } }
    // Meg's alerts and answers read the car's state as it is now, also while Maps is in front: [state] stops with the screen.
    val live = remember(vm) { object : State<VehicleUiState> { override val value get() = vm.live() } }
    val data by vm.data.collectAsStateWithLifecycle()
    val volume = rememberSystemVolume()
    // Read again on each screen change: a launcher process lives for days (and may have started before the clock was set), and a
    // value taken once made trips from the day it started read "Today" for ever.
    val settings by vm.settings.flow.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val screenState = rememberSaveable {
        mutableStateOf(when {
            (DebugHooks.snapshot && DebugHooks.screen.startsWith("overlay")) || DebugHooks.screen.startsWith("drive-") -> Dest.Drive
            DebugHooks.screen == "phone" || DebugHooks.screen == "phone-call" -> Dest.PhoneDemo
            DebugHooks.screen == "radio" -> Dest.RadioDemo
            DebugHooks.screen == "projection" -> Dest.Projection        // overlays are shot over the Drive screen
            boot && settings.bootSplash && !DebugHooks.snapshot -> Dest.Boot
            startOn == Dest.Maps -> Dest.Split           // as the dock does: "--es screen maps" opened the "Not built yet" page
            else -> startOn
        })
    }
    var screen by screenState
    // "One good start" waits for Home: never a caption under a finger busy on another screen (GoodStartWatch)
    // and only before the first touch (touchedAt, below): once the driver has begun with the screen a hello is in the way
    DisposableEffect(screen) { GoodStartWatch.onHome = screen == Dest.Home; onDispose { GoodStartWatch.onHome = false } }
    val nowMs = remember(screen) { if (DebugHooks.snapshot) SnapshotFixtures.NOW_MS else System.currentTimeMillis() }
    val returnToState = rememberSaveable { mutableStateOf(if (startOn == Dest.Boot || startOn == Dest.Standby) Dest.Home else startOn) }
    val returnTo by returnToState
    val driveViewState = rememberSaveable {
        mutableStateOf(when (DebugHooks.screen) { "drive-boost" -> DriveVariant.Boost; "drive-cruise" -> DriveVariant.Cruise; else -> DriveVariant.Cluster })
    }
    var driveView by driveViewState
    val driveExtras = remember { if (DebugHooks.snapshot) SnapshotFixtures.driveExtras() else DriveExtras() }
    // the Cruise range by the fuel log's mileage, as Meg says it, read again whenever a fill-up is logged
    val stored by dev.kuntal.cockpit.data.StoreChanges.changes.collectAsStateWithLifecycle()
    LaunchedEffect(data, stored) {
        driveExtras.logKmPerL = withContext(Dispatchers.IO) { MegCar.stats(data).kmPerL }
        FuelEstimate.logKmPerL = driveExtras.logKmPerL           // the low-fuel banner's "about N km left", the same figure
    }
    var demoCall by remember { mutableStateOf(if (DebugHooks.screen == "phone-call") DemoCall(PhoneDemo.RECENTS[1].contact) else null) }
    val quickState = rememberSaveable { mutableStateOf(DebugHooks.screen == "quick") }
    var quick by quickState
    val settingsPageState = rememberSaveable { mutableStateOf(startPage) }       // "Edit Home" opens Settings on its Home page
    var settingsPage by settingsPageState
    val pageAsksState = remember { mutableIntStateOf(0) }                        // asked for again after a tap on another page: shown again
    var pageAsks by pageAsksState
    // the same state for Meg's host and hands (CockpitHost.kt, CockpitShell.kt): one owner, read when asked
    val shell = remember { ShellState(screenState, quickState, returnToState, driveViewState, settingsPageState, pageAsksState, reverse) }
    val touch = shell.touch
    val brightness = rememberBrightness()
    val controls = rememberQuickControls()
    val forcedOverlay = remember { if (DebugHooks.snapshot) SnapshotFixtures.overlayFor(DebugHooks.screen) else null }
    val overlay = rememberOverlay(state, canbox, data.demo, volume, screen, quick, forcedOverlay, settings)
    val notices = remember { Notice(vm.takeStartNotice()) }
    var notice by notices
    /** Android's notification-access page: the one grant that lets Cockpit read and control YouTube Music (Media and the split screen). */
    val grantMediaAccess: () -> Unit = {
        // this listener's own switch (Android 11+), else the list of listeners
        val pages = dev.kuntal.cockpit.source.MediaListener.let { listOf(it.accessPage(ctx), it.accessListPage()) }
        val opened = pages.any { page -> dev.kuntal.cockpit.voice.android.AppStarts.start(ctx, page) }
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
    // Boot splash -> first screen: the screen fades in from the background instead of cutting from the big oval to a full Home.
    // Set before the screen changes (UNDISPATCHED), so the new screen's first frame is already under the veil: no one-frame flash.
    val veil = remember { Animatable(0f) }
    val motion = rememberCoroutineScope()
    fun leaveBoot(to: Dest) {
        if (settings.motion != MotionMode.Reduced) {
            motion.launch(start = CoroutineStart.UNDISPATCHED) { veil.snapTo(1f); veil.animateTo(0f, tween(VEIL_MS, easing = FastOutSlowInEasing)) }
        }
        screen = to
    }
    fun wake() = shell.wake()           // any input counts as use: keys and Meg as much as a touch
    val content = remember { if (DebugHooks.snapshot) HomeContent.DEMO else HomeContent.EMPTY }
    SideEffect { DebugHooks.shown = screen.name }

    // The theme's window background is a full-screen fill under everything and is only needed until Compose has drawn its first frames
    // (it is what you see while the process starts). The canvas paints every pixel itself, so drop the fill: one full-screen draw less per frame.
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        (ctx as? Activity)?.window?.setBackgroundDrawable(null)
    }

    fun launch(what: String, nice: String) { if (!AppLauncher.launch(ctx, what)) notice = AppLauncher.refused(what, nice) }
    val locationDenials = remember { intArrayOf(0) }        // after two refusals Android stops asking: Settings is the only way back
    val askLocation = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        // Refused for good (on an earlier day too): Android answers no at once, without a dialog, and the tap would seem to do nothing
        val asksAgain = (ctx as? Activity)?.shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_FINE_LOCATION) == true
        if (granted.values.none { it }) {
            locationDenials[0] = if (asksAgain) locationDenials[0] + 1 else 2
            if (!asksAgain) notice = "Android won't ask again: tap once more to allow location in Settings"
        }
    }
    fun allowLocation() {
        if (locationDenials[0] >= 2) OpenMaps.appSettings(ctx)
        else askLocation.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // Built on the first visit to the split screen, not at start-up: OpenMaps starts the map engine, the router and the GPS feed. They
    // are the process's (one engine, one feed, whatever happens to the activity), so navigation carries on behind other apps.
    val openMaps = remember { lazy { OpenMaps.of(ctx) } }
    val gps = remember { GpsWhileShown(openMaps) }
    // Screen control's "parked only" goes by the car's speed: the adapter's, else the GPS's, held while that setting is on (team maps)
    val speedGps = rememberScreenSpeedGps(ctx, live, settings.screenSpeedGpsWanted(), typing = screen == Dest.Media || screen == Dest.Apps)
    // Louder with speed and start-up volume (backlog 8, team media); snapshot mode keeps the design's frozen volume
    if (!DebugHooks.snapshot) MusicVolumeByDriving(ctx, volume, live, speedGps, settings.speedVolume, settings.startVolume)
    val splitMap = remember {
        lazy {
            val maps = openMaps.value
            SplitMap(
                maps.gps.fix, NavWatch.guide, NavWatch.arrow, maps.surface,
                LocationAccess(
                    allowed = { maps.gps.allowed },
                    ask = ::allowLocation,
                    start = gps::start, stop = gps::stop,
                    enabled = { maps.gps.enabled }, openSettings = { OpenMaps.locationSettings(ctx) },
                ),
                nav = maps.nav,
                openMaps = { launch("maps", "navigation") },
                voiceMuted = maps.voiceMuted, toggleVoice = maps::toggleVoice, voiceFailed = maps.voiceFailed,
                showTraffic = { openTraffic(ctx, maps.gps.lastKnown())?.let { notice = it } },      // Google's traffic, beside Cockpit
            )
        }
    }
    // A drive the unit lost power in goes on without a visit to the map: the engine starts only when there is one
    LaunchedEffect(Unit) {
        if (DebugHooks.snapshot) return@LaunchedEffect
        // how old it is, is told by the clock
        repeat(CLOCK_TRIES) { if (!dev.kuntal.cockpit.data.WallClock.plausible(System.currentTimeMillis())) delay(CLOCK_TRY_MS) }
        val to = withContext(Dispatchers.IO) { OpenMaps.unfinished(ctx) }
        if (to != null && openMaps.value.nav.state.value != NavState.Idle) notice = "Carrying on to ${to.name}"
    }
    LaunchedEffect(Unit) { if (!DebugHooks.snapshot) OpenMaps.preload(ctx) }          // the map's library, not the map
    // The map's GPS stops when the launcher leaves the screen (full Google Maps opened from the split screen kept it at 1 Hz for an
    // invisible map) and starts again when it comes back to the split screen.
    DisposableEffect(lifecycle) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) gps.pause() else if (e == Lifecycle.Event.ON_START) gps.resume()
        }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }
    fun sleep() = shell.sleep()
    val meg = remember { Meg.get(ctx) }
    // The split screen she opened for a trip was left: shown again, it is the driver's own choice (the standby clock only covers it)
    LaunchedEffect(screen) { if (screen != Dest.Split && screen != Dest.Standby) meg.effects.openedSplit = false }
    // HOME and BACK close what is open over the screen first. HOME used to change only the screen under an open quick panel or Meg,
    // and took the rear view away in reverse, which BACK deliberately does not.
    // BACK closes one thing at a time; the HOME key closes everything and goes Home in one press.
    var frontOffer by remember { mutableStateOf(false) }             // the "Display over other apps" card is up (below)
    fun dropFrontOffer() { frontOffer = false; UiStarts.blocked.value = false }        // unanswered: offered again after a new block
    fun rearViewStays() = shell.rearViewStays()      // as the Exit button: the rear view stays while in reverse
    fun home(key: Boolean) {
        wake()
        val inReverse = rearViewStays()
        if (key) {
            quick = false
            if (frontOffer) dropFrontOffer()
            if (meg.ui.value.visible) meg.cancel()
            if (!inReverse) screen = Dest.Home
            return
        }
        when {
            meg.ui.value.visible -> meg.cancel()
            quick -> quick = false
            !inReverse -> screen = Dest.Home
        }
    }
    LaunchedEffect(homePresses) { if (homePresses > 0) home(key = true) }
    fun routedNow() = NavWatch.guide.value != null || (openMaps.isInitialized() && openMaps.value.nav.state.value != NavState.Idle)
    // The screen stays on while driving (KeepAwake): checked every few seconds while Cockpit is on screen, never in snapshots
    val awakeView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(awakeView) {
        if (DebugHooks.snapshot) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var movedAt: Long? = null
            try {
                while (true) {
                    val now = SystemClock.elapsedRealtime()
                    val sim = state.value.link == Link.Simulated
                    val kmh = TurnWatch.speedKmh(ctx)
                    if (KeepAwake.moving(kmh, sim)) movedAt = now
                    awakeView.keepScreenOn = KeepAwake.wanted(screen == Dest.Standby, routedNow(), meg.ui.value.visible, kmh, sim, movedAt?.let { now - it })
                    delay(KEEP_AWAKE_CHECK_MS)
                }
            } finally { awakeView.keepScreenOn = false }                // behind another app, or gone: the phone's timeout decides
        }
    }
    // A talk with Meg is use too: without this the screen went to standby seconds after she answered a parked driver.
    LaunchedEffect(meg) { androidx.compose.runtime.snapshotFlow { meg.ui.value.visible }.collect { if (it) wake() } }
    LaunchedEffect(settings.standbyMin) {
        if (settings.standbyMin == 0) return@LaunchedEffect            // standby off (the default): no 10 s timer at all (PERF-23)
        // Only while the launcher is on screen: behind Maps nothing is touched and it went to sleep there, so coming back showed
        // the clock instead of the screen the driver left. Coming back counts as use.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            wake()
            val speed = LastSpeed()
            var byTimer = false                                        // the clock came from this timer, not the "Screen off" tile
            while (true) {
                delay(10_000)
                val kmh = speed.of(state.value.sample?.speedKmh, SystemClock.elapsedRealtime())
                val routed = routedNow()
                if (screen != Dest.Standby) byTimer = false
                // driving is use (a long untouched drive put the clock over Drive at the first red light), and moving off takes away
                // a clock this timer put up
                if (KeepAwake.moving(kmh, state.value.link == Link.Simulated)) { wake(); if (byTimer) { screen = returnTo; byTimer = false } }
                val busy = screen == Dest.Standby || screen == Dest.Boot || meg.ui.value.visible || routed     // never over the next turn
                if (!busy && Standby.shouldSleep(SystemClock.elapsedRealtime() - touch[0], settings.standbyMin, kmh)) { sleep(); byTimer = true }
            }
        }
    }
    // Every request for a screen (dock, Home's tiles, Meg) goes through ShellNav: true only when something really opened, so Meg
    // never says "Opening Radio" on a unit that has no radio app.
    fun open(name: String): Boolean = when (val r = ShellNav.route(name, data.demo, Dest.names(settings.carData), AppLauncher.hasPhone(ctx)) { AppLauncher.launch(ctx, it) }) {
        is ShellNav.Route.Show -> { screen = Dest.valueOf(r.dest); true }
        is ShellNav.Route.App -> true
        is ShellNav.Route.Missing -> { notice = "No ${r.what} app found on this unit"; false }
        ShellNav.Route.Unknown -> false
    }
    fun go(d: Dest) { open(d.name) }
    // A shared place's Go while Cockpit runs: its route is on the map, so the map is shown (the rear view stays in reverse)
    LaunchedEffect(Unit) { MapAsks.each { wake(); quick = false; if (!rearViewStays()) go(Dest.Split) } }

    // Meg (docs/VOICE.md): she changes screens, volume and music in here; Maps, calls and YouTube Music she hands to their apps.
    // A launcher is never "finished" by BACK: from a sub-screen it goes Home, on Home it does nothing. Finishing the activity cleared the
    // ViewModel, which closed the adapter link and reset every trip counter (see docs/reviews/monkey.md, MONKEY-14).
    // BACK closes what is open over the screen first (Meg, the quick panel): it used to change the screen underneath and leave them up.
    BackHandler(enabled = true) { home(key = false) }
    val tasks = remember { TaskLauncher(ctx.applicationContext) }       // YouTube Music from the Media screen (in the window when there is one)
    val phone = rememberPhoneHost(tasks) { notice = it }                // calls, with Cockpit kept on the screen (PhoneHost)
    val callNow = rememberCallNow()
    fun openShortcut(pkg: String) {
        if (InstalledApps.launch(ctx, AppEntry("", pkg, ""))) InstalledApps.remember(ctx, pkg) else notice = "That app isn't installed any more"
    }
    // A "Call ..." shortcut on Home: the contact from this unit's phone book, through the same hand-off as Meg's call, with no question
    // first. What she would say when it cannot go through (no SIM, blocked behind another app, no phone app) shows as a notice.
    fun callContact(id: Long) = io.launch {
        val allowed = dev.kuntal.cockpit.voice.android.ContactsReader.granted(ctx)
        val who = withContext(Dispatchers.IO) { HomeContacts.find(ctx, id) }
        val number = who?.numbers?.let { n -> n.firstOrNull { it.type == dev.kuntal.cockpit.voice.core.NumberType.Mobile } ?: n.firstOrNull() }
        if (who == null || number == null) {
            notice = if (allowed) "That contact isn't on this unit any more" else "Allow Contacts for Cockpit to call from Home"
            return@launch
        }
        phone.call(number.number, who.name)
    }
    // Home's "Go home" / "Go to work": the place saved on Cockpit's map, driven to at once; none saved yet opens the place search there
    var searchOnMap by remember { mutableStateOf<dev.kuntal.cockpit.data.SavedKind?>(null) }
    fun driveToSaved(work: Boolean) {
        val nav = openMaps.value.nav
        val kind = if (work) dev.kuntal.cockpit.data.SavedKind.Work else dev.kuntal.cockpit.data.SavedKind.Home
        val place = nav.saved.value[kind]
        if (place != null) nav.go(place) else searchOnMap = kind              // the search, choosing the place to save (S21)
        go(Dest.Split)
    }
    // Home's Maps tile at the usual hour (PM item 4): a saved place as Home's Home / Work shortcuts start it, a recent one on our map
    fun driveUsual(g: dev.kuntal.cockpit.data.UsualTile.Go) = when (g) {
        is dev.kuntal.cockpit.data.UsualTile.Go.Saved -> driveToSaved(g.kind == dev.kuntal.cockpit.data.SavedKind.Work)
        is dev.kuntal.cockpit.data.UsualTile.Go.Place -> { openMaps.value.nav.go(g.place); go(Dest.Split) }
    }
    // Home's side-by-side tile: the saved pair, run as Apps' "last pair" runs it, or Apps to choose one
    fun splitPair() = io.launch {
        // after a cold start the app list has not been read yet: read it off the main thread, as Apps does
        val apps = InstalledApps.lastQuery.ifEmpty { withContext(Dispatchers.IO) { InstalledApps.query(ctx) } }
        val (l, r) = HomeParts.splitPair(apps, settings.splitLeft, settings.splitRight) ?: return@launch go(Dest.Apps)
        val out = tasks.splits.split(l.pkg, r.pkg)
        if (out != SplitOutcome.Windows) notice = SplitReplies(Lang.En).said(SplitResult(out, l.label, r.label))
    }
    // Meg routes on the open map (OpenMaps is built on her first route, not at start-up). Her own effects then bring the split screen,
    // and the app if it is behind another, to the front: changing the screen here would make her skip that.
    // A place the open map cannot find (or look up without internet) goes to Google Maps, as before there was a map.
    // A route ready while Android keeps Cockpit behind another app: a notice to tap (team maps), taken down once Cockpit is in front
    val megNavigator = remember {
        dev.kuntal.cockpit.source.OpenMapsNavigator(
            openMaps,
            notice = { dev.kuntal.cockpit.source.RouteNotice.show(ctx, it) },
            clearNotice = { dev.kuntal.cockpit.source.RouteNotice.clear(ctx) },
        ) { wake(); quick = false }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { dev.kuntal.cockpit.source.RouteNotice.clear(ctx) }
    val night = rememberNightColours(vm.settings, canbox) { notice = it }
    val nightColours by night.shown
    // Meg's hands on the shell itself: the quick panel's controls, Drive's faces, the map, the logs (CockpitActs)
    val acts = CockpitActs(
        LiveShell(
            ctx, shell, ShellParts(brightness, controls, night, overlay, splitMap, { data }, settings.carData),
            goTo = ::open, export = { trips -> notice = exportTrips(trips) },
        ),
    )
    val parking = remember { parkingHost(ctx) }
    // the car half is one class (MegCar.kt), so the everyday tests run what the app runs
    val car = CarHost(data, { live.value }, { canbox.value })
    val host = CockpitHost(
        ctx, vm.settings, shell, acts, HostParts(
            megNavigator, volume, { data }, live, speedGps, lifecycle, goTo = ::open, recent = vm.recentSearches,
        ), car, parking,
    )
    meg.host = host
    val megHooks = remember(meg) {
        MegHooks(meg.memos, meg.wakeCheck, meg::retryWake, meg::pickVoice, meg::setChat, meg.voiceStatus, meg::refreshVoice)
    }
    DisposableEffect(meg) { onDispose { meg.host = null } }
    // Later than the first frames: arming loads the ~37 MB Vosk model, which competed with cold start on the unit's SoC.
    LaunchedEffect(meg) { if (!DebugHooks.snapshot) { delay(MainActivity.MEG_START_DELAY_MS); meg.arm() } }
    // Car alerts and usual trips are decided in the process (CarWatch, started by CockpitCore), so they go on behind other apps.
    // Hold PICKUP on the steering wheel: Meg listens (the backup to "Hey Meg").
    LaunchedEffect(canbox) {
        var last: KeyPress? = null
        androidx.compose.runtime.snapshotFlow { canbox.value?.key }.collect { k ->
            if (k?.wakesMeg(last) == true) { wake(); meg.begin() }
            last = k
        }
    }

    // "Display over other apps", offered once, after Android hid a screen Meg started from behind another app (FrontAccess)
    val startBlocked by UiStarts.blocked.collectAsStateWithLifecycle()
    LaunchedEffect(startBlocked, screen) {
        val onScreen = screen != Dest.Boot && screen != Dest.Standby       // not over the splash or the standby clock
        if (onScreen && !DebugHooks.snapshot && FrontAccess.shouldOffer(ctx, startBlocked)) frontOffer = true
    }
    fun answerFrontOffer(allow: Boolean) {
        frontOffer = false; FrontAccess.markAsked(ctx)
        if (allow && !FrontAccess.openPage(ctx)) notice = "No such settings page on this unit"
    }
    // Meg's run overlay over other apps (ADR-0016): follows ScreenRuns for the life of the process, started once from here
    DisposableEffect(Unit) {
        dev.kuntal.cockpit.ui.shell.ScreenRunWindow.start(ctx)
        onDispose { dev.kuntal.cockpit.ui.shell.ScreenRunWindow.stop() }      // no follower or window outlives the screen
    }
    // Meg's panel over other apps: shown only while Cockpit's own screen is not in front, so there are never two of her
    // tied to this composition: a recreated activity's Meg is followed, a destroyed one's never (no follower outlives the screen)
    DisposableEffect(meg) {
        dev.kuntal.cockpit.ui.shell.MegPanelWindow.start(ctx, meg.ui, close = { meg.cancel() }, pick = meg::pick)
        onDispose { dev.kuntal.cockpit.ui.shell.MegPanelWindow.stop() }
    }
    // The way back from an app or settings page opened from here
    DisposableEffect(Unit) {
        dev.kuntal.cockpit.ui.shell.BackWindow.start(ctx)
        onDispose { dev.kuntal.cockpit.ui.shell.BackWindow.stop() }
    }
    DisposableEffect(lifecycle) {
        val front = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) {
                dev.kuntal.cockpit.ui.shell.MegPanelWindow.setFront(true)
                dev.kuntal.cockpit.voice.android.OpenedApps.backInFront()      // the app that covered the whole screen is behind now
                // back by hand from an app: said once, as a notice (a card here would itself stand in the way)
                if (dev.kuntal.cockpit.voice.android.Away.over.value && FrontAccess.tellOfTheButton(ctx)) notice = FrontAccess.BUTTON_NEEDS
                dev.kuntal.cockpit.voice.android.Away.back()
            }
            if (e == Lifecycle.Event.ON_STOP) {
                dev.kuntal.cockpit.ui.shell.MegPanelWindow.setFront(false)
                dev.kuntal.cockpit.voice.android.Away.left()
            }
        }
        lifecycle.addObserver(front)
        onDispose { lifecycle.removeObserver(front) }      // the follower stops with the composition (above): nothing to show
    }
    // A pop-up window over Cockpit (S24 pop-up view) takes the focus while Cockpit stays started: her panel shows over it instead
    val rootView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(rootView) {
        val focus = android.view.ViewTreeObserver.OnWindowFocusChangeListener { dev.kuntal.cockpit.ui.shell.MegPanelWindow.setFocused(it) }
        rootView.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        onDispose { rootView.viewTreeObserver.removeOnWindowFocusChangeListener(focus); dev.kuntal.cockpit.ui.shell.MegPanelWindow.setFocused(true) }
    }
    val panelUp by dev.kuntal.cockpit.ui.shell.MegPanelWindow.showing.collectAsState()
    val homeKnown = remember { HomeExtras() }           // Home's record tiles as last read: shown at once when Home comes back
    val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()     // only Standby keeps what it covers: see below
    LaunchedEffect(screen) { if (screen != Dest.Standby) Dest.entries.filter { it != screen }.forEach { screens.removeState(it.name) } }
    val ownColours by OwnLook.colours.collectAsStateWithLifecycle()          // the look made from the driver's picture changes with it
    // the day's look is worked out again whenever the screen changes (a wake from standby on a new day, too), never mid-screen
    val today = remember(nowMs) { java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
    val look = remember(settings.theme, settings.themePlan, today, nightColours, ownColours) { ThemeChoices.now(settings, nightColours, today) }
    val palette = remember(look, nightColours) { look.palette.let { if (nightColours) it.night() else it } }
    DesignCanvas(ready(palette), open = screen == Dest.Home || screen == Dest.Standby, bar = screen != Dest.Boot, plain = StandbyFace.plain) {
        CompositionLocalProvider(LocalSettings provides settings) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); touch[0] = SystemClock.elapsedRealtime(); GoodStartWatch.touchedAt = touch[0] }
                }
            }) {
                // Standby and back keeps the screen's own state (Settings' page, Apps' search): a tap wakes to the screen it left
                screens.SaveableStateProvider(screen.name) { when (screen) {
                    Dest.Home -> { HomeRoute(
                        state, content, data.media, canbox, settings.tempUnit, settings.homeTiles,
                        extras = { homeExtras(ctx, data, settings, canbox.value?.odometerKm, clockNow(nowMs)) },
                        // no reading yet: the adapter's page, or in Cockpit Lite whatever keeps the GPS from giving a speed
                        onConnect = {
                            if (settings.carData) { settingsPage = SettingsPage.Connections; screen = Dest.Settings }
                            else when (gpsWait(ctx)) {
                                GpsWait.NotAllowed, GpsWait.Approximate -> allowLocation()
                                GpsWait.SwitchedOff -> OpenMaps.locationSettings(ctx)
                                GpsWait.Searching -> go(Dest.Trips)
                            }
                        },
                        known = homeKnown, usual = rememberUsual(data, settings.megRoutines),
                        fuelRange = { pct -> dev.kuntal.cockpit.data.FuelEstimate.range(pct, driveExtras.logKmPerL, driveExtras.avg)?.km },
                    ) { a ->
                        when (a) {
                            is HomeAction.Go -> go(a.dest)
                            is HomeAction.Launch -> if (!AppLauncher.launch(ctx, a.what)) notice = AppLauncher.notFound(a.what)
                            is HomeAction.OpenApp -> openShortcut(a.pkg)
                            HomeAction.Split -> splitPair()
                            HomeAction.Edit -> { settingsPage = SettingsPage.Home; pageAsks++; screen = Dest.Settings }
                            HomeAction.AllowMedia -> grantMediaAccess()
                            is HomeAction.Call -> callContact(a.contactId)
                            is HomeAction.Drive -> driveToSaved(a.work)
                            is HomeAction.Usual -> driveUsual(a.go)
                        }
                    }
                    // first days: "Microphone to set up" while it or location is missing (settings' SetupLine)
                    if (!DebugHooks.snapshot) SetupLine({ settingsPage = SettingsPage.Ready; pageAsks++; screen = Dest.Settings }, setupLine(homeScene()))
                    }
                    Dest.Drive -> DriveHost(state, driveView, { driveView = it }, driveExtras)
                    Dest.Car -> CarScreen(canbox) { screen = Dest.Parking }
                    Dest.Parking -> ParkingScreen(radar, reverse, onExit = { screen = Dest.Car }, onOpenCamera = { launch("camera", "camera") })
                    Dest.Diagnostics -> {
                        val zone = java.time.ZoneId.systemDefault()
                        val rows = { odo: Int? -> ServiceDue.rows(data.service.all(), odo, data.trips.all(), clockNow(nowMs), zone) }
                        val mark = { item: String ->
                            notice = if (MegCar.markServiced(data, item, MegCar.realOdo(data, canbox.value?.odometerKm))) {
                                ServiceItems.name(item) + " recorded as done today"
                            } else MegCar.CLOCK_NOT_SET
                        }
                        val dated = { item: String, d: java.time.LocalDate ->
                            val expiry = ServiceDates.byExpiry(item)
                            notice = if (MegCar.markServicedOn(data, item, d, MegCar.realOdo(data, canbox.value?.odometerKm), clockNow(nowMs), zone, expiry)) {
                                ServiceItems.name(item) + if (expiry) " runs out ${ServiceDates.say(d)}" else " recorded as done ${ServiceDates.say(d)}"
                            } else MegCar.CLOCK_NOT_SET
                        }
                        if (settings.carData) {
                            DiagnosticsScreen(
                                state, data.diag, service = rows, odoKm = { canbox.value?.odometerKm }, onMarkService = mark, onDateService = dated,
                            )
                        }
                        else ServiceScreen({ rows(null) }, mark, dated)
                    }
                    Dest.Sound -> {
                        val engine = EngineSoundUi(
                            settings.engineStyle, settings.engineVolume,
                            onStyle = { st -> vm.settings.update { it.copy(engineStyle = st) } },
                            onLevel = { v -> vm.settings.update { it.copy(engineVolume = v) } },
                        )
                        val louder = LouderUi(settings.speedVolume, { v -> vm.settings.update { it.copy(speedVolume = v) } })
                        SoundScreen(data.audio, volume, engine, louder) { launch("eq", "equalizer") }
                    }
                    Dest.Trips -> TripsScreen(
                        state, data, nowMs, java.time.ZoneId.systemDefault(), { trips -> exportTrips(trips) }, { notice = it },
                        clock = { clockNow(nowMs) }, odoKm = { canbox.value?.odometerKm },
                        gps = if (settings.carData) GpsWait.Searching else rememberGpsWait(state),
                    )
                    Dest.Media -> {
                        val eq = data.audio?.state?.collectAsStateWithLifecycle()
                        // YouTube Music's library and install state live in the ViewModel: asked once per session, re-checked on resume
                        // (a refused or missing service just hides the panel)
                        val library = remember { vm.musicLibrary() }
                        val installed by vm.musicInstalled.collectAsStateWithLifecycle()
                        // the last searches outlive the process (an ignition cycle on the unit): one store per composition of Media
                        val recentSearches = vm.recentSearches      // one list, which Meg's songs reach too (night M7)
                        val music = remember(library, installed) {
                            MusicApp(
                                installed = installed, library = library,
                                onShow = { if (!tasks.showApp(TaskLauncher.YOUTUBE_MUSIC)) notice = "Couldn't open YouTube Music" },
                                onGet = { if (!tasks.openStore(TaskLauncher.YOUTUBE_MUSIC)) notice = "No app store or browser on this unit" },
                                // as "Hey Meg, play …": YouTube Music starts it, and this screen comes back once it plays
                                onSearch = { q -> meg.play(q)?.let { notice = it } },
                                recent = recentSearches,
                            )
                        }
                        MediaRoute(
                            data.media, volume, eq?.value?.preset,
                            onSound = { if (settings.carData) screen = Dest.Sound else launch("eq", "equalizer") },      // the unit's own, without ours
                            onRadio = { open("radio"); Unit }.takeIf { data.demo },      // no radio app can be started yet: only the demo's radio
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
                        key(settingsPage, pageAsks) { SettingsScreen(settings, link, { change -> vm.settings.update(change) }, settingsPage, meg = megHooks) }
                        DisposableEffect(Unit) { onDispose { if (screen != Dest.Standby) settingsPage = startPage } }   // the next visit opens where it used to
                    }
                    Dest.Phone -> PhoneRoute(phone, callNow)
                    Dest.PhoneDemo -> PhoneDemoScreen(demoCall, { demoCall = DemoCall(it) }, { demoCall = null }, { notice = it })
                    Dest.RadioDemo -> RadioDemoScreen({ launch("radio", "radio") }, { notice = it })
                    Dest.Projection -> ProjectionDemoScreen({ launch("maps", "navigation") }) { notice = it }
                    Dest.Split -> {
                        SplitScreen(
                            splitMap.value, data.media, night = nightColours, grantAccess = grantMediaAccess,
                            askDestination = { if (!meg.askDestination()) meg.begin() }, startSetting = searchOnMap,
                            canListen = { !meg.inCall },
                        ) {
                            val got = tasks.isInstalled(TaskLauncher.YOUTUBE_MUSIC)
                            val opened = if (got) tasks.showApp(TaskLauncher.YOUTUBE_MUSIC) else tasks.openStore(TaskLauncher.YOUTUBE_MUSIC)
                            if (!opened) notice = "Couldn't open YouTube Music"
                        }
                        LaunchedEffect(Unit) { searchOnMap = null }          // asked once: the next visit opens on the map as usual
                    }
                    Dest.Boot -> BootScreen { leaveBoot(returnTo.takeIf { it != Dest.Boot } ?: startOn.takeIf { it != Dest.Boot } ?: Dest.Home) }
                    Dest.Standby -> StandbyScreen(state, canbox, lastTripKm(data)) { touch[0] = SystemClock.elapsedRealtime(); screen = returnTo }
                    else -> NotYet(screen) { home(key = true) }
                } }
                // What is open over the screen closes first: Meg, then the quick panel, then a call or coolant card (Decline / OK).
                // Composed only while one is open, so it registers after the screen's own handlers (the Home slot chooser has one)
                // and the newest handler, this one, wins.
                val card = overlay.shown.value.firstOrNull { it.lane == dev.kuntal.cockpit.data.Lane.Card }
                // Meg's visibility only, collected: reading meg.ui.value here would not recompose when she appears
                val megUp by remember(meg) { meg.ui.map { it.visible }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
                // Meg up: the keyboard goes and nothing keeps the focus, or she sat under it (S22: "Set destination with Meg", Settings)
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                LaunchedEffect(megUp) { if (megUp) { keyboard?.hide(); focus.clearFocus(force = true) } }
                val chrome = screen != Dest.Boot && screen != Dest.Standby
                val overScreen = megUp || quick || card != null
                if (overScreen || (frontOffer && chrome)) BackHandler {
                    when {
                        meg.ui.value.visible -> meg.cancel()             // drawn over the card, so it goes first
                        frontOffer && chrome -> answerFrontOffer(allow = false)
                        quick -> quick = false
                        card != null -> overlay.dismiss(card)
                        // Meg closed on her own a moment ago and this handler is not gone yet (it goes at the next frame): the
                        // BACK is the screen's, not swallowed (it did nothing, and the driver had to press it twice).
                        else -> home(key = false)
                    }
                }
                val open = screen == Dest.Home && homeScene() != null          // a picture that fills Home goes on under the bars
                val turn = rememberTurnLine(ctx, screen != Dest.Split, settings.speedUnit == dev.kuntal.cockpit.data.SpeedUnit.MPH)
                if (chrome) StatusBar(
                    state, volume.level, onMeg = { meg.begin() }, muted = { volume.muted }, open = open,
                    onTap = { quick = !quick }, turn = turn, onTurn = { quick = false; go(Dest.Split) },   // the next turn but on Maps (S12)
                )
                if (chrome && callNow != null) {
                    CallChip(callNow, narrow = turn.value != null, onOpen = { quick = false; go(Dest.Phone) }, onButton = { phone.button(callNow) })
                }
                if (chrome && screen != Dest.Parking) Dock(screen, open) { quick = false; go(it) }   // the parking view uses the whole width (no dock)
                VeilLayer(veil)
                if (quick && chrome) QuickPanel(
                    brightness, volume, controls, nightColours,
                    // the tile shows the colours on screen; over an automatic look it flips them only until that look changes
                    onNight = night::toggle,
                    onStandby = { sleep() }, onSettings = { quick = false; screen = Dest.Settings },
                    onDashcam = { quick = false; launch("dashcam", "dash cam") },
                    onSimulator = {
                        val real = settings.realSource      // the adapter last used: the host is never blank, so it used to be Wi-Fi every time
                        if (settings.source == SourceKind.Simulator) { if (real == null) notice = "Choose an OBD adapter in Settings first" else vm.settings.update { it.copy(source = real) } }
                        else vm.settings.update { it.copy(source = SourceKind.Simulator) }
                    },
                    onEditHome = { quick = false; settingsPage = SettingsPage.Home; pageAsks++; screen = Dest.Settings },
                    onNotice = { notice = it }, onClose = { quick = false }, bannerUp = overlay.banner.value != null,
                    dockShown = screen != Dest.Parking,
                )
                OverlayLayer(overlay, onAnswer = overlay.dismiss, onDecline = overlay.dismiss, safety = false)
                if (frontOffer && chrome) FrontAccessCard(
                    onAllow = { answerFrontOffer(allow = true) }, onLater = { answerFrontOffer(allow = false) },
                    onExpire = ::dropFrontOffer,
                )
                // collects inside: a partial transcript recomposes only the layer. Not while her panel is up (a pop-up over Cockpit)
                if (!panelUp) MegLayer(meg.ui, onDismiss = { meg.cancel() }, onPick = meg::pick)
                SafetyLayer(overlay)                                   // a door open while moving shows over Meg too
                if (DebugHooks.perf || settings.perfOverlay) PerfOverlay()
                // Notices go through the overlay queue: their own lane, clear of the banners, cards, Meg and the quick panel's sliders.
                // Not during the boot splash (a notice raised at start, "Cockpit restarted after an error", waits for the first real
                // screen), and the same words asked for again are posted again (notices.seq).
                // Nor while Meg's layer is up: "No radio app found" raised as she answers ran its 2.5 s out under her caption and was
                // gone when she closed. It waits and shows, whole, once she has.
                val booting = screen == Dest.Boot
                LaunchedEffect(notice, notices.seq, booting, megUp) {
                    if (!booting && !megUp) notice?.let { OverlayBus.post(Overlay.Notice(it)); notice = null }
                }
                // The test seam: the notice the driver can read now (the pill on screen), not the one waiting to be posted.
                LaunchedEffect(overlay) {
                    androidx.compose.runtime.snapshotFlow { overlay.shown.value.firstNotNullOfOrNull { it as? Overlay.Notice }?.text }
                        .collect { DebugHooks.notice = it }
                }
            }
        }
    }
}

/**
 * A screen this build has no page for (reached by a launch extra such as "--es screen phone"). It used to be a big title and
 * "Not built yet" with no way out but the dock: now it says so in words a driver understands and offers the way Home.
 */
@Composable
private fun NotYet(d: Dest, onHome: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.at(24, 236).width(1120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(d.icon, 64, p.sky)
        Txt(d.label, 56, 64, p.text, Modifier.padding(top = 24.dp), CockpitFonts.Condensed, FontWeight.SemiBold, TextAlign.Center)
        Txt("This screen isn't part of this version of Cockpit", 22, 30, p.dim, Modifier.padding(top = 8.dp), align = TextAlign.Center)
    }
    PillBtn(444, 480, 280, "Back to Home", onHome, h = 64, ic = Ic.Home, primary = true)
}

/** The fade from the boot splash: the background colour over everything, from opaque to clear. Drawn only while it runs. */
@Composable
private fun VeilLayer(veil: Animatable<Float, *>) {
    val on by remember { derivedStateOf { veil.value > 0f } }
    if (!on) return
    val bg = LocalPalette.current.bg
    Box(Modifier.fillMaxSize().drawBehind { drawRect(bg.copy(alpha = veil.value)) })     // read in draw: no recomposition per frame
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
    tiles: List<HomeTile>, extras: () -> Map<HomeTile, Shortcut>, onConnect: () -> Unit, known: HomeExtras,
    usual: State<dev.kuntal.cockpit.data.UsualTile.Usual?>, fuelRange: (Double?) -> Double?, onAction: (HomeAction) -> Unit,
) {
    // Service, mileage, last trip and the side-by-side pair read files and the app list, off the main thread: again whenever a
    // trip, fill-up or service record is written (StoreChanges), so a trip ending or fuel logged by voice shows while Home is on.
    // [known] outlives Home: coming back shows the last values at once; "Loading" only before the first read after a cold start.
    val latestExtras = rememberUpdatedState(extras)
    val stored by dev.kuntal.cockpit.data.StoreChanges.changes.collectAsStateWithLifecycle()
    val words = rememberTileWords()
    LaunchedEffect(tiles, stored, words) {
        known.value = if (tiles.any { it !in HomeLayout.DEFAULT_TILES }) withContext(Dispatchers.IO) { latestExtras.value() } else emptyMap()
    }
    val extra = known.value.orEmpty()
    // only the climate is read from the Canbox here: a frame that changes nothing else must not recompose Home
    val climate by remember { derivedStateOf { canbox.value?.climate } }
    val playing = remember(media) { media?.state ?: MutableStateFlow<MediaState?>(null) }.collectAsStateWithLifecycle()
    // The card's text and buttons change with the track or play / pause only: the position (once a second) is left out here and read
    // by the live layer through [elapsed], so a tick redraws two leaves instead of recomposing Home and re-recording its static layer.
    // with the cover sent with this very track: a new track without one shows the placeholder, never the last song's cover
    val track by remember { derivedStateOf { playing.value?.let { s -> s.nowPlaying?.copy(elapsedSec = 0, art = s.art) } } }
    // A route on the open map or in Google Maps: the Maps tile names it instead of asking "Where to?". Only a change of what the tile
    // says recomposes Home (the minutes left), not every GPS fix.
    val ctx = LocalContext.current
    val built by OpenMaps.built.collectAsStateWithLifecycle()      // a map built after Home showed (Meg's route) is read too
    val nav = remember(built) { OpenMaps.running(ctx)?.nav?.state ?: MutableStateFlow<NavState>(NavState.Idle) }.collectAsStateWithLifecycle()
    val guide = NavWatch.guide.collectAsStateWithLifecycle()
    val route by remember { derivedStateOf { HomeContent.routeTile(nav.value, guide.value) } }
    val live = if (DebugHooks.snapshot) base else HomeContent.live(base, track, climate?.let { CanboxState(climate = it) }, tempUnit)
    val noAccess = remember(media) { media?.accessNeeded ?: MutableStateFlow(false) }.collectAsStateWithLifecycle()
    // the route while one runs, else the usual trip about now (PM item 4), else the tile exactly as before
    val content = live.withMaps(route, usual.value).copy(extra = extra, mediaAccess = media != null && noAccess.value)
    val elapsed = remember { { playing.value?.positionSec ?: 0 } }
    HomeScreen(
        state, content, onAction, onPrev = { media?.prev() }, onPlayPause = { media?.toggle() }, onNext = { media?.next() },
        elapsed = if (DebugHooks.snapshot) null else elapsed, onSplitPair = { onAction(HomeAction.Split) }, onConnect = onConnect,
        gps = if (LocalSettings.current.carData) GpsWait.Searching else rememberGpsWait(state), fuelRange = fuelRange,
    )
}


/**
 * What the record tiles' words depend on besides the records: the day ("Today" becomes "Yesterday" past midnight), the distance unit,
 * the clock and the side-by-side pair. They are read again when any changes (S24), not only on a new record.
 */
@Composable
private fun rememberTileWords(): List<Any> {
    val today by androidx.compose.runtime.produceState(java.time.LocalDate.now()) {
        while (true) { delay(DAY_CHECK_MS); value = java.time.LocalDate.now() }       // the same day recomposes nothing
    }
    return LocalSettings.current.let { listOf(today, it.speedUnit, it.clock, it.splitLeft, it.splitRight) }
}

/** The next turn for the status bar ([TurnLine]): Google's while it guides, else our map's; null on Maps itself or with no route. */
@Composable
private fun rememberTurnLine(ctx: android.content.Context, shown: Boolean, miles: Boolean): State<dev.kuntal.cockpit.data.TurnLine?> {
    val built by OpenMaps.built.collectAsStateWithLifecycle()
    val nav = remember(built) { OpenMaps.running(ctx)?.nav?.state ?: MutableStateFlow<NavState>(NavState.Idle) }.collectAsStateWithLifecycle()
    val guide = NavWatch.guide.collectAsStateWithLifecycle()
    return remember(shown, miles) { derivedStateOf { if (shown) dev.kuntal.cockpit.data.TurnLine.of(nav.value, guide.value, miles) else null } }
}

/** The tiles whose words are read from the records: the owner's three, and in Cockpit Lite the right column's too. */
private val Settings.homeTiles: List<HomeTile> get() = if (carData) home.tiles else (home.tiles + HomeTile.LITE_COLUMN).distinct()

private const val VEIL_MS = 320
private const val CLOCK_TRIES = 30
private const val CLOCK_TRY_MS = 10_000L

/** The words on the Home tiles that come from the app's own records. Off the main thread: it reads the stores and the app list. */
private fun homeExtras(ctx: android.content.Context, data: CockpitData, s: Settings, odoKm: Int?, nowMs: Long): Map<HomeTile, Shortcut> {
    val zone = ZoneId.systemDefault()
    val tiles = s.homeTiles
    return buildMap {
        if (HomeTile.Service in tiles) put(HomeTile.Service, HomeTiles.service(MegCar.service(data, odoKm, nowMs)))
        if (HomeTile.Mileage in tiles) put(HomeTile.Mileage, HomeTiles.mileage(MegCar.stats(data, nowMs)))
        if (HomeTile.LastTrip in tiles) {
            put(HomeTile.LastTrip, HomeTiles.lastTrip(data.trips.all().maxByOrNull { it.startMs }, nowMs, zone, s.speedUnit, s.clock))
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

/** The record tiles' last read, kept across visits to Home (null until the first read after a cold start). */
private class HomeExtras {
    var value by mutableStateOf<Map<HomeTile, Shortcut>?>(null)
}

/** The notice pill's text. Setting it, even to the words already shown, bumps [seq], so its 2.5 s start again from that moment. */
private class Notice(first: String?) {
    private val text = mutableStateOf(first)
    var seq by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String? = text.value
    operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String?) { text.value = value; seq++ }
}

/**
 * The speed standby goes by. While the adapter is lost or reconnecting there is no reading at all, and "no reading" counted as
 * parked, so a link that dropped on the motorway let the screen go to standby at 100 km/h. The last real reading stands in for
 * [HOLD_MS] after it.
 */
private class LastSpeed {
    private var kmh: Double? = null
    private var atMs = 0L
    fun of(reading: Double?, nowMs: Long): Double? {
        if (reading != null) { kmh = reading; atMs = nowMs; return reading }
        return kmh?.takeIf { nowMs - atMs < HOLD_MS }
    }
    private companion object { const val HOLD_MS = 120_000L }
}

/** The split screen's GPS: on while the map wants it AND the launcher is on screen. */
private class GpsWhileShown(private val maps: Lazy<OpenMaps>) {
    private var wanted = false
    private var paused = false
    fun start(): Boolean { wanted = true; return paused || maps.value.gps.hold(OpenMaps.SCREEN) }
    fun stop() { wanted = false; if (maps.isInitialized()) maps.value.gps.release(OpenMaps.SCREEN) }
    fun pause() { paused = true; if (maps.isInitialized()) maps.value.gps.release(OpenMaps.SCREEN) }
    fun resume() { paused = false; if (wanted) maps.value.gps.hold(OpenMaps.SCREEN) }
}

/** The newest trip's distance for Standby, read again whenever a trip is saved (it stayed on the trip before the app started). */
@Composable
private fun lastTripKm(data: CockpitData): Double? {
    val n by dev.kuntal.cockpit.data.StoreChanges.changes.collectAsStateWithLifecycle()
    return remember(data, n) { data.trips.all().firstOrNull()?.distanceKm }
}

private const val KEEP_AWAKE_CHECK_MS = 5_000L
private const val DAY_CHECK_MS = 60_000L
