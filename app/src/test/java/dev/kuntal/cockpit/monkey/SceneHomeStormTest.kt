package dev.kuntal.cockpit.monkey

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.HomeScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** Home on a full-screen picture has no cards to hold its words apart: whatever a tile, a song or a reading says, no text may run into another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneHomeStormTest {
    private val all = (System.getProperty("monkey")?.toIntOrNull() ?: 0) >= ALL_FROM

    /** One look for each layout, in the widest letters; all of them in a long run. */
    private val looks = if (all) Themes.all.filter { it.palette.skin?.scene != null }.map { it.id } else listOf("FourColour", "Vitrail", "Highway")

    @Test fun ordinaryWordsStandApart() = check(
        "ordinary",
        listOf(
            NowPlaying("Tum Hi Ho", "Arijit Singh", "Aashiqui 2", "Music", 61, 262, true) to
                listOf(Shortcut("98.3", "MHz", "Radio Mirchi", "Bengaluru"), Shortcut("22.5", "\u00B0C", "Climate", "Auto"),
                    Shortcut("9,850", "km", "Service", "Oil in 1,200 km"),
                    Shortcut("12.4", "km/L", "Mileage", "Last fill"), Shortcut("Koramangala 5th Block", null, "Maps", "12 min")),
        ),
    )

    @Test fun absurdWordsStandApart() = check(
        "absurd",
        listOf(
            "W".repeat(300),
            "\u0915\u094B\u0930\u092E\u0902\u0917\u0932\u093E \u092A\u093E\u0901\u091A\u0935\u093E\u0901 \u092C\u094D\u0932\u0949\u0915 ".repeat(6),
            "\uD83D\uDE97\uD83C\uDFD4\uFE0F".repeat(30), "MMMMM", "\uD83D\uDE97\uD83D\uDE97\uD83D\uDE97", "",
        ).map { w -> NowPlaying(w, w, w, w, 5, 10, true) to listOf(Shortcut(w, w, w, w), Shortcut(w, null, w, w), Shortcut("1", w, w, w)) },
    )

    private fun check(what: String, contents: List<Pair<NowPlaying, List<Shortcut>>>) {
        val found = linkedSetOf<String>()
        var looked = 0
        val cases = looks.flatMap { l -> contents.flatMap { c -> List(2 * ROUNDS) { Triple(l, c, it) } } }
        for ((look, words, n) in cases) {
            val car = n % 2 == 0; val round = n / 2
            val tiles = List(3) { HomeTile.entries[(round * 3 + it) % HomeTile.entries.size] }
            val links = List(5) { HomeLink.entries[(round * 5 + it) % HomeLink.entries.size].name }
            val vitals = List(2) { HomeVital.entries[(round * 2 + it) % HomeVital.entries.size] }
            fun s(i: Int) = words.second[(i + round) % words.second.size]
            val content = HomeContent(words.first, s(0), s(1), s(2), HomeTile.entries.associateWith { s(it.ordinal) } + OWN_FIGURES)
            val settings = Settings(home = HomeLayout(tiles, links, vitals), carData = car, speedUnit = if (round % 2 == 0) SpeedUnit.KMH else SpeedUnit.MPH)
            val texts = texts(look, settings, content)
            looked += texts.size
            found += clashes(texts).map { "$look${if (car) "" else ", Lite"}: $it" }
        }
        println("scene Homes, $what words: $looked texts looked at, ${found.size} run into another\n" + found.joinToString("\n"))
        assertTrue("nothing was looked at", looked > 0)
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }

    private fun clashes(texts: List<Pair<String, Rect>>): List<String> = texts.flatMapIndexed { i, a -> texts.drop(i + 1).map { a to it } }
        .filter { (a, b) ->
            minOf(a.second.right, b.second.right) - maxOf(a.second.left, b.second.left) > TOUCH &&
                minOf(a.second.bottom, b.second.bottom) - maxOf(a.second.top, b.second.top) > TOUCH
        }
        .map { (a, b) -> "\"${a.first.take(LABEL)}\" ${a.second} runs into \"${b.first.take(LABEL)}\" ${b.second}" }

    /** What is written on Home, each with the box of its letters (not of the room it was given), a little less high than its line. */
    private fun texts(look: String, settings: Settings, content: HomeContent): List<Pair<String, Rect>> {
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val hot = VehicleSample(0, 6_800.0, 188.0, 118.0, 104.0, 48.0, 250.0, 100.0, 100.0, 100.0, 88.0, 14.6, 128.0)
        val st = mutableStateOf(VehicleUiState(sample = hot, gear = 6))
        c.get().setContent {
            DesignCanvas(Themes.byId(look).palette) { CompositionLocalProvider(LocalSettings provides settings) { HomeScreen(st, content, onAction = {}) } }
        }
        repeat(PASSES) { shadowOf(Looper.getMainLooper()).idleFor(PASS_MS, TimeUnit.MILLISECONDS) }
        val out = mutableListOf<Pair<String, Rect>>()
        fun walk(n: SemanticsNode) {
            val laid = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid)
            laid.firstOrNull()?.takeIf { it.layoutInput.text.isNotBlank() }?.let { t ->
                val lines = 0 until t.lineCount
                val at = n.positionInWindow
                val high = t.getLineBottom(t.lineCount - 1) - t.getLineTop(0)
                val right = minOf(lines.maxOf(t::getLineRight), t.size.width.toFloat())
                val words = t.layoutInput.text.text
                val foot = if (words.all { it.isDigit() }) t.firstBaseline else high * (1 - AIR)          // nothing hangs below a figure
                out += words to Rect(at.x + lines.minOf(t::getLineLeft), at.y + high * AIR, at.x + right, at.y + foot)
            }
            n.children.forEach(::walk)
        }
        fun find(v: View) {
            if (v is RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            else if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(c.get().window.decorView)
        c.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idleFor(PASS_MS, TimeUnit.MILLISECONDS)          // as HomeStormTest: a frame after it is gone
        return out
    }

    private companion object {
        /** These two hold only what Cockpit works out itself, here at their widest. */
        val OWN_FIGURES = mapOf(HomeTile.Mileage to Shortcut("28.8", "km/L", "Average", ""), HomeTile.DriveScore to Shortcut("100", "/100", "A drive", ""))
        const val ALL_FROM = 500
        const val ROUNDS = 3
        const val PASSES = 3
        const val PASS_MS = 60L
        const val AIR = .22f
        const val TOUCH = 3f
        const val LABEL = 28
    }
}
