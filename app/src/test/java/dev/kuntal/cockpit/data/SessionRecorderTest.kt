package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.DevLaunch
import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionRecorderTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun oneFilePerSessionReadableBackAndRepeatsSkipped() {
        val r = SessionRecorder(tmp.root, flushEvery = 1)
        val a = VehicleSample(1, rpm = 800.0); val b = VehicleSample(2, rpm = 900.0)
        r.accept(a) { "session-1.csv" }; r.accept(a) { "x" }; r.accept(b) { "x" }
        assertTrue(r.recording); r.stop(); assertFalse(r.recording)
        val back = tmp.root.resolve("000001-session-1.csv").useLines { SessionCsv.read(it) }
        assertEquals(listOf(a, b), back)
    }

    @Test fun keepsOnlyTheNewestFiles() {
        val r = SessionRecorder(tmp.root, keep = 3)
        for (i in 1..5) { r.accept(VehicleSample(i.toLong())) { "session-$i.csv" }; r.stop() }
        assertEquals(listOf("000005-session-5.csv", "000004-session-4.csv", "000003-session-3.csv"), r.files().map { it.name })
    }

    @Test fun recordingIsOffByDefaultAndStoredAsASetting() {
        assertFalse(Settings().recordSessions)
        assertTrue(Settings.fromMap(Settings().copy(recordSessions = true).toMap()).recordSessions)
        assertFalse(Settings.fromMap(mapOf("record" to "yes")).recordSessions)
    }

    @Test fun replayHookTakesPlainFileNamesOnly() {
        assertEquals("session-20261209-1830.csv", DevLaunch.safeName("session-20261209-1830.csv"))
        for (bad in listOf("../trips.tsv", "a/b.csv", ".hidden", "", "x".repeat(200), "a\u0000b", "..")) assertNull(bad, DevLaunch.safeName(bad))
        val release = DevLaunch.parse(debuggable = false, bool = { false }, str = { if (it == "replay") "session-1.csv" else null })
        assertNull("release builds ignore the hook", release.replay)
    }
}
