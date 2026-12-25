package dev.kuntal.cockpit.source

import android.util.AtomicFile
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Stop
import dev.kuntal.cockpit.data.Turn
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * The route being guided, kept whole in a file (item 17), so a restart within two hours (NavStore's resume) guides on with no
 * network. It is written through [AtomicFile]: a power cut in the middle of a write leaves the old route or the new one, never half
 * of one. A file that does not parse, that breaks any rule of a route, or that goes somewhere else than the drive resumed, is no route.
 */
internal class RouteFile(
    file: File?,
    /** Runs the file's work, one after the other, so a delete always wins over the write before it ([WRITER] in the app). */
    private val io: Executor = Executor { it.run() },
    private val wall: () -> Long = System::currentTimeMillis,
) {
    private val atomic = file?.let(::AtomicFile)

    /** Keeps [r] in place of the route before; null forgets it. The work is [io]'s: a long line is thousands of points and a disk sync. */
    fun save(r: Route?) {
        val f = atomic ?: return
        val at = wall()
        io.execute { if (r == null) runCatching { f.delete() } else write(f, r, at) }
    }

    private fun write(f: AtomicFile, r: Route, at: Long) {
        val body = runCatching { encode(r, at).toByteArray() }.getOrNull() ?: return
        val out = runCatching { f.startWrite() }.getOrNull() ?: return
        runCatching { out.write(body); f.finishWrite(out) }.onFailure { f.failWrite(out) }
    }

    /** [load], read and parsed by [io] after any write still waiting there. */
    suspend fun kept(to: Destination): Route? = if (atomic == null) null else withContext(io.asCoroutineDispatcher()) { load(to) }

    /** The route kept for a drive to [to], or null: none kept, damaged, for another destination, or older than [MAX_AGE_MS]. */
    fun load(to: Destination): Route? {
        val f = atomic ?: return null
        val now = wall()
        val r = runCatching { decode(String(f.readFully()), now) }.getOrNull() ?: return null
        return r.takeIf { it.to == to }
    }

    companion object {
        /** The process's one thread for the kept route: never the main thread, which draws the new route meanwhile. */
        val WRITER: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "nav-route-io").apply { isDaemon = true } }

        private const val VERSION = 1
        private const val EXIT = 3
        private const val NO_EXIT = -1
        private const val ROAD = 4                         // the road's own name (spoken directions); a file from before has none
        /** A route this old is not guided on after a restart: roads, closures and the driver's plans change. */
        const val MAX_AGE_MS = 2 * 60 * 60 * 1000L

        fun encode(r: Route, atMs: Long): String = JSONObject()
            .put("v", VERSION)
            .put("at", atMs)
            .put("to", place(r.to))
            .put("distanceM", r.distanceM)
            .put("durationS", r.durationS)
            .put("points", JSONArray().also { a -> r.points.forEach { a.put(it.lat).put(it.lon) } })
            .put("steps", JSONArray().also { a -> r.steps.forEach { s -> a.put(step(s)) } })
            .put("stops", JSONArray().also { a -> r.stops.forEach { s -> a.put(place(s.place).put("i", s.pointIndex)) } })
            .toString()

        /** The route in [body], or null when anything in it is not a route (a damaged file throws here and reads as none). */
        fun decode(body: String, nowMs: Long): Route? {
            val o = JSONObject(body)
            if (o.getInt("v") != VERSION || nowMs - o.getLong("at") !in 0..MAX_AGE_MS) return null    // a clock not set yet: age unknown
            val points = points(o.getJSONArray("points"))
            val inLine = points.indices
            val steps = o.getJSONArray("steps").let { a -> (0 until a.length()).map { step(a.getJSONArray(it)) } }
            val stops = o.getJSONArray("stops").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Stop(place(it), it.getInt("i")) } } }
            require(steps.isNotEmpty() && steps.all { it.pointIndex in inLine } && stops.all { it.pointIndex in inLine })
            val distance = o.getDouble("distanceM").also { require(it.isFinite() && it >= 0) }
            val duration = o.getDouble("durationS").also { require(it.isFinite() && it >= 0) }
            return Route(points, steps, distance, duration, place(o.getJSONObject("to")), stops)
        }

        /** The line, two numbers a point; fewer than two points, an odd count or a point off the earth throws. */
        private fun points(flat: JSONArray): List<LatLon> {
            require(flat.length() % 2 == 0)
            return (0 until flat.length() / 2).map { LatLon(flat.getDouble(2 * it), flat.getDouble(2 * it + 1)) }
                .also { p -> require(p.size >= 2 && p.all { it.valid }) }
        }

        private fun step(s: Step) = JSONArray().put(s.pointIndex).put(s.turn.name).put(s.instruction).put(s.exit ?: NO_EXIT).put(s.road)

        private fun step(a: JSONArray) = Step(a.getInt(0), Turn.valueOf(a.getString(1)), a.getString(2), a.getInt(EXIT).takeIf { it >= 0 }, a.optString(ROAD))

        private fun place(d: Destination) = JSONObject().put("name", d.name).put("detail", d.detail).put("lat", d.at.lat).put("lon", d.at.lon)

        private fun place(o: JSONObject): Destination {
            val d = Destination(o.getString("name"), o.getString("detail"), LatLon(o.getDouble("lat"), o.getDouble("lon")))
            require(d.at.valid && d.name.isNotBlank())
            return d
        }
    }
}
