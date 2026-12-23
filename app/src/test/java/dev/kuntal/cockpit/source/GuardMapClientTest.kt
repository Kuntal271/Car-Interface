package dev.kuntal.cockpit.source

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The map's HTTP client: Cockpit's name on every request, and as many at once as MapLibre's own client asks for (20 a host). */
class GuardMapClientTest {
    private val agents: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val now = AtomicInteger()
    private val most = AtomicInteger()

    /** A tile server that takes [SLOW_MS] a tile, one tile a connection. */
    private fun serve(server: ServerSocket) {
        val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        pool.execute {
            while (!server.isClosed) {
                val c = try { server.accept() } catch (_: IOException) { return@execute }
                pool.execute {
                    c.use {
                        val asked = it.getInputStream().bufferedReader().lineSequence().takeWhile { l -> l.isNotEmpty() }.toList()
                        agents += asked.filter { l -> l.startsWith("User-Agent: ") }.map { l -> l.substringAfter(": ") }
                        most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
                        Thread.sleep(SLOW_MS)
                        now.decrementAndGet()
                        it.getOutputStream().write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }
    }

    @Test fun ourNameAndMapLibresOwnParallelRequests() = ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1")).use { server ->
        serve(server)
        val client = mapClient()
        val left = CountDownLatch(TILES)
        repeat(TILES) { i ->
            client.newCall(Request.Builder().url("http://127.0.0.1:${server.localPort}/$i").header("User-Agent", "someone else").build())
                .enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = left.countDown()
                    override fun onResponse(call: Call, response: Response) { response.close(); left.countDown() }
                })
        }
        assertTrue("every tile answered", left.await(30, TimeUnit.SECONDS))
        assertEquals(setOf(OfflineMaps.USER_AGENT), agents.toSet())
        assertEquals("tiles asked for at once", 20, most.get())
    }

    private companion object { const val TILES = 60; const val SLOW_MS = 150L; const val BACKLOG = 100 }
}
