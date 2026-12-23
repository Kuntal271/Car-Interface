package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.data.DriveHabits
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.TripCheckpoint
import dev.kuntal.cockpit.data.TripCheckpointStore
import dev.kuntal.cockpit.data.TripEnds
import dev.kuntal.cockpit.data.TripEvent
import dev.kuntal.cockpit.data.TripEventKind
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripState
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import kotlin.random.Random

/**
 * Every file the app keeps, damaged at random the way a bad flash cell, a power cut or a hand edit damages one (a line twice, a cell
 * lost, a digit changed, a huge number, the file cut short), then the screens that read them opened and scrolled. A damaged record may
 * be missing; it may never take the launcher down.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DamagedFilesStormTest : DailyBase() {
    private val rounds = (System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: 0) / ROUNDS_PER + 2
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L

    private fun trip(r: Random, at: Long) = TripRecord(
        at, at, at + r.nextLong(60_000, 7_200_000), r.nextDouble(1.0, 90.0), 40.0, 120.0, 0.9, 3.2,
        List(12) { TripPoint(r.nextInt(120).toDouble(), 0.4, 2_000) }, listOf(TripEvent(TripEventKind.TopSpeed, "Top speed 120 km/h", 30)),
        habits = DriveHabits(1, 2, 30, 0), ends = TripEnds(SavedKind.entries.random(r), if (r.nextBoolean()) SavedKind.Work else null),
    )

    /** One to four wounds to [text]. */
    private fun hurt(text: String, r: Random): String {
        var lines = text.lines().filter { it.isNotEmpty() }
        repeat(r.nextInt(1, 5)) {
            if (lines.isEmpty()) return ""
            val i = r.nextInt(lines.size)
            val cells = lines[i].split('\t').toMutableList()
            val c = r.nextInt(cells.size)
            lines = when (r.nextInt(7)) {
                6 -> lines.toMutableList().apply { this[i] = this[i] + "\t" + ODD.random(r) + "\tfrom a newer build" }
                0 -> lines + lines[i]
                1 -> lines.toMutableList().apply { cells.removeAt(c); this[i] = cells.joinToString("\t") }
                2 -> lines.toMutableList().apply { cells[c] = ODD[r.nextInt(ODD.size)]; this[i] = cells.joinToString("\t") }
                3 -> lines.toMutableList().apply { cells[c] = cells[c].map { ch -> if (ch.isDigit() && r.nextInt(4) == 0) '9' else ch }.joinToString(""); this[i] = cells.joinToString("\t") }
                4 -> lines.toMutableList().apply { this[i] = this[i].take(r.nextInt(this[i].length + 1)) }
                else -> lines.toMutableList().apply { add(r.nextInt(lines.size), "\u0000\u0007 garbage \uFFFD") }
            }
        }
        return lines.joinToString("\n")
    }

    @Test fun damagedFilesNeverTakeTheLauncherDown() {
        val bad = mutableListOf<String>()
        repeat(rounds) { n ->
            val s = seed * SPREAD + n
            val r = Random(s)
            val now = System.currentTimeMillis()
            val trips = List(8) { trip(r, now - it * DAY - 8_000_000) }
            File(app.filesDir, "trips.tsv").writeText(hurt(trips.joinToString("\n", transform = FileTripStore::encode), r))
            File(app.filesDir, "fuel.tsv").writeText(hurt(List(5) { FileFuelLog.encode(FuelFill(now - it * DAY, now - it * DAY, 20.0 + it, 2_000, 50_000 - it * 300)) }.joinToString("\n"), r))
            File(app.filesDir, "service.tsv").writeText(hurt("oil\t${now - 100 * DAY}\t45000\ntyres\t${now - 9 * DAY}\t-", r))
            val at = now - if (r.nextBoolean()) 60_000 else DAY
            File(app.filesDir, "trip-open.txt").writeText(
                TripCheckpointStore.encode(TripCheckpoint(at, "tcp:192.168.0.10:35000", TripState(distanceKm = 12.0, elapsedSec = 900), trip(r, at - 900_000))).let { if (r.nextBoolean()) hurt(it, r) else it },
            )
            reopenStores()
            val car = r.nextBoolean()
            settings { Settings.fromMap(mapOf("demoData" to "false", "alerts" to "false"), carData = car).let { it.copy(home = it.home.copy(tiles = listOf(HomeTile.Mileage, HomeTile.LastTrip, HomeTile.DriveScore))) } }
            for (screen in listOf("Home", "Trips", "Diagnostics", "Standby")) {
                val d = try { drive(screen) } catch (e: RuntimeException) { bad += "seed $s car=$car $screen opening: ${e.javaClass.simpleName}: ${e.message?.replace(DIGITS, "#")}"; continue }
                d.settle(800)
                if (screen == "Trips") {
                    d.m.act("scroll and pick") { repeat(4) { d.m.drag(260f to 700f, 260f to 340f, 5, 16); d.settle(200); d.tapAt(260f, 330f + 80 * r.nextInt(5), 200) } }
                    d.m.act("fuel log") { if (d.has("Fuel log")) d.tap("Fuel log") }
                }
                d.m.act("draw") { d.m.draw(); d.m.key(KeyEvent.KEYCODE_BACK); d.settle() }
                d.m.failures.forEach { bad += "seed $s car=$car $screen ${it.action}: ${it.signature.replace(DIGITS, "#")}" }
                d.m.finish()
            }
        }
        assertTrue("damaged files broke ${bad.size} screens:\n" + bad.groupBy { it.substringAfter(": ") }.entries.joinToString("\n") { "  ${it.value.size}x ${it.value.first()}" }, bad.isEmpty())
    }

    /** The settings file with a value of the wrong type or no sense under every key: read, drawn, and written back whole. */
    @Test fun aDamagedSettingsFileIsReadAsSettingsThatWork() {
        val own = INSTANCE.get(null)          // Meg and the core hold this one: it goes back for the tests after this
        try { damagedSettings() } finally { INSTANCE.set(null, own) }
    }

    private fun damagedSettings() {
        repeat(rounds * SETTINGS_ROUNDS) { n ->
            val s = seed * SPREAD + n
            val r = Random(s)
            val sp = app.getSharedPreferences("cockpit_settings", 0)
            sp.edit().clear().apply {
                for (k in Settings().toMap().keys) when (r.nextInt(6)) {
                    0 -> putInt(k, r.nextInt()); 1 -> putBoolean(k, r.nextBoolean()); 2 -> putString(k, ODD[r.nextInt(ODD.size)])
                    3 -> putLong(k, Long.MIN_VALUE); 4 -> putStringSet(k, setOf("a", ",", "\t")); else -> Unit
                }
            }.commit()
            forgetSettings()
            val store = SettingsStore.get(app)
            val read = store.flow.value
            assertTrue("seed $s: not a fixed point: $read", read == read.sanitized())
            store.update { it.copy(tcpPort = 1234) }
            forgetSettings()
            assertTrue("seed $s: lost on the next start", SettingsStore.get(app).flow.value.let { it == read.copy(tcpPort = 1234) })
        }
    }

    private fun forgetSettings() = INSTANCE.set(null, null)

    /** The stores read their files once per process: a new core is a new process. */
    private fun reopenStores() {
        CockpitCore.current()?.close()
        CockpitCore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }

    private companion object {
        val INSTANCE: java.lang.reflect.Field = SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }
        val DIGITS = Regex("\\d{6,}")
        const val ROUNDS_PER = 40
        const val SETTINGS_ROUNDS = 20
        const val SPREAD = 1_000L
        const val DAY = 86_400_000L
        val ODD = listOf("", "-", "NaN", "Infinity", "-1", "0", "1e308", "9223372036854775807", "-9223372036854775808", "99999999999999999999", "x", "true", "\uD83D", ",;,;", " 7 ")
    }
}
