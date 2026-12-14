package dev.kuntal.cockpit.settings

import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Tap storms aimed only at the settings team's screens (the whole-app monkey spends most taps on the dock and leaves): every Settings
 * page, the Bluetooth list with many adapters, and Apps with 300 apps while apps are installed and removed under the driver's finger.
 * After each storm the screen, the store and the file must agree, and every stored value must be one Settings itself would accept.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SettingsMonkeyTest {
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: EVENTS
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = SettingsStore.get(app)
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    @Before fun setUp() {
        // the store is a process singleton but Robolectric gives every test a fresh app and prefs file: start from this test's file
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(spokenAlerts = false, bootSplash = false) }
    }

    @After fun report() {
        harnesses.forEach { runCatching { it.finish() } }
        val all = harnesses.flatMap { it.failures }
        if (all.isNotEmpty()) fail("settings monkey found ${all.size} failures:\n" + all.groupBy { it.signature }.keys.joinToString("\n"))
    }

    /** A tap, drag or quick double tap somewhere in the content area (status bar and dock left out). */
    private fun storm(m: MonkeyHarness, events: Int) = repeat(events) {
        val x = CONTENT_X0 + m.rnd.nextFloat() * (CONTENT_X1 - CONTENT_X0); val y = CONTENT_Y0 + m.rnd.nextFloat() * (CONTENT_Y1 - CONTENT_Y0)
        when (m.rnd.nextInt(10)) {
            0 -> m.act("drag") { m.drag(m.px(x, y), m.px(x, y - m.rnd.nextInt(400)), 6, MonkeyHarness.FRAME_MS) }
            1 -> m.act("double tap") { m.tapDesign(x, y, 0); m.tapDesign(x, y, 0) }
            2 -> m.act("type") { m.type(listOf("", "99999", "-1", "日本語", "😀", "a".repeat(400), "10.0.2.2")[m.rnd.nextInt(7)]) }
            else -> m.act("tap") { m.tapDesign(x, y, m.rnd.nextLong(0, MonkeyHarness.TAP_MS)) }
        }
        m.act("idle") { m.idle(m.rnd.nextLong(0, MonkeyHarness.IDLE_MS)) }
    }

    /** What is shown (the flow) is valid, and a restart (a fresh store reading the file) would show the same thing. */
    private fun assertConsistent(where: String) {
        val shown = store.flow.value
        assertEquals("$where: shown settings are sanitized", shown.sanitized(), shown)
        val file = app.getSharedPreferences("cockpit_settings", Context.MODE_PRIVATE).all.mapValues { it.value.toString() }
        assertEquals("$where: the file says the same as the screen", shown, Settings.fromMap(file))
    }

    @Test fun everySettingsPage() {
        val bt = BluetoothAdapter.getDefaultAdapter()
        shadowOf(bt).setBondedDevices((0 until ADAPTERS).map { i ->
            bt.getRemoteDevice("AA:BB:CC:DD:EE:%02X".format(i)).also { shadowOf(it).setName(if (i == 0) "x".repeat(300) else "OBDII ‮$i") }
        }.toSet())
        val m = MonkeyHarness(SEED).also { harnesses += it }
        for (page in PAGES) for (source in SourceKind.entries) {
            m.phase("$page/$source")
            store.update { it.copy(source = source) }
            m.act("open $page") { m.start("Settings", mapOf("page" to page, "noboot" to true)) }
            storm(m, n)
            m.act("let the boxes commit") { repeat(COMMIT_STEPS) { Thread.sleep(STEP_MS); m.idle(STEP_MS) } }
            assertConsistent("$page/$source")
        }
    }

    @Test fun appsWhileAppsComeAndGo() {
        repeat(APPS) { install("com.example.app$it", if (it % 3 == 0) "Navigator ${"x".repeat(80)} $it" else "App $it") }
        val m = MonkeyHarness(SEED + 1).also { harnesses += it }
        m.act("open Apps") { m.start("Apps", mapOf("noboot" to true)) }
        m.act("load") { repeat(COMMIT_STEPS) { Thread.sleep(STEP_MS); m.idle(STEP_MS) } }
        repeat(ROUNDS) { r ->
            m.phase("round $r")
            m.act("side by side") { m.tapDesign(SPLIT_X, SPLIT_Y) }
            storm(m, n / ROUNDS + 1)
            // remove a batch and add another under the open grid (and the pick in progress)
            m.act("uninstall") {
                repeat(CHURN) { k -> val pkg = "com.example.app${(r * CHURN + k) % APPS}"; shadowOf(app.packageManager).removeResolveInfosForIntent(launcher, pkg); broadcast(Intent.ACTION_PACKAGE_REMOVED, pkg) }
                install("com.example.new$r", "New $r"); broadcast(Intent.ACTION_PACKAGE_ADDED, "com.example.new$r")
                repeat(SETTLE_STEPS) { Thread.sleep(STEP_MS); m.idle(STEP_MS) }
            }
        }
        assertConsistent("apps")
    }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
        val ri = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = ai; nonLocalizedLabel = label }
            nonLocalizedLabel = label
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(launcher, ri)
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
    }

    private fun broadcast(action: String, pkg: String) = app.sendBroadcast(Intent(action, Uri.parse("package:$pkg")))

    private companion object {
        const val EVENTS = 40
        const val SEED = 11L
        val PAGES = listOf("Display", "Meg", "Notes", "Connections", "Vehicle", "About")
        const val ADAPTERS = 7
        const val APPS = 300
        const val ROUNDS = 4
        const val CHURN = 40
        const val COMMIT_STEPS = 10
        const val SETTLE_STEPS = 4
        const val STEP_MS = 100L
        const val CONTENT_X0 = 30f
        const val CONTENT_X1 = 1140f
        const val CONTENT_Y0 = 84f
        const val CONTENT_Y1 = 770f
        const val SPLIT_X = 648f
        const val SPLIT_Y = 108f
    }
}
