package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.vehicle.ElmClient
import dev.kuntal.cockpit.vehicle.Transport
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Collections
import java.util.concurrent.Executors

/** The adapter's conversation runs beside the main thread, and what it says reaches a busy screen as its newest reading only. */
class OffMainSourceTest {
    private val talkedOn = Collections.synchronizedSet(mutableSetOf<Thread>())
    private val adapter = object : Transport {
        override suspend fun open() { talkedOn += Thread.currentThread() }
        override suspend fun close() { talkedOn += Thread.currentThread() }
        override suspend fun exchange(cmd: String): String {
            talkedOn += Thread.currentThread()
            if (talked++ > 40) throw IOException("gone")
            return "NO DATA"
        }
    }
    @Volatile private var talked = 0

    @Test fun `nothing of the adapter's conversation runs on the collector's thread`() = runBlocking {
        withTimeout(20_000) { Sources.offMain(ElmClient(adapter)).samples().catch { if (it !is IOException) throw it }.toList() }
        assertTrue("it was talked to", talkedOn.isNotEmpty())
        assertTrue("$talkedOn", Thread.currentThread() !in talkedOn)
    }

    @Test fun `after a stall the next reading is the newest, not the oldest kept`() = runBlocking {
        val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val src = object : VehicleSource {
            override fun samples() = flow { for (i in 1L..20L) { emit(VehicleSample(tsMs = i, speedKmh = i.toDouble())); delay(5) } }
        }
        val seen = mutableListOf<Long>()
        one.use {
            withTimeout(20_000) {
                Sources.offMain(src, it).samples().take(2).collect { s ->
                    seen += s.tsMs
                    if (seen.size == 1) Thread.sleep(1_000)          // the main thread is busy
                }
            }
        }
        assertEquals(20L, seen.last())
    }
}
