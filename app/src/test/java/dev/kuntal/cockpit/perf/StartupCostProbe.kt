package dev.kuntal.cockpit.perf

import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.MemoryTripStore
import org.junit.Assume.assumeTrue
import org.junit.Test

/** What building the app's data costs at start (JVM, warm). Opt-in with -PperfProbe=1. */
class StartupCostProbe {
    @Test fun cockpitData() {
        assumeTrue(System.getProperty("perfProbe").orEmpty().isNotEmpty())
        repeat(5) { CockpitData(true, MemoryTripStore()) }
        val n = 20
        val t0 = System.nanoTime()
        repeat(n) { CockpitData(true, MemoryTripStore()) }
        println("probe: CockpitData(demo) %.2f ms each".format((System.nanoTime() - t0) / 1e6 / n))
        val t1 = System.nanoTime()
        repeat(n) { CockpitData(true, MemoryTripStore()).trips.all() }
        println("probe: CockpitData(demo) + trips.all() %.2f ms each".format((System.nanoTime() - t1) / 1e6 / n))
    }
}
