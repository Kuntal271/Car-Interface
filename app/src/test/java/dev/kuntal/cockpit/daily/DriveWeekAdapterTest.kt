package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Drive finding 22 (claude/team-qa-drive, round 2): the adapter's Bluetooth drops at 60 km/h. Cockpit is already reconnecting by
 * itself, so Home says so instead of telling the driver to tap to connect. The tester's test, with the tester's fake adapter.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekAdapterTest : DriveWeekRig() {
    private val adapter = DroppingAdapter()

    @After fun over() = adapter.close()

    @Test fun whenTheAdapterDropsHomeSaysItIsReconnecting() {
        val d = onTheAdapter()
        adapter.drop()
        assertTrue("${d.texts()}", d.waitReal(10_000) { d.has("No data") })
        assertFalse("Cockpit retries by itself; the driver at 60 km/h is told to: ${d.texts()}", d.has("Tap to connect the OBD adapter"))
        assertTrue("it says what it is doing: ${d.texts()}", d.has("Reconnecting to the OBD adapter\u2026"))
    }

    private fun onTheAdapter(): HomeDriver {
        settings { it.copy(source = SourceKind.ObdTcp, tcpHost = "127.0.0.1", tcpPort = adapter.port, demoData = false) }
        val d = drive("Home")
        assertTrue("60 km/h from the adapter: ${d.texts()}", d.waitReal(20_000) { d.has("60") })
        return d
    }
}

/** An ELM327 on the loopback that says 60 km/h at 2,000 rpm. [drop] cuts the link, as Bluetooth going out of range; it answers again at once. */
private class DroppingAdapter {
    private val server = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
    private val links = CopyOnWriteArrayList<Socket>()
    val port: Int get() = server.localPort

    init {
        thread(isDaemon = true) {
            runCatching { while (true) server.accept().let { s -> links += s; thread(isDaemon = true) { runCatching { talk(s) } } } }
        }
    }

    fun drop() { links.forEach { it.close() }; links.clear() }
    fun close() { server.close(); drop() }

    private fun talk(s: Socket) {
        val asked = StringBuilder()
        while (true) {
            val c = s.getInputStream().read()
            if (c < 0) return
            if (c != '\r'.code) { asked.append(c.toChar()); continue }
            s.getOutputStream().run { write("${reply(asked.toString().replace(" ", "").uppercase())}\r\r>".toByteArray()); flush() }
            asked.clear()
        }
    }

    private fun reply(q: String) = when {
        q == "ATZ" || q == "ATI" -> "ELM327 v1.5"
        q.startsWith("AT") -> "OK"
        q.startsWith("0100") -> "410018198001"
        q.startsWith("0120") -> "412000000000"
        q.startsWith("010C") -> "410C1F40"
        q.startsWith("010D") -> "410D3C"
        q.startsWith("0105") -> "410578"
        else -> "NO DATA"
    }

    private companion object { const val BACKLOG = 5 }
}
