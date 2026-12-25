package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.CommandGuard
import dev.kuntal.cockpit.vehicle.FaultReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    /** Reading the fault memory is allowed; clearing it (mode 04) and every other service stays blocked. This test is the tripwire. */
    @Test fun faultReadsAreAllowedAndClearingStaysBlocked() {
        assertTrue(CommandGuard.isAllowed("03")); assertTrue(CommandGuard.isAllowed("07"))
        listOf("0300", "04", "0400", "0A", "1902", "14FFFF").forEach { assertFalse("must stay blocked: $it", CommandGuard.isAllowed(it)) }
    }

    @Test fun mockCodesAreDeterministicAndLabelled() {
        val a = MockDiagSource().faults(); val b = MockDiagSource().faults()
        assertEquals(a, b); assertEquals(3, a.size)
        assertTrue(a.all { it.code.matches(Regex("P[0-3][0-9A-F]{3}")) })
        assertTrue(MockDiagSource().demo); assertTrue(DiagNote.EXPLAIN_DEMO.contains("invented"))
        assertTrue(a.any { it.freeze == null }); assertTrue(a.any { it.freeze != null })
    }

    @Test fun realSourceIsNullUntilTheAdapterHasAnswered() {
        val hub = MutableStateFlow<FaultReport?>(null)
        val d = ObdDiagSource(hub)
        assertFalse(d.demo)
        assertNull(d.faults())
        hub.value = FaultReport(stored = null, pending = null, readAtMs = 1)
        assertNull("an unreadable reply is not 'no faults'", d.faults())
        hub.value = FaultReport(stored = emptyList(), pending = null, readAtMs = 2)
        assertEquals(emptyList<Dtc>(), d.faults())
    }

    @Test fun realCodesAreStoredFirstAndPendingDuplicatesAreDropped() = runTest {
        val hub = MutableStateFlow<FaultReport?>(FaultReport(listOf("P0299", "P1234"), listOf("P0299", "P0303"), 5))
        val got = ObdDiagSource(hub).updates().first()!!
        assertEquals(listOf("P0299", "P1234", "P0303"), got.map { it.code })
        assertEquals(listOf(DtcStatus.Stored, DtcStatus.Stored, DtcStatus.Pending), got.map { it.status })
        assertEquals("Turbocharger underboost", got[0].title)
        assertEquals("Cylinder 3 misfire detected", got[2].title)
        assertEquals("Powertrain fault", got[1].title)
        assertTrue(got[1].detail, got[1].detail.contains("Ford code this app does not know")); assertTrue(got[0].detail.contains("Generic"))
        assertTrue(got.all { it.freeze == null })
    }

    @Test fun hubClearsOnSourceChange() {
        FaultHub.publish(FaultReport(listOf("P0299"), emptyList(), 1))
        dev.kuntal.cockpit.source.Sources.states(Settings())
        assertNull(FaultHub.reports.value)
    }

    @Test fun codeFamilies() {
        assertTrue(DtcText.family("P0420").startsWith("Generic")); assertTrue(DtcText.family("P2195").startsWith("Generic"))
        assertTrue(DtcText.family("P1000").startsWith("Ford")); assertTrue(DtcText.family("U0100").startsWith("Generic"))
        assertTrue(DtcText.family("B1342").startsWith("Ford"))
        assertEquals("Network fault", DtcText.title("U3000"))
    }
}
