package dev.kuntal.cockpit.monkey

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.TripRecord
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

/** The copy of everything: damaged on its way, full of nonsense under a good checksum, and brought in while a drive is being recorded. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CopyStormTest : DailyBase() {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val now = System.currentTimeMillis()
    private fun trip(at: Long, km: Double) = TripRecord(at, at, at + 600_000, km, 40.0, 80.0, null, null, emptyList(), emptyList())
    private fun read(text: String) = CopyFormat.read(text.toByteArray().size.toLong()) { text }

    private fun fill() {
        val core = CockpitCore.get(app)
        repeat(5) { core.trips.add(trip(now - it * DAY - 900_000, 10.0 + it)) }
        core.fuel.add(FuelFill(now - DAY, now - DAY, 20.0, 2_100))
        core.service.put(dev.kuntal.cockpit.data.ServiceRecord("oil", now - 30 * DAY, 45_000))
    }

    /** One byte changed, lost or doubled, or the end gone: refused. (A lost last line break is no damage.) */
    @Test fun aCopyDamagedAnywhereIsRefused() {
        settings { it.copy(demoData = false) }; fill()
        val good = CockpitCopyIo.make(app)
        assertTrue(read(good) is CopyFormat.Read.Ok)
        val r = Random(seed)
        repeat(2_000) { i ->
            val at = r.nextInt(good.length - 1)
            val bad = when (r.nextInt(4)) {
                0 -> good.replaceRange(at, at + 1, if (good[at] == '7') "8" else "7")
                1 -> good.removeRange(at, at + 1)
                2 -> good.take(at)
                else -> good.replaceRange(at, at, good.substring(at, minOf(good.length, at + 20)) + "x")
            }
            assertTrue("seed $seed round $i: taken although damaged at $at", bad.trimEnd() == good.trimEnd() || read(bad) is CopyFormat.Read.Bad)
        }
    }

    /** Under a good checksum anything can stand (a copy from a build with a bug): nothing throws, and what is there stays. */
    @Test fun nonsenseUnderAGoodChecksumChangesNothingThatWasThere() {
        settings { it.copy(demoData = false) }; fill()
        val core = CockpitCore.get(app)
        val own = core.trips.all().map { it.id }.toSet()
        val lines = CockpitCopyIo.make(app).lines()
        repeat(60) { i ->
            val r = Random(seed * 1_000 + i)
            val sections = listOf("settings", "trips", "fuel", "service", "notes", "navigations", "places", "saved places", "what is this").associateWith {
                List(r.nextInt(6)) { lines.random(r).split('\t').shuffled(r).joinToString("\t").let { l -> if (r.nextInt(3) == 0) ODD.random(r) else if (r.nextInt(3) == 0) l + "\t" + ODD.random(r) else l } }
            }
            val text = CopyFormat.write("a\nb", sections)
            val ok = read(text)
            assertTrue("round $i", ok is CopyFormat.Read.Ok)
            assertEquals("round $i: the sections come back as written", sections, (ok as CopyFormat.Read.Ok).sections)
            CockpitCopyIo.counts(app, ok); CockpitCopyIo.bringIn(app, ok)
            val st = SettingsStore.get(app).flow.value
            assertEquals("round $i: the settings are sound", st.sanitized(), st)
            assertTrue("round $i: the unit's own trips stay", core.trips.all().map { it.id }.containsAll(own))
        }
        val d = drive("Home")
        for (s in listOf(6, 7, 0)) { d.m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * s); d.settle() }
        assertEquals(emptyList<Any>(), d.m.failures)
    }

    /** Cockpit Lite records by the GPS; a copy from a full app comes in on the way. The drive goes on as the same one. */
    @Test fun aCopyBroughtInDuringADriveDoesNotCutIt() {
        settings { Settings.fromMap(mapOf("alerts" to "false"), carData = false) }
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val gps = shadowOf(app.getSystemService(LocationManager::class.java))
        gps.setLocationEnabled(true); gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        fun fix(kmh: Float) = gps.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.97; longitude = 77.6; accuracy = 5f; speed = kmh / 3.6f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        val d = drive("Home")
        val core = CockpitCore.get(app)
        fun km() = ViewModelProvider(d.m.activity)[CockpitViewModel::class.java].state.value.trip.distanceKm
        assertTrue("driving", d.waitReal(20_000) { fix(100f); core.hub.tripOpen.value && km() > 0.02 })
        val before = km()
        val foreign = Settings(speedUnit = dev.kuntal.cockpit.data.SpeedUnit.MPH).toMap().map { (k, v) -> "$k\t$v" }
        val text = CopyFormat.write("full", mapOf("settings" to foreign, "trips" to listOf(FileTripStore.encode(trip(now - DAY, 9.0)))))
        CockpitCopyIo.bringIn(app, read(text) as CopyFormat.Read.Ok)
        assertTrue("the drive is still open", core.hub.tripOpen.value)
        assertTrue("Trip A goes on from $before, now ${km()}", d.waitReal(20_000) { fix(100f); km() > before + 0.02 })
        assertTrue("never back to zero", km() >= before)
    }

    private companion object {
        const val DAY = 86_400_000L
        val ODD = listOf("", "\t\t\t", "== end x", "== trips", "\\", "\\== x", "NaN\tNaN", "\uD83D", "9223372036854775807\t9223372036854775807\t1", "home\t", "source\tObdTcp", "homeTiles\t,,,", "x".repeat(5_000))
    }
}
