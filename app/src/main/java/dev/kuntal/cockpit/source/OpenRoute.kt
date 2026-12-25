package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.RoadLane
import dev.kuntal.cockpit.data.LaneSpot
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.PlaceQuery
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Polyline
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteSource
import dev.kuntal.cockpit.data.Stop
import dev.kuntal.cockpit.data.Manoeuvres
import dev.kuntal.cockpit.data.Step
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * The open map services the split screen routes with, all free and keyless: OSRM's public router for driving routes (OpenStreetMap
 * roads, the same data the map draws) and Nominatim for finding a place by name. [get] is the HTTP GET (swapped in tests); it
 * returns the body, or null when there is no connection, and throws [ServerError] on an HTTP error. Blocking: call off the main thread.
 */
class OpenRoute(private val pause: (Long) -> Unit = Thread::sleep, private val get: (String) -> String? = ::httpGet) : RouteSource {

    class ServerError(val code: Int) : IOException("HTTP $code")

    /**
     * Places called [query] around [near] (the car), as a driver says them ([PlaceQuery]: fillers dropped, "petrol pump" asked for as
     * fuel). A kind of place or an explicit "nearest" is searched in growing circles around the car and sorted closest first; a named
     * place is asked around the car first (bounded: a 100 km box only biased the ranking, so "airport" from Bengaluru answered Kerala,
     * Helsinki and Hong Kong), and everywhere only when that has nothing. With no position, everywhere. At most [limit].
     */
    fun search(query: String, near: LatLon?, limit: Int = SEARCH_LIMIT): Fetched<List<Destination>> {
        val pq = PlaceQuery.of(query.take(MAX_QUERY))
        if (pq.text.isEmpty()) return Fetched.Ok(emptyList())
        val url = "$NOMINATIM/search?format=jsonv2&addressdetails=0&limit=$limit&q=${enc(pq.text)}"
        val parse = { body: String -> parsePlaces(body, pq.osmTypes.takeIf { pq.kind }) }
        val car = near?.takeIf { it.valid } ?: return named(pq, fetch(url, parse))
        return named(pq, around(car, pq, url, parse))
    }

    /** The search around the car: growing circles (a kind, "nearest") or the 100 km box, then everywhere for a name it lacks. */
    private fun around(car: LatLon, pq: PlaceQuery, url: String, parse: (String) -> List<Destination>?): Fetched<List<Destination>> {
        val rings = if (pq.nearest) NEAR_RINGS else listOf(BIAS_DEG)
        var last: Fetched<List<Destination>> = Fetched.Ok(emptyList())
        for ((i, deg) in rings.withIndex()) {
            if (i > 0) pause(GAP_MS)                                 // Nominatim's rule: at most one request a second
            last = fetch("$url${box(car, deg)}&bounded=1", parse)
            if (last !is Fetched.Ok || last.value.isNotEmpty()) break
        }
        // the whole world only for a name: never for a kind or a "nearest" (a place 40 km off is not nearby: night review M6)
        if (last is Fetched.Ok && last.value.isEmpty() && !pq.nearest) {
            pause(GAP_MS)
            last = fetch("$url${box(car, BIAS_DEG)}", parse)
        }
        if (!pq.nearest || last !is Fetched.Ok) return last
        return Fetched.Ok(last.value.sortedBy { d -> MapMath.distanceM(car, d.at) })
    }

    /** A box [deg] degrees either side of [p], as Nominatim's viewbox (left, top, right, bottom). */
    private fun box(p: LatLon, deg: Double) = "&viewbox=${p.lon - deg},${p.lat + deg},${p.lon + deg},${p.lat - deg}"

    /**
     * A place found inside a bigger one is called by what was asked for: "Phoenix Marketcity" came back as the Starbucks inside it, and
     * a driver who asked for the mall must see the mall in the list and on the card.
     */
    private fun named(pq: PlaceQuery, r: Fetched<List<Destination>>): Fetched<List<Destination>> {
        if (r !is Fetched.Ok || pq.kind) return r
        val words = pq.text.lowercase().split(' ').filter { it.length > 1 }
        fun says(s: String) = words.isNotEmpty() && words.all { it in s.lowercase() }
        return Fetched.Ok(r.value.map { d ->
            if (says(d.name)) d else d.detail.split(", ").firstOrNull(::says)?.let { part ->
                Destination(part, (listOf(d.name) + d.detail.split(", ").filter { it != part }).joinToString(", "), d.at)
            } ?: d
        })
    }

    /** A driving route from [from] to [to]; [heading] (degrees, when moving) makes the router start the way the car points. */
    fun route(from: LatLon, to: Destination, heading: Float? = null): Fetched<Route> = route(from, emptyList(), to, heading)

    /** One request for the whole trip, through [vias] in order (OSRM takes them as more coordinates; the car's heading only at the start). */
    override fun route(from: LatLon, vias: List<Destination>, to: Destination, heading: Float?): Fetched<Route> {
        if (!from.valid || !to.at.valid || vias.any { !it.at.valid }) return Fetched.Failed(NetFail.NotFound)
        val rest = ";".repeat(vias.size + 1)
        val bearings = heading?.takeIf { it.isFinite() }?.let { "&bearings=${Math.floorMod(it.toInt(), FULL)},$BEARING_SLACK$rest" }.orEmpty()
        val coords = (listOf(from) + vias.map { it.at } + to.at).joinToString(";") { coord(it) }
        val url = "$OSRM/route/v1/driving/$coords?overview=full&geometries=polyline6&steps=true$bearings"
        return fetch(url) { body -> parseRoute(body, to, vias) }
    }

    private fun <T> fetch(url: String, parse: (String) -> T?): Fetched<T> = try {
        val body = get(url) ?: return Fetched.Failed(NetFail.Offline)
        parse(body)?.let { Fetched.Ok(it) } ?: Fetched.Failed(NetFail.NotFound)
    } catch (_: ServerError) {
        Fetched.Failed(NetFail.Server)
    } catch (_: JSONException) {
        Fetched.Failed(NetFail.Server)
    } catch (_: StackOverflowError) {
        // org.json reads nested arrays by recursion: a broken or hostile body of a million "[" must not take the whole app down.
        Fetched.Failed(NetFail.Server)
    } catch (_: IOException) {
        Fetched.Failed(NetFail.Offline)
    }

    companion object {
        const val OSRM = "https://router.project-osrm.org"
        const val NOMINATIM = "https://nominatim.openstreetmap.org"
        private const val SEARCH_LIMIT = 6
        private const val MAX_QUERY = 200
        private const val BIAS_DEG = 0.5
        private val NEAR_RINGS = listOf(0.03, 0.1, 0.5)          // about 3, 10 and 50 km: the closest of a kind, not the best known
        private const val GAP_MS = 1_100L
        private const val FULL = 360
        private const val BEARING_SLACK = 60
        private const val TIMEOUT_MS = 10_000
        private const val MAX_BODY = 4 * 1024 * 1024

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun coord(p: LatLon) = String.format(Locale.US, "%.6f,%.6f", p.lon, p.lat)

        /**
         * Nominatim's JSON: name (or the first part of the address) and the rest of the address as the second line. With [onlyTypes]
         * (a kind of place was asked for), only places of those OpenStreetMap types count: "atm" also matched two arts centres by their
         * names. A place with no name of its own is called by its kind ("Petrol pump") rather than by the street it is on.
         */
        fun parsePlaces(body: String, onlyTypes: Set<String>? = null): List<Destination> {
            val a = JSONArray(body)
            return (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val type = o.optString("type")
                if (onlyTypes != null && type !in onlyTypes) return@mapNotNull null
                val at = LatLon(o.optString("lat").toDoubleOrNull() ?: return@mapNotNull null, o.optString("lon").toDoubleOrNull() ?: return@mapNotNull null)
                if (!at.valid) return@mapNotNull null
                val full = o.optString("display_name").split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val own = o.optString("name").trim()
                val name = own.ifEmpty { PlaceQuery.label(type) ?: full.firstOrNull().orEmpty() }.ifEmpty { return@mapNotNull null }
                val detail = full.filter { it != name && it != own }.take(DETAIL_PARTS).joinToString(", ")
                Destination(name, detail, at)
            }
        }

        /** OSRM's JSON: the first route's line and its manoeuvres, each pinned to the point of the line where it happens. */
        fun parseRoute(body: String, to: Destination, vias: List<Destination> = emptyList()): Route? {
            val root = JSONObject(body)
            if (root.optString("code") != "Ok") return null
            val r = root.optJSONArray("routes")?.optJSONObject(0) ?: return null
            val points = Polyline.decode(r.optString("geometry"))
            if (points.size < 2) return null
            val steps = ArrayList<Step>()
            val legs = r.optJSONArray("legs") ?: JSONArray()
            val legEnds = ArrayList<Int>()                 // the step count at the end of each leg: its last step is that leg's arrival
            val lanes = ArrayList<LaneSpot>()
            for (l in 0 until legs.length()) {
                val ss = legs.optJSONObject(l)?.optJSONArray("steps") ?: JSONArray()
                for (i in 0 until ss.length()) {
                    val st = ss.optJSONObject(i) ?: continue
                    step(st, points, steps.lastOrNull()?.pointIndex ?: 0)?.let { steps += it }
                    lanes += lanesOf(st, points, steps, MAX_SPOTS - lanes.size)
                }
                legEnds += steps.size
            }
            return Route(points, steps, r.optDouble("distance", 0.0), r.optDouble("duration", 0.0), to, stopsOf(vias, legEnds, steps), lanes)
        }

        /**
         * A manoeuvre of OSRM's, pinned to the line; null for one off the earth, and for a road that only changes its name ("new name"
         * straight on): no turn, and it would hide the real next one (night review M19). A flyover, an underpass, a tunnel or a bridge
         * is kept, said as one to take ("Take the Domlur Flyover").
         */
        private fun step(st: JSONObject, points: List<LatLon>, from: Int): Step? {
            val m = st.optJSONObject("maneuver") ?: return null
            val loc = m.optJSONArray("location") ?: return null
            val at = LatLon(loc.optDouble(1), loc.optDouble(0))
            val type = m.optString("type")
            val mod = m.optString("modifier").ifEmpty { null }
            val road = st.optString("name").ifEmpty { st.optString("ref") }
            val nameOnly = type == "new name" && (mod == null || mod == "straight") && !Manoeuvres.structure(road)
            if (!at.valid || nameOnly) return null
            val exit = m.optInt("exit", 0).takeIf { it > 0 }
            return Step(nearestIndex(points, at, from), Manoeuvres.turnOf(type, mod), Manoeuvres.instruction(type, mod, road, exit), exit, road.trim())
        }

        /**
         * The junctions of step [st] where OSRM sends lanes, pinned to the line from the step's own point on (item 18). Only so much is
         * looked at (monkey finding 30: a hostile 4 MB answer of junctions beside the line took 20 s): the first [MAX_JUNCTIONS] of a
         * step, each searched for within [PIN_WINDOW] points ahead and kept only when on the line, [room] at most. The route itself is
         * not touched by any of this.
         */
        private fun lanesOf(st: JSONObject, points: List<LatLon>, steps: List<Step>, room: Int): List<LaneSpot> {
            val xs = st.optJSONArray("intersections") ?: return emptyList()
            var at = steps.lastOrNull()?.pointIndex ?: 0       // this step's own point, or the one before it when it was left out
            return (0 until minOf(xs.length(), MAX_JUNCTIONS)).asSequence()
                .mapNotNull { xs.optJSONObject(it) }
                .mapNotNull { x -> spot(x, points, at)?.also { at = it.pointIndex } }      // in order along the line
                .take(room.coerceAtLeast(0)).toList()
        }

        /** One junction's lanes, where it is on the line; null without lanes, or beside the line (not a junction it passes). */
        private fun spot(x: JSONObject, points: List<LatLon>, from: Int): LaneSpot? {
            val ls = x.optJSONArray("lanes")?.takeIf { it.length() > 0 } ?: return null
            val loc = x.optJSONArray("location") ?: return null
            // its point on the line within PIN_WINDOW points from [from], within ON_LINE_M; none: beside the line
            fun onLine(at: LatLon): Int? {
                val best = (from until minOf(points.size, from + PIN_WINDOW)).minByOrNull { MapMath.distanceM(points[it], at) } ?: return null
                return best.takeIf { MapMath.distanceM(points[it], at) <= ON_LINE_M }
            }
            val index = LatLon(loc.optDouble(1), loc.optDouble(0)).takeIf { it.valid }?.let(::onLine) ?: return null
            return LaneSpot(index, (0 until ls.length()).mapNotNull { j -> ls.optJSONObject(j) }.map { l ->
                val arrows = l.optJSONArray("indications")
                RoadLane((0 until (arrows?.length() ?: 0)).map { arrows!!.optString(it) }, l.optBoolean("valid"))
            })
        }

        /** The index of the route point at a manoeuvre: searched forward from the last one, since manoeuvres come in order. */
        private fun nearestIndex(points: List<LatLon>, at: LatLon, from: Int): Int {
            var best = from
            var bestD = Double.MAX_VALUE
            var i = from
            while (i < points.size && bestD >= EXACT_M) {
                val d = MapMath.distanceM(points[i], at)
                if (d < bestD) { bestD = d; best = i }
                i++
            }
            return best
        }

        private const val DETAIL_PARTS = 3
        private const val EXACT_M = 1.0
        /** Junctions with lanes kept for a whole route; a real one has a few dozen junctions with any. */
        private const val MAX_SPOTS = 200
        /** Junctions looked at in one step; OSRM sends one per crossing road, rarely more than a hundred. */
        private const val MAX_JUNCTIONS = 300
        /** Points of the line searched ahead for a junction's place on it. */
        private const val PIN_WINDOW = 400
        /** A junction farther than this from the line is not one the route passes. */
        private const val ON_LINE_M = 30.0

        /** A plain GET with timeouts and the identifying User-Agent the OpenStreetMap services ask for. */
        fun httpGet(url: String): String? {
            val c = try {
                URL(url).openConnection() as HttpURLConnection
            } catch (_: IOException) {
                return null
            }
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.setRequestProperty("User-Agent", "Cockpit car launcher")
            c.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag())
            return try {
                val code = c.responseCode
                if (code != HttpURLConnection.HTTP_OK) throw ServerError(code)
                c.inputStream.use { s -> String(s.readNBytesCompat(MAX_BODY), Charsets.UTF_8) }
            } catch (e: ServerError) {
                throw e
            } catch (_: IOException) {
                null
            } finally {
                c.disconnect()
            }
        }

        private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(BUF)
            while (out.size() < max) {
                val n = read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        private const val BUF = 16 * 1024
    }
}

/**
 * OSRM's "new name" straight on (or with no side): the same road under another name. Kept when the new name is a flyover, an
 * underpass, a tunnel or a bridge, which the driver must take ("Take the Domlur Flyover").
 */
private fun nameOnly(st: JSONObject): Boolean {
    val m = st.optJSONObject("maneuver") ?: return false
    val straight = m.optString("modifier").let { it.isEmpty() || it == "straight" }
    return m.optString("type") == "new name" && straight && !Manoeuvres.structure(st.optString("name"))
}

/** A stop is where its leg arrives; a reply with fewer legs than stops pins none rather than the wrong ones. */
private fun stopsOf(vias: List<Destination>, legEnds: List<Int>, steps: List<Step>): List<Stop> =
    if (legEnds.size != vias.size + 1) emptyList()
    else vias.mapIndexedNotNull { i, v -> steps.getOrNull(legEnds[i] - 1)?.let { Stop(v, it.pointIndex) } }
