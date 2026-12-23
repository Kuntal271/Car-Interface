package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.ServiceRecord
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A copy of everything (backlog 13): the file, what it refuses, and what bringing it in adds. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CockpitCopyTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    /** Meg and the settings store are process singletons: each test starts with its own app's (Robolectric makes a new one per test). */
    @org.junit.Before fun freshSingletons() {
        Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { f ->
            (f.get(Meg) as? dev.kuntal.cockpit.voice.android.MegController)?.shutdown(); f.set(Meg, null)
        }
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }

    private fun trip(id: Long, demo: Boolean = false) =
        TripRecord(id, id * 1000, id * 1000 + 600_000, 12.5, 30.0, 80.0, null, 1.1, emptyList(), emptyList(), demo = demo)

    // ---- the file ------------------------------------------------------------------------------------------------------------

    @Test fun aFileReadsBackAsWrittenEvenWithLinesThatLookLikeItsOwn() {
        val sections = linkedMapOf("notes" to listOf("== end looks like the end", "\\starts with a backslash", "", "plain"), "trips" to emptyList())
        val read = CopyFormat.read(1) { CopyFormat.write("dev.kuntal.cockpit 1.0", sections) }
        assertTrue(read.toString(), read is CopyFormat.Read.Ok)
        assertEquals(sections, (read as CopyFormat.Read.Ok).sections)
        assertEquals("dev.kuntal.cockpit 1.0", read.from)
    }

    @Test fun aCutForeignNewerOrHugeFileIsRefusedAndSaysWhy() {
        val good = CopyFormat.write("x", mapOf("notes" to listOf("a", "b", "c")))
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Cut), CopyFormat.read(1) { good.dropLast(good.length / 3) })
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Cut), CopyFormat.read(1) { good.replace("\nb\n", "\nB\n") })
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Foreign), CopyFormat.read(1) { "id,start,end\n1,2,3\n" })
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Foreign), CopyFormat.read(1) { "" })
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Newer), CopyFormat.read(1) { good.replaceFirst("cockpit-copy 1", "cockpit-copy 2") })
        var loaded = false
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.TooBig), CopyFormat.read(CopyFormat.MAX_BYTES + 1) { loaded = true; good })
        assertTrue("a huge file is never loaded", !loaded)
    }

    // ---- what is added -----------------------------------------------------------------------------------------------------------

    @Test fun nothingTwiceNothingFromADemoAndTheNewerServiceRecordWins() {
        assertEquals(listOf(3L), CopyMerge.trips(listOf(trip(1), trip(2)), listOf(trip(2), trip(3), trip(4, demo = true), trip(3))).map { it.id })
        assertEquals(listOf(9L), CopyMerge.fuel(listOf(FuelFill(8, 8, 30.0)), listOf(FuelFill(8, 8, 30.0), FuelFill(9, 9, 20.0), FuelFill(10, 10, 5.0, demo = true))).map { it.id })
        val have = listOf(ServiceRecord("oil", doneMs = 100), ServiceRecord("tyres", doneMs = 500))
        val put = CopyMerge.service(have, listOf(ServiceRecord("oil", 300), ServiceRecord("tyres", 200), ServiceRecord("brakes", 50), ServiceRecord("coolant", 10, demo = true)))
        assertEquals(setOf("oil" to 300L, "brakes" to 50L), put.map { it.item to it.doneMs }.toSet())
        assertEquals(listOf("new" to 0L), CopyMerge.notes(listOf("Parked on level 3" to 60_000L), listOf("parked on level 3 " to 60_500L, "new" to 0L)))
        assertEquals(listOf(NavStart(2, "b", "B")), CopyMerge.navs(listOf(NavStart(1, "a", "A")), listOf(NavStart(1, "a", "A"), NavStart(2, "b", "B"))))
        assertEquals(listOf("home", "office", "gym"), CopyMerge.recents(listOf("home", "office"), listOf("office", "gym"), cap = 12))
    }

    @Test fun liteNeverTakesTheCarsAdapterAndTheCopyNeverSwitchesCarDataOn() {
        val phone = Settings(source = SourceKind.ObdBluetooth, btAddress = "AA:BB:CC:DD:EE:FF", btName = "OBDII", theme = ThemeId.Midnight).sanitized()
        val lite = Settings(carData = false).sanitized()
        val after = CopyMerge.settings(lite, phone.toMap())
        assertEquals(false, after.carData)
        assertEquals("", after.btAddress)
        assertEquals(ThemeId.Midnight, after.theme)
        val unit = CopyMerge.settings(Settings(), phone.toMap())
        assertEquals("the adapter belongs to the install it was paired on", "", unit.btAddress)
    }

    /** The head unit on its own adapter, before any copy: Bluetooth OBD, recording on, no demo data, one app blocked. */
    private fun unitOnItsAdapter() = Settings(
        source = SourceKind.ObdBluetooth, btAddress = "11:22:33:44:55:66", btName = "Vgate", tcpHost = "192.168.0.10", tcpPort = 35001,
        recordSessions = true, demoData = false, screenBlocked = setOf("com.bank.unit"), screenSeeded = true,
    ).sanitized()

    private fun assertStillOnItsAdapter(what: String, after: Settings) {
        val before = unitOnItsAdapter()
        assertEquals("$what: source", SourceKind.ObdBluetooth, after.source)
        assertEquals("$what: adapter", "11:22:33:44:55:66" to "Vgate", after.btAddress to after.btName)
        assertEquals("$what: Wi-Fi adapter", before.tcpHost to before.tcpPort, after.tcpHost to after.tcpPort)
        assertEquals("$what: last adapter", before.lastObd, after.lastObd)
        assertEquals("$what: recording", true, after.recordSessions)
        assertEquals("$what: demo data", false, after.demoData)
        assertEquals("$what: car data", true, after.carData)
    }

    /** A copy from the S24's demo (simulator, demo data) and one from Lite, brought into the unit through the app's own stores. */
    @Test fun aDemoCopyAndALiteCopyLeaveTheUnitOnItsOwnAdapterAndJoinTheBlockedApps() {
        val demo = Settings(source = SourceKind.Simulator, demoData = true, recordSessions = false, theme = ThemeId.Midnight,
            btAddress = "AA:AA:AA:AA:AA:AA", screenBlocked = setOf("com.bank.phone"), screenSeeded = false).sanitized()
        val lite = Settings(carData = false, theme = ThemeId.Midnight, screenBlocked = setOf("com.wallet.lite")).sanitized()
        for ((what, from) in listOf("demo" to demo, "lite" to lite)) {
            SettingsStore.get(app).update { unitOnItsAdapter() }
            // the demo's history is never in its file (a simulated drive is not recorded): it comes with demo data switched on
            val text = CopyFormat.write("x", linkedMapOf("settings" to from.toMap().map { (k, v) -> "$k\t$v" }))
            val added = CockpitCopyIo.bringIn(app, CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok)
            val after = SettingsStore.get(app).flow.value
            assertStillOnItsAdapter(what, after)
            assertEquals("$what: no invented drives", 0, added.trips)
            assertTrue("$what: no demo trip", CockpitCore.get(app).trips.all().none { it.demo })
            assertEquals("$what: the copy's look comes in", ThemeId.Midnight, after.theme)
            assertEquals("$what: blocked apps joined", unitOnItsAdapter().screenBlocked + from.screenBlocked, after.screenBlocked)
            assertEquals("$what: first-run seed kept", true, after.screenSeeded)
        }
    }

    @Test fun theUnitsCopyNeverPutsThePhoneOnItsAdapter() {
        val phone = Settings(source = SourceKind.Simulator, demoData = true).sanitized()
        val after = CopyMerge.settings(phone, unitOnItsAdapter().toMap())
        assertEquals(SourceKind.Simulator, after.source)
        assertEquals("", after.btAddress)
        assertEquals(true, after.demoData)
        assertEquals(false, after.recordSessions)
    }

    // ---- the whole way, through the app's own stores ---------------------------------------------------------------------------

    @Test fun aRoundTripIntoAnEmptyAppGivesEqualDataAndASecondAddsNothing() {
        val core = CockpitCore.get(app)
        val meg = Meg.get(app)
        core.trips.add(trip(1)); core.trips.add(trip(2))
        core.fuel.add(FuelFill(5, 5_000, 31.5, rupees = 3200))
        core.service.put(ServiceRecord("oil", 1_000, odoKm = 42_000))
        meg.memos.add("the locker code is 4417", 70_000)
        meg.navLog.add(NavStart(9_000, "airport", "Airport"))
        SettingsStore.get(app).update { it.copy(theme = ThemeId.Midnight, speedReminderKmh = 100) }
        Thread.sleep(SETTLE_MS)                                  // the stores write their files on their own thread
        val text = CockpitCopyIo.make(app)
        assertTrue("readable: the note is in the file as words", "the locker code is 4417" in text)

        val before = Snapshot.of(app)
        // an empty app: every file gone, every store forgotten, then the copy brought in
        for (f in listOf("trips.tsv", "fuel.tsv", "service.tsv", "meg-notes.tsv", "meg-navigations.tsv")) File(app.filesDir, f).delete()
        Fresh.stores(app)
        SettingsStore.get(app).update { Settings() }
        val ok = CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok
        assertEquals("2 trips, 1 fill-up, 1 service record, 1 note, 1 navigation", CockpitCopyIo.counts(app, ok).said())
        CockpitCopyIo.bringIn(app, ok)
        assertEquals(before, Snapshot.of(app))
        assertEquals("brought in twice, nothing is added the second time", "nothing but the settings", CockpitCopyIo.bringIn(app, ok).said())
        assertEquals(before, Snapshot.of(app))
    }

    @Test fun homeAndWorkTravelOnlyIntoAnAppThatHasNoneOfItsOwn() {
        val prefs = app.getSharedPreferences("opennav", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("nav.saved.home", "12.97|77.59|Home on the phone").putString("nav.saved.work", "12.93|77.62|Office").commit()
        val text = CockpitCopyIo.make(app)
        val ok = CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok
        prefs.edit().clear().putString("nav.saved.home", "13.0|77.6|Home in the car").commit()
        val added = CockpitCopyIo.bringIn(app, ok)
        assertEquals("the car's own Home stays", "13.0|77.6|Home in the car", prefs.getString("nav.saved.home", null))
        assertEquals("an empty Work is filled", "12.93|77.62|Office", prefs.getString("nav.saved.work", null))
        assertTrue(added.said(), added.places >= 1)
    }

    /** What the driver has, compared across a round trip. */
    private data class Snapshot(val trips: List<Long>, val fills: List<Long>, val service: Set<Pair<String, Long>>, val notes: List<String>,
                                val navs: List<NavStart>, val theme: ThemeId, val speed: Int) {
        companion object {
            fun of(app: android.app.Application): Snapshot {
                val core = CockpitCore.get(app); val meg = Meg.get(app); val s = SettingsStore.get(app).flow.value
                return Snapshot(core.trips.all().map { it.id }.sorted(), core.fuel.all().map { it.id }.sorted(),
                    core.service.all().map { it.item to it.doneMs }.toSet(), meg.memos.all().map { it.text }.sorted(), meg.navLog.all(),
                    s.theme, s.speedReminderKmh)
            }
        }
    }

    private object Fresh {
        /** The process-wide stores read their files again (as after a reinstall), so the test starts from an empty app. */
        fun stores(app: android.app.Application) {
            CockpitCore::class.java.declaredFields.firstOrNull { it.name == "instance" }?.apply { isAccessible = true }?.set(null, null)
            Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { f ->
                (f.get(Meg) as? dev.kuntal.cockpit.voice.android.MegController)?.shutdown(); f.set(Meg, null)
            }
            SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
            check(CockpitCore.get(app).trips.all().isEmpty()) { "the trips are still there" }
        }
    }

    private companion object {
        const val SETTLE_MS = 300L
    }
}
