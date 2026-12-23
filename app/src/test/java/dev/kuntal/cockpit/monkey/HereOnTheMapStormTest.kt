package dev.kuntal.cockpit.monkey

import android.Manifest
import android.location.LocationManager
import android.view.KeyEvent
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.source.LocationFeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import kotlin.random.Random

/** "Here" on the real map, while it waits for the GPS: tapped twice, the map left, the app rebuilt or killed. The GPS always comes back to rest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HereOnTheMapStormTest : DailyBase() {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L

    @Suppress("UNCHECKED_CAST")
    private fun holders(): Set<String> = LocationFeed::class.java.getDeclaredField("holders").apply { isAccessible = true }.get(LocationFeed.of(app)) as Set<String>

    private fun HomeDriver.toHere() {
        if (DebugHooks.shown != "Split") { m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * 5); settle() }
        if (!has("Here") && !has("Set home")) OPEN.firstOrNull { has(it) }?.let { tap(it) }
        if (!has("Here") && has("Set home")) tap("Set home")
        else if (!has("Here") && has("Edit")) tap("Edit")
    }

    @Test fun theGpsRestsAfterHereHoweverTheWaitEnds() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = shadowOf(app.getSystemService(LocationManager::class.java))
        lm.setLocationEnabled(true); lm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val r = Random(seed)
        val d = drive("Home")
        d.toHere()
        assertTrue("the banner: ${d.texts()}", d.waitFor { d.has("Here") })
        var waits = 0
        repeat(ENDS) { i ->
            d.toHere(); d.settle()
            if (!d.has("Here")) return@repeat
            d.tap("Here", 60)
            if ("save-here" in holders()) waits++
            val how = r.nextInt(8)
            when (how) {
                0 -> { d.tap("Here", 0); d.tap("Here", 60) }
                1 -> d.tap("Cancel")
                2 -> { d.m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0); d.settle() }
                3 -> { d.m.key(KeyEvent.KEYCODE_BACK); d.settle() }
                4 -> d.m.configChange("w640dp-h800dp-port-mdpi")
                5 -> d.m.recreate()
                6 -> d.m.processDeath()
                else -> { d.m.home(); d.settle() }
            }
            if (how == 4) d.m.configChange(MonkeyHarness.HEAD_UNIT)
            if (how in listOf(1, 2, 3, 5, 6, 7)) assertTrue("seed $seed end $i ($how): the wait is over, held by ${holders()}", d.waitReal(3_000) { "save-here" !in holders() })
        }
        assertTrue("the GPS was woken now and then ($waits)", waits > 3)
        d.m.home(); d.settle()
        assertTrue("the GPS rests at the end: ${holders()}", d.waitReal(12_000) { "save-here" !in holders() })
        assertEquals(emptyList<Any>(), d.m.failures)
    }

    private companion object {
        const val ENDS = 24
        val OPEN = listOf("Where to?", "Search a place", "Search", "Navigate")
    }
}
