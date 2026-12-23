package dev.kuntal.cockpit.daily

import android.content.Intent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.DriveTimeBook
import dev.kuntal.cockpit.data.GuidedDrive
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.TrafficView
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.OpenedApps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import kotlin.random.Random

/**
 * The owner's traffic round, through the real shell: the map's "Traffic" button opens Google Maps itself on its traffic layer beside
 * Cockpit (our guidance goes on), says so in words when Google Maps is missing, and the arrival time on our own map is stretched by the
 * driver's own drives and says "from your drives", never "traffic". Full app and Lite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class DailyTrafficTest : DriveWeekRig() {
    @Before fun fresh() { DriveTimeBook.resetForTest(); generateSequence { shadowOf(app).nextStartedActivity }.count() }
    @After fun clean() { DriveTimeBook.resetForTest(); OpenedApps.backInFront(); shadowOf(app).checkActivities(false) }

    /** The window bounds of the first node whose text or description is [label]. */
    private fun HomeDriver.bounds(label: String): androidx.compose.ui.geometry.Rect? {
        val root = generateSequence(listOf<android.view.View>(m.activity.window.decorView)) { vs ->
            vs.flatMap { v -> (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null }
        }.flatten().firstOrNull { it is RootForTest } as? RootForTest ?: return null
        fun hit(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
            n.config.getOrNull(SemanticsProperties.Text)?.any { label in it.text } == true
        fun find(n: SemanticsNode): SemanticsNode? = n.takeIf(::hit) ?: n.children.firstNotNullOfOrNull(::find)
        return find(root.semanticsOwner.unmergedRootSemanticsNode)?.boundsInWindow
    }

    /** The map while guiding with learned times, on this display: the button clear of the trip bar, the words whole. A picture too. */
    @Test fun theButtonAndTheWordsFitOnThisScreen() {
        gpsOn()
        val d = drive("Split")
        val now = System.currentTimeMillis()
        repeat(5) { DriveTimeBook.finished(GuidedDrive(now - (it + 1) * WEEK_MS, 1_200.0, 1_800.0)) }
        fix(40f); startGuiding(); fix(40f); d.settle(1_500)
        val button = d.bounds("Traffic in Google Maps")!!
        val end = d.bounds("End")!!
        val words = d.bounds("from your drives")!!
        assertFalse("the Traffic button is clear of End ($button, $end)", button.overlaps(end))
        assertFalse("and of the trip's words ($button, $words)", button.overlaps(words))
        val w = d.m.activity.window.decorView.width.toFloat()
        assertTrue("the words are on the screen: $words", words.left >= 0 && words.right <= w)
        val dir = java.io.File(System.getProperty("user.dir"), "build/renders").also { it.mkdirs() }
        d.m.shot(java.io.File(dir, "traffic-${javaClass.simpleName}.png"))
    }

    /** The map's buttons carry no text, only a description: found and tapped by it. */
    private fun HomeDriver.tapDescribed(label: String): Boolean {
        val root = generateSequence(listOf<android.view.View>(m.activity.window.decorView)) { vs ->
            vs.flatMap { v -> (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null }
        }.flatten().firstOrNull { it is RootForTest } as? RootForTest ?: return false
        fun find(n: SemanticsNode): SemanticsNode? =
            n.takeIf { n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true } ?: n.children.firstNotNullOfOrNull(::find)
        val node = find(root.semanticsOwner.unmergedRootSemanticsNode) ?: return false
        val b = node.boundsInWindow
        m.tapPx((b.left + b.right) / 2, (b.top + b.bottom) / 2); settle()
        return true
    }

    private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    private fun showsGoogleTraffic(full: Boolean) {
        if (!full) lite()
        gpsOn()
        val d = drive("Split")
        fix(30f); d.settle(1_000)
        started()                                                                  // what start-up opened (the microphone prompt)
        assertTrue("the map's Traffic button: ${d.texts()}", d.tapDescribed("Traffic in Google Maps"))
        val opened = started().single()
        assertEquals(TrafficView.MAPS, opened.`package`)
        val url = opened.dataString.orEmpty()
        assertTrue(url, url.startsWith("https://www.google.com/maps/@?api=1&map_action=map") && "layer=traffic" in url && "center=" in url)
        assertFalse("Cockpit says nothing about the roads: ${d.texts()}", d.texts().any { "jam" in it.lowercase() || "delay" in it.lowercase() })
    }

    @Test fun theTrafficButtonOpensGoogleMapsOnItsTrafficLayer() = showsGoogleTraffic(full = true)

    @Test fun theSameInLite() = showsGoogleTraffic(full = false)

    @Test fun withoutGoogleMapsItSaysSoInWords() {
        val d = drive("Split")
        d.settle(1_000)
        shadowOf(app).checkActivities(true)                   // nothing on the unit answers the intent
        assertTrue(d.tapDescribed("Traffic in Google Maps"))
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { "Google Maps isn't on this unit" in it } })
    }

    @Test fun whileOurMapGuidesTheGuidanceGoesOn() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        assertTrue(d.tapDescribed("Traffic in Google Maps"))
        assertTrue("still guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
    }

    @Test fun theArrivalTimeComesFromYourDrivesAndSaysSo() {
        gpsOn()
        val now = System.currentTimeMillis()
        val routerS = 1_200.0
        val d = drive("Split")                                // the map hands the book the unit's file: the drives go in after
        repeat(5) { DriveTimeBook.finished(GuidedDrive(now - (it + 1) * WEEK_MS, routerS, routerS * 1.5)) }   // the same hour, weeks back
        fix(40f); startGuiding(); fix(40f); d.settle(1_500)
        assertTrue("marked in words: ${d.texts()}", d.texts().any { "from your drives" in it })
        assertFalse("never as traffic: ${d.texts()}", d.texts().any { "traffic" in it.lowercase() && "drives" in it })
    }

    @Test fun withoutEnoughDrivesTheRoutersTimeAndNoWords() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_500)
        assertFalse("${d.texts()}", d.texts().any { "from your drives" in it })
    }

    /** "Umm, traffic dikhao" to Meg: Google Maps' own traffic opens beside Cockpit, and what she says claims nothing about the roads. */
    @Test fun trafficDikhaoByVoice() {
        gpsOn()
        val d = drive("Split")
        fix(30f); d.settle(1_000)
        started()
        val meg = dev.kuntal.cockpit.voice.android.Meg.get(app)
        meg.inject("umm traffic dikhao")
        d.waitReal(3_000) { meg.ui.value is dev.kuntal.cockpit.voice.core.MegUi.Speaking }
        val opened = started()
        assertTrue("Google's traffic: $opened", opened.any { it.`package` == TrafficView.MAPS && "layer=traffic" in it.dataString.orEmpty() })
        val says = (meg.ui.value as? dev.kuntal.cockpit.voice.core.MegUi.Speaking)?.says.orEmpty().lowercase()
        assertFalse("she states no jam or delay: \"$says\"", listOf("jam", "delay", "clear road", "heavy", "minutes late").any { it in says })
        meg.cancel()
    }

    /** A storm on the map: Traffic, zoom and End tapped at random while guiding. Nothing crashes, only Google's traffic opens. */
    @Test fun aStormOfTapsOnTheMap() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        started()
        val rnd = Random(21)
        repeat(STORM) {
            when (rnd.nextInt(4)) {
                0 -> d.tapDescribed("Traffic in Google Maps")
                1 -> d.tapDescribed("Zoom in")
                2 -> d.tapDescribed("Zoom out")
                else -> { fix(40f); d.settle(MonkeyHarness.FRAME_MS * 3) }
            }
        }
        val opened = started()
        assertTrue("only Google's traffic was opened: $opened", opened.all { it.`package` == TrafficView.MAPS && "layer=traffic" in it.dataString.orEmpty() })
        assertTrue("guidance survived: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
    }

    private companion object {
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val STORM = 40
    }
}

/** The same, on the S24 in landscape (the phone build's target): the same journeys, and its own render. */
@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class DailyTrafficPhoneTest : DailyTrafficTest()
