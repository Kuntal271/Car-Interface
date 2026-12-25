package dev.kuntal.cockpit.monkey

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.android.FreeformWindow
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness.Companion.HEAD_UNIT
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.MegPanelWindow
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.UiStarts
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.lang.ref.WeakReference
import java.time.Duration

/**
 * Seeded storms that look at the screen after every step, not only for a crash. MonkeyTest asks "did it throw, does the dock still
 * change the picture"; this asks, after each random action, whether what is on screen can be true: the lit screen is the one the dock
 * says, the settings page shows the stored values, Meg is there exactly once and only in one place, nothing is up that BACK cannot
 * put away. The finger aims at real controls (the click targets of the semantics tree), so it gets deep into the app, and the world
 * changes under it: permissions, installed apps, a full disk, a stuck writer thread, window sizes, process death.
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*InvariantStormTest*' -Pmonkey=600 -PmonkeySeed=7      (steps per storm, first seed)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class InvariantStormTest {
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_STEPS
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val storms = mutableListOf<Pair<Long, MonkeyHarness>>()
    /** How often each check had something to look at: a storm whose checks never ran would pass for nothing. */
    private val pagesRead = sortedMapOf<String?, Int>(nullsFirst())
    private val screensSeen = sortedMapOf<String, Int>()
    private var captionsRead = 0
    private val built = mutableListOf<WeakReference<MainActivity>>()

    @Before fun setUp() {
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings() }
        Meg.get(app).cancel()
        OverlayBus.drain()
        UiStarts.blocked.value = false
        PACKAGES.forEach(::install)
    }

    @After fun report() {
        storms.forEach { runCatching { it.second.finish() } }
        RuntimeEnvironment.setFontScale(1f)
        UiStarts.blocked.value = false
        SettingsStore.get(app).update { Settings() }
        Meg.get(app).cancel()
        OverlayBus.drain()
        val all = storms.flatMap { (s, m) -> m.failures.map { s to it } }
        println("invariants: looked at $screensSeen, settings pages $pagesRead, her captions $captionsRead")
        println("invariants: ${storms.sumOf { it.second.events }} events, ${all.size} failures")
        if (all.isNotEmpty()) fail(
            "invariants broken ${all.size} times:\n" + all.groupBy { it.second.signature }.entries.joinToString("\n") { (sig, fs) ->
                "  ${fs.size}x $sig\n     seeds ${fs.map { it.first }.distinct().take(SEEDS_SHOWN)}, first ${fs.first().second.phase}#${fs.first().second.step}"
            },
        )
    }

    @Test fun theFullApp() = storm(seed, car = true)

    @Test fun cockpitLite() = storm(seed + LITE_SEED, car = false)

    /** A hundred screens made and thrown away: no listener, no receiver and no activity may be left behind by any of them. */
    @Test fun nothingIsLeftBehindByAScreenThatIsGone() {
        val m = harness(seed + LEAK_SEED)
        m.phase("leaks")
        m.start("Home"); note(m)
        fun visit() { for (s in listOf(1, 3, 5, 6, 7, 0)) { m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * s); m.idle(VISIT_MS) } }
        m.act("warm up") { visit(); m.recreate(); note(m); visit() }
        val receivers = shadowOf(app).registeredReceivers.size
        val threads = Thread.activeCount()
        repeat(maxOf(REBUILDS, n / 10)) { i ->
            m.act("rebuild $i") { if (i % 2 == 0) m.recreate() else m.processDeath(); note(m); if (i % 5 == 0) visit() }
        }
        m.act("count") {
            val now = shadowOf(app).registeredReceivers
            check(now.size <= receivers) { "receivers grew $receivers -> ${now.size}: ${now.groupingBy { it.broadcastReceiver.javaClass.name }.eachCount()}" }
            check(Thread.activeCount() <= threads + THREAD_SLACK) { "threads grew $threads -> ${Thread.activeCount()}: ${names()}" }
        }
        m.act("collect") {
            repeat(GC_ROUNDS) { m.idle(LONG_IDLE_MS); System.gc(); Thread.sleep(GC_PAUSE_MS) }
            val alive = built.count { it.get()?.isDestroyed == true }
            check(alive <= ALIVE_SLACK) { "$alive of ${built.size} destroyed activities are still held" }
        }
    }

    private fun names() = Thread.getAllStackTraces().keys.groupingBy { it.name.filterNot(Char::isDigit) }.eachCount().filter { it.value > 1 }

    // ---------------------------------------------------------------- the storm

    private fun harness(s: Long) = MonkeyHarness(s).also { storms += s to it }
    private fun note(m: MonkeyHarness) { if (built.none { it.get() === m.activity }) built += WeakReference(m.activity) }

    private fun storm(s: Long, car: Boolean) {
        if (!car) SettingsStore.get(app).update { Settings.fromMap(emptyMap(), carData = false) }
        val m = harness(s)
        println("invariants: seed $s, car=$car, $n steps")
        m.phase(if (car) "full" else "lite")
        m.act("open") { m.start("Home") }
        repeat(n) { i ->
            val name = step(m, car)
            m.act("look after $name") { m.idle(LOOK_MS); lookTwice(m, car) }
            if (i % PROBE_EVERY == PROBE_EVERY - 1) m.act("way home") { wayHome(m, car) }
        }
        m.act("full size") { m.configChange(HEAD_UNIT, 1f) }
        m.act("way home") { wayHome(m, car) }
    }

    /** One random action; its name. */
    private fun step(m: MonkeyHarness, car: Boolean): String {
        val r = m.rnd.nextInt(100)
        var what = ""
        fun go(name: String, block: () -> Unit) { what = name; m.act(name, block) }
        when {
            r < 45 -> controls(m).randomOrNull(m.rnd)?.let { (label, b) -> go("tap <$label>") { m.tapPx(b.center.x, b.center.y, m.rnd.nextLong(0, HOLD_MS)) } }
            r < 57 -> { val i = m.rnd.nextInt(if (car) 8 else 7); go("dock $i") { dock(m, i) } }
            r < 63 -> go("BACK") { m.key(KeyEvent.KEYCODE_BACK) }
            r < 67 -> go("HOME") { m.home() }
            r < 71 -> go("status bar") { m.tapDesign(STATUS_X, STATUS_Y) }
            r < 76 -> { val say = (if (m.rnd.nextBoolean()) MonkeyHarness.SAYS else VOICE_SETTINGS).random(m.rnd); go("Meg: $say") { Meg.get(m.activity).inject(say) } }
            r < 78 -> go("drag") { m.drag(any(m), any(m), m.rnd.nextInt(1, 9), MonkeyHarness.FRAME_MS, cancel = m.rnd.nextInt(4) == 0) }
            r < 81 -> go("fingers") { m.multiTouch(m.rnd.nextInt(2, 6), cancel = m.rnd.nextBoolean()) }
            r < 84 -> { val w = WINDOWS.random(m.rnd); go("window $w") { m.configChange(w) } }
            r < 86 -> go("recreate") { m.recreate() }
            r < 88 -> go("process death") { m.processDeath() }
            r < 91 -> { val ms = AWAY.random(m.rnd); go("away $ms") { m.away(ms) } }
            r < 93 -> go("wait") { m.idle(LONG_IDLE_MS) }
            else -> { val (name, change) = WORLD.random(m.rnd); go(name) { change(m) } }
        }
        return what
    }

    private fun any(m: MonkeyHarness) = m.px(m.rnd.nextFloat() * MonkeyHarness.DESIGN_W, m.rnd.nextFloat() * MonkeyHarness.DESIGN_H)
    private fun dock(m: MonkeyHarness, i: Int) = m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * i)

    // ---------------------------------------------------------------- the world outside the app

    private fun install(pkg: String) = shadowOf(app.packageManager).addResolveInfoForIntent(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        ResolveInfo().apply {
            nonLocalizedLabel = pkg.substringAfterLast('.')
            activityInfo = ActivityInfo().apply {
                packageName = pkg; name = "$pkg.Main"
                applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = pkg.substringAfterLast('.') }
            }
        },
    )

    private fun uninstall(pkg: String) {
        shadowOf(app.packageManager).removeResolveInfosForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), pkg)
        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REMOVED, android.net.Uri.parse("package:$pkg")))
    }

    private val permissions = arrayOf(
        Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    private val WORLD: List<Pair<String, (MonkeyHarness) -> Unit>> = listOf(
        "permissions gone" to { _ -> shadowOf(app).denyPermissions(*permissions) },
        "permissions back" to { _ -> shadowOf(app).grantPermissions(*permissions) },
        "app removed" to { m -> uninstall(PACKAGES.random(m.rnd)) },
        "app installed" to { m -> install(PACKAGES.random(m.rnd)) },
        "disk refuses the records" to { _ -> RECORDS.forEach { File(app.filesDir, it).apply { delete(); mkdirs() } } },
        "disk works again" to { _ -> RECORDS.forEach { File(app.filesDir, it).apply { if (isDirectory) delete() } } },
        "slow disk" to { _ -> writer()?.execute { Thread.sleep(SLOW_DISK_MS) } },
        "a drive is saved" to { _ -> CockpitCore.get(app).trips.add(drive(System.currentTimeMillis())) },
        "typing" to { m -> m.type(MonkeyHarness.ODD_TEXT.random(m.rnd)) },
        "ENTER" to { m -> m.key(KeyEvent.KEYCODE_ENTER) },
        "a start was blocked" to { _ -> UiStarts.blocked.value = !UiStarts.blocked.value },
        "memory short" to { m -> m.activity.onTrimMemory(TRIM); app.onTrimMemory(TRIM) },
        "another look" to { m ->
            val look = dev.kuntal.cockpit.data.ThemeId(dev.kuntal.cockpit.ui.theme.Themes.all.random(m.rnd).id)
            SettingsStore.get(app).update { it.copy(theme = look) }
        },
        "font size" to { m -> m.configChange(null, if (m.rnd.nextBoolean()) BIG_FONT else 1f) },
    )

    private fun drive(at: Long) = TripRecord(at, at - 900_000, at, 9.5, 38.0, 88.0, null, null, emptyList(), emptyList())

    private fun writer() = CockpitCore.current()?.let {
        CockpitCore::class.java.getDeclaredField("writer").apply { isAccessible = true }.get(it) as java.util.concurrent.Executor
    }

    // ---------------------------------------------------------------- what must hold after every step

    /** What is wrong on screen for good: her planning thread can post a new state in the very frame that is read, so a miss is read again. */
    private fun lookTwice(m: MonkeyHarness, car: Boolean) {
        repeat(LOOKS - 1) {
            try { look(m, car); return } catch (_: IllegalStateException) { m.idle(LOOK_MS) }
        }
        look(m, car)
    }

    private fun look(m: MonkeyHarness, car: Boolean) {
        note(m)
        val a = m.activity
        check(!a.isFinishing && !a.isDestroyed) { "the launcher finished" }
        check(a.lifecycle.currentState == Lifecycle.State.RESUMED) { "not resumed: ${a.lifecycle.currentState}" }
        val tree = nodes(m)
        val shown = DebugHooks.shown
        val texts = tree.flatMap { it.words() }
        screensSeen[shown] = (screensSeen[shown] ?: 0) + 1
        dockIsRight(m, tree, shown, car)
        check(texts.count { it == "Brightness" } <= 1) { "two quick panels" }
        check(!(shown == Dest.Standby.name && texts.any { it == "Brightness" })) { "the quick panel is over the standby clock" }
        megIsOnce(m, tree, texts)
        settingsAreStored(m, tree, car)
        if (!car) check(shown !in CAR_ONLY) { "Cockpit Lite shows $shown" }
    }

    private fun dockIsRight(m: MonkeyHarness, tree: List<SemanticsNode>, shown: String, car: Boolean) {
        val labels = tree.filter { it.words().isNotEmpty() && m.design(it.boundsInWindow.center).first > DOCK_LEFT && m.design(it.boundsInWindow.center).second > STATUS_H }
            .map { it.words().first() }
        val want = Dest.dock(car).map { it.label }
        if (shown in NO_DOCK) check(labels.intersect(want.toSet()).size < 2) { "on $shown a dock is up: $labels" }      // these screens use the full width
        else check(labels == want) { "on $shown the dock reads $labels" }
    }

    /** Meg shows what she says once, in the app and not in the panel over other apps; closed, nothing of hers is left. */
    private fun megIsOnce(m: MonkeyHarness, tree: List<SemanticsNode>, texts: List<String>) {
        val meg = Meg.get(m.activity)
        check(meg.host != null) { "Meg lost the screen: no host while Cockpit is in front" }
        check(!MegPanelWindow.showing.value) { "her panel over other apps is up while Cockpit is in front" }
        check(MegPanelWindow.following) { "nothing follows Meg for her panel" }
        val ui = meg.ui.value
        val caption = when (ui) {
            is dev.kuntal.cockpit.voice.core.MegUi.Speaking -> ui.says
            is dev.kuntal.cockpit.voice.core.MegUi.Asking -> ui.says
            else -> null
        }
        if (caption != null && caption.isNotBlank()) captionsRead++
        if (caption != null && caption.isNotBlank()) check(texts.count { it == caption } == 1) { "her words are on screen ${texts.count { it == caption }} times" }
        if (!ui.visible) check("Listening" !in tree.filter { m.design(it.boundsInWindow.center).second > MEG_TOP }.flatMap { it.words() }) { "Meg is closed but her layer is up" }
    }

    /** The marked choices of the open Settings page, top to bottom, are the stored ones, and the file holds what the app uses. */
    private fun settingsAreStored(m: MonkeyHarness, tree: List<SemanticsNode>, car: Boolean) {
        val st = SettingsStore.get(app).flow.value
        val file = app.getSharedPreferences("cockpit_settings", 0).all
        val odd = st.toMap().filter { (k, v) -> file[k] != null && file[k].toString() != v }
        check(odd.isEmpty()) { "the file disagrees with the app on ${odd.keys}" }
        if (DebugHooks.shown == Dest.Home.name) {
            val words = tree.flatMap { it.words() }
            val missing = st.home.tiles.map { dev.kuntal.cockpit.ui.screens.HomeParts.tileLabel(it) }.filter { it !in words }
            check(missing.isEmpty()) { "Home does not show the stored tiles $missing" }
        }
        if (DebugHooks.shown != Dest.Settings.name) return
        val page = tree.firstOrNull { n -> n.words().isNotEmpty() && m.design(n.boundsInWindow.topLeft).let { (x, y) -> x in 410f..414f && y in 94f..102f } }?.words()?.first()
        // a chip group marks its selected chip; an on / off setting is a switch (SettingToggle) that says its state
        val marked = tree.filter {
            (it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && it.config.getOrNull(SemanticsProperties.Selected) == true) ||
                it.config.getOrNull(SemanticsProperties.Role) == Role.Switch
        }.sortedBy { it.boundsInWindow.top }.map { n ->
            n.config.getOrNull(SemanticsProperties.ToggleableState)?.let { onOff(it == ToggleableState.On) } ?: texts(n).firstOrNull().orEmpty()
        }
        val want = when (page) {
            "Display" -> listOf(st.clock.label, st.motion.label, onOff(st.bootSplash), Standby.label(st.standbyMin)) +
                listOfNotNull(onOff(st.musicInWindow).takeIf { FreeformWindow(m.activity).supported() }, st.nightLook.label)
            "Units and gauges", "Units" -> listOfNotNull(
                if (st.speedUnit == SpeedUnit.KMH) "km/h" else "mph",
                (if (st.pressureUnit == PressureUnit.KPA) "kPa" else st.pressureUnit.name.lowercase()).takeIf { car },
                if (st.tempUnit == TempUnit.C) "°C" else "°F",
            )
            "Connections" -> listOf(if (st.demoData) "Demo data" else "Off")
            else -> return
        }
        pagesRead[page] = (pagesRead[page] ?: 0) + 1
        check(marked == want) { "Settings > $page marks $marked, stored $want" }
        if (page == "Connections") check(tree.flatMap { it.words() }.count { it == "In use" } == (if (st.source == SourceKind.ObdBluetooth && st.btAddress.isBlank()) 0 else 1)) { "one source in use" }
    }

    private fun onOff(on: Boolean) = if (on) "On" else "Off"

    /** BACK a few times puts everything away and ends on Home; from there every dock slot opens its own screen. */
    private fun wayHome(m: MonkeyHarness, car: Boolean) {
        m.waitOutReverse()
        repeat(BACKS) { m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE_MS) }
        val texts = nodes(m).flatMap { it.words() }
        check(DebugHooks.shown == Dest.Home.name) { "after $BACKS BACKs: ${DebugHooks.shown}" }
        check("Brightness" !in texts) { "the quick panel stays through $BACKS BACKs" }
        check(!Meg.get(m.activity).ui.value.visible) { "Meg stays through $BACKS BACKs: ${Meg.get(m.activity).ui.value}" }
        val slots = Dest.dock(car)
        for (d in listOf(Dest.Settings, Dest.Apps, Dest.Media, Dest.Home)) {
            dock(m, slots.indexOf(d)); m.idle(SETTLE_MS)
            check(DebugHooks.shown == d.name) { "the dock's ${d.label} shows ${DebugHooks.shown}" }
        }
    }

    // ---------------------------------------------------------------- reading the screen

    private fun nodes(m: MonkeyHarness): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) { out += n; n.children.forEach(::walk) }
        fun find(v: View) {
            if (v is RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            else if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(m.activity.window.decorView)
        return out
    }

    private fun SemanticsNode.words(): List<String> = config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
    private fun texts(n: SemanticsNode): List<String> = n.words() + n.children.flatMap(::texts)

    /** The click targets on screen, by what is written on them. */
    private fun controls(m: MonkeyHarness): List<Pair<String, Rect>> = nodes(m)
        .filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInWindow.let { b -> b.width > 0 && b.height > 0 } }
        .map { (texts(it).firstOrNull() ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: "?").take(LABEL) to it.boundsInWindow }

    /** Window px -> design px. */
    private fun MonkeyHarness.design(o: androidx.compose.ui.geometry.Offset): Pair<Float, Float> {
        val (x0, y0) = px(0f, 0f)
        val (x1, y1) = px(MonkeyHarness.DESIGN_W, MonkeyHarness.DESIGN_H)
        return (o.x - x0) / (x1 - x0) * MonkeyHarness.DESIGN_W to (o.y - y0) / (y1 - y0) * MonkeyHarness.DESIGN_H
    }

    private companion object {
        const val DEFAULT_STEPS = 40
        const val LITE_SEED = 500_000L
        const val LEAK_SEED = 900_000L
        const val SEEDS_SHOWN = 5
        const val PROBE_EVERY = 20
        const val BACKS = 5
        const val SETTLE_MS = 400L
        const val LOOK_MS = 120L
        const val LOOKS = 3
        const val HOLD_MS = 90L
        const val VISIT_MS = 200L
        const val LONG_IDLE_MS = 3_000L
        const val REBUILDS = 10
        const val GC_ROUNDS = 4
        const val GC_PAUSE_MS = 150L
        const val ALIVE_SLACK = 2
        const val THREAD_SLACK = 8
        const val SLOW_DISK_MS = 1_500L
        const val TRIM = 80
        const val BIG_FONT = 1.6f
        const val LABEL = 24
        const val STATUS_X = 600f
        const val STATUS_Y = 28f
        const val STATUS_H = 56f
        const val DOCK_LEFT = 1168f
        const val MEG_TOP = 560f
        val NO_DOCK = setOf(Dest.Boot.name, Dest.Standby.name, Dest.Parking.name)
        val CAR_ONLY = setOf(Dest.Drive, Dest.Car, Dest.Parking, Dest.Sound, Dest.PhoneDemo, Dest.RadioDemo, Dest.Projection).map { it.name }
        val RECORDS = listOf("trips.tsv", "fuel.tsv", "service.tsv", "trip-open.txt")
        /** Settings and Home's layout by voice: the Settings pages and Home are compared with the store after each. */
        val VOICE_SETTINGS = dev.kuntal.cockpit.voice.core.PrefTable.ALL.filterNot { it.key == "voice" }
            .flatMap { p -> p.options.let { if (it.size > MANY) listOf(it.first(), it.last()) else it }.map { "set ${p.names.first()} to ${it.words.first()}" } } +
            listOf("reset home", "put mileage on home", "remove radio from home", "replace trips with apps on home", "put music on home", "put battery on home",
                "put drive score on home", "remove everything from home", "open display settings", "open vehicle settings", "turn off the screen", "go back", "close everything")
        const val MANY = 6
        val AWAY = listOf(200L, 3_000L, 12_000L)
        val WINDOWS = listOf(HEAD_UNIT, HEAD_UNIT, "w640dp-h800dp-port-mdpi", "w400dp-h300dp-land-mdpi", "w360dp-h780dp-port-xxhdpi", "w780dp-h360dp-land-xxhdpi")
        val PACKAGES = listOf(
            "com.google.android.apps.maps", "com.google.android.apps.youtube.music", "com.spotify.music", "org.example.camera", "in.example.radio",
        )
    }
}
