package dev.kuntal.cockpit.ui.screens

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SharedPin
import dev.kuntal.cockpit.data.UsualTile
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.withMaps
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.SceneLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/** PM item 4 on screen: the Maps tile at the usual hour, in the four faces of Home and in Lite, at the longest place name allowed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeUsualTileTest {
    private var ctl: ActivityController<ComponentActivity>? = null
    private val car = mutableStateOf(VehicleUiState())
    private val acts = mutableListOf<HomeAction>()
    private val longest = "Shri Venkateshwara Temple and Community Hall, Old Market Road".take(SharedPin.MAX_NAME)
    private val work = UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34)
    private val far = UsualTile.Usual(longest, UsualTile.Go.Place(Destination(longest, "", LatLon(28.4, 77.1))), 34)

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy() }

    private fun show(body: @Composable () -> Unit): SemanticsNode {
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ComposeMain.unstick()
        ctl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl!!.get().setContent { DesignCanvas { body() } }
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
        return root()
    }

    private fun root(): SemanticsNode {
        fun find(v: android.view.View): RootForTest? = (v as? RootForTest)
            ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(ctl!!.get().window.decorView)!!.semanticsOwner.unmergedRootSemanticsNode
    }

    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
    private fun text(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    private fun node(r: SemanticsNode, t: String) = all(r).firstOrNull { text(it) == t } ?: error("no \"$t\": ${all(r).mapNotNull(::text)}")
    private fun tile(r: SemanticsNode) = all(r).single { it.config.getOrNull(SemanticsActions.OnLongClick) != null }

    private fun plain(u: UsualTile.Usual?, lite: Boolean = false) = show {
        CompositionLocalProvider(LocalSettings provides Settings(carData = !lite)) {
            HomeScreen(car, HomeContent.EMPTY.withMaps(null, u), { acts += it })
        }
    }

    private fun scene(layout: SceneLayout, u: UsualTile.Usual?) = show {
        val does = SceneDoes({ acts += it }, {}, {}, {}, {}, {}, {})
        HomeOnScene(HomeScene(layout, null, null), SceneHome(car, HomeContent.EMPTY.withMaps(null, u), HomeLayout(), GpsWait.Searching, { 0 }, does))
    }

    /** The words stay inside the tile, a tap starts the trip, a long press still opens Maps. */
    private fun check(r: SemanticsNode, words: String, face: String) {
        val t = tile(r).boundsInRoot
        val w = node(r, words).boundsInRoot
        assertTrue("$face: \"$words\" at $w leaves the tile $t", w.left >= t.left && w.right <= t.right + 0.5f && w.bottom <= t.bottom + 0.5f)
        acts.clear()
        tile(r).config[SemanticsActions.OnClick].action!!.invoke(); shadowOf(Looper.getMainLooper()).idle()
        tile(r).config[SemanticsActions.OnLongClick].action!!.invoke(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(face, listOf(HomeAction.Usual(far.go), HomeAction.Go(Dest.Maps)).map { it::class }, acts.map { it::class })
    }

    @Test fun plainCardsSayTheMinutesAndThePlace() {
        val r = plain(work)
        node(r, "34"); node(r, "min"); node(r, "Your usual trip")
        tile(r).config[SemanticsActions.OnClick].action!!.invoke(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf<HomeAction>(HomeAction.Usual(work.go)), acts)
        tearDown()
        check(plain(far), longest, "plain")
    }

    @Test fun liteToo() = check(plain(far, lite = true), longest, "lite")

    @Test fun leap() = check(scene(SceneLayout.Leap, far), "$longest, 34 min", "Leap")
    @Test fun halo() = check(scene(SceneLayout.Halo, far), "$longest, 34 min", "Halo")
    @Test fun vista() = check(scene(SceneLayout.Vista, far), "$longest, 34 min", "Vista")

    @Test fun withNoUsualTripTheTileIsAsToday() {
        val r = plain(null)
        node(r, "Where to?")
        assertTrue(all(r).none { it.config.getOrNull(SemanticsActions.OnLongClick) != null })
        acts.clear()
        all(r).first { text(it) == "Where to?" }.let { assertNull(it.config.getOrNull(SemanticsActions.OnLongClick)) }
    }
}
