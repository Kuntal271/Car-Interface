package dev.kuntal.cockpit.monkey

import android.app.Application
import android.graphics.Bitmap
import android.media.AudioManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.data.TripEnds
import dev.kuntal.cockpit.data.TripEvent
import dev.kuntal.cockpit.data.TripEventKind
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness.Companion.HEAD_UNIT
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.SkinArtCache
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The looks in the hands of the monkey: another one every few frames while a finger drags, a panel is open and Meg talks; and every
 * screen in every look, by day and after dark, with the car and in Lite: nothing throws, and each control can be pressed.
 *
 * Short by default. The long ones:  -Pmonkey=2000 -PmonkeySeed=7  (steps, seed); with 500 steps or more, all looks instead of a few.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LooksStormTest {
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_STEPS
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private var harness: MonkeyHarness? = null
    private val m get() = harness!!

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        Meg.get(app).cancel()
        OverlayBus.drain()
        harness = MonkeyHarness(seed)
    }

    @After fun tearDown() {
        runCatching { m.finish() }
        PictureSlot.entries.forEach { OwnPictures.clear(app, it) }
        SettingsStore.get(app).update { Settings() }
        Meg.get(app).cancel()
        OverlayBus.drain()
        SkinArtCache.entered(null)
        DebugHooks.snapshot = false
    }

    private fun set(change: (Settings) -> Settings) = SettingsStore.get(app).update(change)
    private val looks = Themes.all.map { it.id }

    // ---------------------------------------------------------------- another look every few frames

    @Test fun anotherLookEveryFewFrames() = storm(car = true)

    @Test fun anotherLookEveryFewFramesInLite() = storm(car = false)

    private fun storm(car: Boolean) {
        if (!car) set { Settings.fromMap(emptyMap(), carData = false) }
        OwnPictures.put(app, PictureSlot.Screen, Bitmap.createBitmap(900, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF884422.toInt()) })
        val trips = CockpitCore.get(app).trips
        looks.take(MANY_TRIPS).forEachIndexed { i, look -> trips.add(odd(i, look)) }
        m.phase(if (car) "looks" else "looks in Lite")
        m.act("open") { m.start("Home") }
        var peak = 0L
        repeat(n) { i ->
            val (name, go) = WORLD.random(m.rnd)
            m.act(name) { go(m); if (i % 4 == 0) Thread.sleep(REAL_MS / 4); m.idle(m.rnd.nextLong(1, 5) * MonkeyHarness.FRAME_MS) }
            peak = maxOf(peak, SkinArtCache.bytes)
            if (i % PROBE_EVERY == PROBE_EVERY - 1) m.probe("looks $i")
        }
        m.act("one more look") { set { it.copy(theme = ThemeId("Ukiyo"), themePlan = ThemePlan(), nightLook = NightLook.Never) }; settle() }
        println("looks: $n steps, seed $seed, car=$car: at most ${peak shr 20} MB of drawings held, ${SkinArtCache.bytes shr 20} MB at the end")
        nothingFailed()
        assertTrue("${peak shr 20} MB of drawings", peak <= MOST_HELD)
        assertTrue("the look on screen has its pictures", Themes.byId("Ukiyo").palette.skin!!.first.all { SkinArtCache.of(it) != null })
    }

    private fun nothingFailed() = assertTrue(
        m.failures.joinToString("\n") { "${it.phase}#${it.step} ${it.action}: ${it.note} ${it.error?.stackTraceToString()?.take(TRACE)}" },
        m.failures.isEmpty(),
    )

    /** Lets the reading threads finish: they run on the real clock. */
    private fun settle() = repeat(SETTLES) { Thread.sleep(REAL_MS); m.idle(LONG_MS) }

    private fun odd(i: Int, look: String): TripRecord {
        val at = System.currentTimeMillis() - (i + 1) * 4_000_000L
        val name = listOf(
            "Stopped 3 min",
            "\u0918\u0930 \u0938\u0947 \u0926\u092B\u093C\u094D\u0924\u0930 \u0924\u0915 \u0915\u093E \u0932\u0902\u092C\u093E",
            "\uD83D\uDE97\uD83C\uDFD4\uFE0F".repeat(20), "W".repeat(400),
        )[i % 4]
        return TripRecord(at, at, at + 900_000L * (i % 3), 9.5, 38.0, 88.0, null, null, List(i * 7) { k -> TripPoint((k % 90).toDouble(), null) },
            listOf(TripEvent(TripEventKind.LongestStop, name, 60)), ends = TripEnds.decode(listOf("Home>Work", "->Home", "x", "Work>Work")[i % 4]),
            look = if (i % 5 == 4) "NoSuchLook" else look)
    }

    private val WORLD: List<Pair<String, (MonkeyHarness) -> Unit>> = listOf(
        "another look" to { m -> set { it.copy(theme = ThemeId(looks.random(m.rnd))) } },
        "another look" to { m -> set { it.copy(theme = ThemeId(looks.random(m.rnd))) } },
        "two looks at once" to { m -> repeat(2) { set { it.copy(theme = ThemeId(looks.random(m.rnd))) } } },
        "after dark" to { m -> set { it.copy(nightLook = NightLook.entries.random(m.rnd)) } },
        "a look for the night" to { m -> set { it.copy(themePlan = it.themePlan.copy(night = ThemeId(looks.random(m.rnd)))) } },
        "each day" to { m ->
            val days = looks.shuffled(m.rnd).take(m.rnd.nextInt(4)).toSet()
            set { it.copy(themePlan = it.themePlan.copy(daily = m.rnd.nextBoolean(), days = days)) }
        },
        "a look nobody knows" to { _ -> set { it.copy(theme = ThemeId("NoSuchLook")) } },
        "own picture gone" to { _ -> OwnPictures.clear(app, PictureSlot.Screen) },
        "own picture back" to { m ->
            val b = Bitmap.createBitmap(m.rnd.nextInt(1, 1600), m.rnd.nextInt(1, 1600), Bitmap.Config.ARGB_8888).apply { eraseColor(m.rnd.nextInt()) }
            OwnPictures.put(app, PictureSlot.Screen, b)
        },
        "drag" to { m -> m.drag(m.px(500f, m.rnd.nextInt(100, 760).toFloat()), m.px(500f, m.rnd.nextInt(100, 760).toFloat()), 6, MonkeyHarness.FRAME_MS) },
        "tap" to { m -> controls(m).randomOrNull(m.rnd)?.let { m.tapPx(it.box.center.x, it.box.center.y) } },
        "tap" to { m -> controls(m).randomOrNull(m.rnd)?.let { m.tapPx(it.box.center.x, it.box.center.y) } },
        "dock" to { m -> m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * m.rnd.nextInt(7)) },
        "status bar" to { m -> m.tapDesign(600f, 28f) },
        "Meg" to { m -> Meg.get(m.activity).inject((MonkeyHarness.SAYS + SAYS).random(m.rnd)) },
        "volume key" to { m -> m.key(listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE).random(m.rnd)) },
        "volume in a call" to { m ->
            app.getSystemService(AudioManager::class.java).mode = listOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_NORMAL).random(m.rnd)
        },
        "trim" to { m -> app.onTrimMemory(TRIM); m.activity.onTrimMemory(TRIM) },
        "turn" to { m -> m.configChange(listOf(HEAD_UNIT, HEAD_UNIT, "w780dp-h360dp-land-xxhdpi", "w360dp-h780dp-port-xxhdpi").random(m.rnd)) },
        "recreate" to { m -> m.recreate() },
        "process death" to { m -> m.processDeath() },
        "away" to { m -> m.away(3_000) },
    )

    // ---------------------------------------------------------------- every screen in every look

    @Test fun everyControlCanBePressedInEveryLook() {
        val all = n >= ALL_FROM
        val some = if (all) looks else listOf("Dial") + (looks - "Dial").shuffled(m.rnd).take(FEW_LOOKS)
        val found = mutableListOf<String>()
        var pressed = 0
        val plain = mutableMapOf<Pair<Dest, Boolean>, Set<String>>()          // what the first look has to press on each screen
        for (at in moments(some, all)) {
            val s = Settings(spokenAlerts = false, theme = ThemeId(at.look), nightLook = if (at.night) NightLook.Always else NightLook.Never)
            set { if (at.car) s else Settings.fromMap(s.toMap(), carData = false) }
            m.act("$at") {
                m.start(at.screen.name, mapOf("snapshot" to true)); Thread.sleep(REAL_MS); m.idle(LONG_MS)
                // Maps opens beside the music, as the Split screen
                if (DebugHooks.shown != at.screen.name && at.screen != Dest.Maps) found += "$at: shows ${DebugHooks.shown}"
                val c = controls(m)
                pressed += c.size
                found += unreachable(c).map { "$at: $it" }
                val names = c.map { it.name }.toSet()
                val missing = plain.getOrPut(at.screen to at.car) { names } - names - "?"
                found += missing.map { "$at: no <$it>, which the plain look has" }
            }
        }
        println("controls: $pressed looked at, ${found.size} found\n" + found.joinToString("\n"))
        nothingFailed()
        assertTrue("no control was looked at", pressed > 0)
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }

    private class Moment(val screen: Dest, val look: String, val night: Boolean, val car: Boolean) {
        override fun toString() = "$screen in $look ${if (night) "after dark" else "by day"}${if (car) "" else ", Lite"}"
    }

    private fun moments(some: List<String>, all: Boolean): List<Moment> = listOf(true, false).flatMap { car ->
        val screens = if (all) Dest.entries.filter { it.name in Dest.names(car) && it != Dest.Boot } else listOf(Dest.Home, Dest.Trips, Dest.Standby)
        screens.flatMap { d -> some.flatMap { l -> listOf(false, true).map { Moment(d, l, it, car) } } }
    }

    private class Control(val name: String, val box: Rect, val node: SemanticsNode)

    /** What a finger on the middle of a control would not press, because it is off the display or another control lies over it. */
    private fun unreachable(c: List<Control>): List<String> {
        val v = m.activity.window.decorView
        val out = mutableListOf<String>()
        c.forEachIndexed { i, a ->
            val at = a.box.center
            if (at.x < 0 || at.y < 0 || at.x >= v.width || at.y >= v.height) { out += "<${a.name}> is off the display at $at"; return@forEachIndexed }
            c.drop(i + 1).lastOrNull { b -> b.box.contains(at) && !kin(a.node, b.node) }
                ?.let { b -> out += "<${b.name}> ${b.box} lies over <${a.name}> ${a.box}" }
        }
        return out
    }

    private fun kin(a: SemanticsNode, b: SemanticsNode): Boolean =
        generateSequence(a.parent) { it.parent }.any { it.id == b.id } || generateSequence(b.parent) { it.parent }.any { it.id == a.id }

    private fun controls(m: MonkeyHarness): List<Control> {
        val out = mutableListOf<Control>()
        fun texts(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() + n.children.flatMap(::texts)
        fun walk(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsActions.OnClick) != null && n.boundsInWindow.let { it.width > 0 && it.height > 0 }) {
                out += Control(texts(n).firstOrNull() ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: "?", n.boundsInWindow, n)
            }
            n.children.forEach(::walk)
        }
        fun find(v: View) {
            if (v is RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            else if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(m.activity.window.decorView)
        return out
    }

    private companion object {
        val SAYS = listOf("use Natsu at night", "raat ko Konkan lagao", "show trips", "theme Highway")
        const val DEFAULT_STEPS = 60
        const val ALL_FROM = 500
        const val FEW_LOOKS = 3
        const val MANY_TRIPS = 20
        const val PROBE_EVERY = 100
        const val SETTLES = 10
        const val REAL_MS = 40L
        const val LONG_MS = 300L
        const val TRIM = 80
        const val TRACE = 1_500
        /** As PictureFindingsTest: one look's drawings, the next one's read ahead and the last few of others. */
        const val MOST_HELD = 100L shl 20
    }
}
