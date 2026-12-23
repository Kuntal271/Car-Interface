package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.Polyline
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.lanesAhead
import dev.kuntal.cockpit.perf.FrameStats
import dev.kuntal.cockpit.perf.Smoothness
import dev.kuntal.cockpit.source.OpenRoute
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Settings files with a schema missing, damaged or from the future; a hostile router; absurd frame timings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class HostileFilesTest {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val phone = Settings(hearing = Hearing.Phone).toMap()

    /** "A damaged value is the phone's own: a broken file sends no audio away" (Settings.hearingOf), and the driver had chosen Phone. */
    @Test fun aPhoneChoiceSurvivesADamagedSchema() {
        val now = Settings.SCHEMA.toString()
        for (bad in listOf("", "x", "4.0", "99999999999", "NaN", "$now ", "9", "٤")) {
            assertEquals("schema \"$bad\"", Hearing.Phone, Settings.fromMap(phone + ("schema" to bad)).hearing)
        }
    }

    @Test fun theOneTimeMoveHappensOnceAndACopyDoesNotUndoAChoice() {
        val old = phone + ("schema" to "3")
        assertEquals("the move", Hearing.Best, Settings.fromMap(old).hearing)
        val chosen = Settings.fromMap(old).copy(hearing = Hearing.Phone)
        assertEquals("chosen after it", Hearing.Phone, Settings.fromMap(chosen.toMap()).hearing)
        for (s in listOf("1", "2", "3", "", "x")) assertEquals("an old copy ($s)", Hearing.Phone, CopyMerge.settings(chosen, Settings().toMap() + ("schema" to s)).hearing)
    }

    private val line = List(400) { LatLon(12.9 + it * 0.0005, 77.6) }
    private fun body(change: (JSONObject, Random) -> Unit, r: Random): String {
        fun loc(i: Int) = JSONArray(listOf(line[i].lon, line[i].lat))
        val steps = JSONArray((0 until 8).map { s ->
            JSONObject().put("name", "Road $s").put("maneuver", JSONObject().put("type", if (s == 7) "arrive" else "turn").put("modifier", "left").put("location", loc(s * 50)))
                .put("intersections", JSONArray((0 until 4).map { k ->
                    JSONObject().put("location", loc(s * 50 + k * 10)).also { change(it, r) }
                }))
        })
        val geometry = Polyline::class.java.methods.firstOrNull { it.name == "encode" }?.invoke(Polyline, line) as? String ?: encode(line)
        return JSONObject().put("code", "Ok").put("routes", JSONArray(listOf(JSONObject().put("geometry", geometry).put("distance", 22_000).put("duration", 1_800)
            .put("legs", JSONArray(listOf(JSONObject().put("steps", steps))))))).toString()
    }

    /** Google's polyline at six decimals. */
    private fun encode(ps: List<LatLon>): String {
        val out = StringBuilder(); var a = 0L; var b = 0L
        fun put(v: Long) { var x = if (v < 0) (v shl 1).inv() else v shl 1; while (x >= 0x20) { out.append(((0x20L or (x and 0x1f)) + 63).toInt().toChar()); x = x shr 5 }; out.append((x + 63).toInt().toChar()) }
        ps.forEach { p -> val la = Math.round(p.lat * 1e6); val lo = Math.round(p.lon * 1e6); put(la - a); put(lo - b); a = la; b = lo }
        return out.toString()
    }

    @Test fun hostileLanesNeverBreakTheRouteAndAtMostSixAreShown() {
        val to = Destination("To", "", line.last())
        val odd = listOf<Any>(JSONObject.NULL, "lanes", 7, -1.5, true, JSONArray(), JSONObject(), "x".repeat(10_000), JSONArray(List(300) { "straight" }))
        var shown = 0
        repeat(300) { i ->
            val r = Random(seed * 1_000 + i)
            val b = body({ x, rnd ->
                if (rnd.nextInt(6) == 0) x.put("location", odd.random(rnd))
                x.put("lanes", when (rnd.nextInt(4)) {
                    0 -> odd.random(rnd)
                    else -> JSONArray((0 until listOf(1, 3, 6, 7, 400).random(rnd)).map {
                        if (rnd.nextInt(5) == 0) odd.random(rnd) else JSONObject().put("valid", if (rnd.nextInt(4) == 0) odd.random(rnd) else rnd.nextBoolean())
                            .put("indications", if (rnd.nextInt(3) == 0) odd.random(rnd) else JSONArray(listOf("left", "merge to moon", "none")))
                    })
                })
            }, r)
            val route = OpenRoute.parseRoute(b, to)
            assertTrue("seed ${seed * 1_000 + i}: the route itself is fine and must come through", route != null && route.steps.size == 8)
            for (at in 0 until 390 step 13) {
                val p = RouteProgress.of(route!!, line[at]) ?: continue
                route.lanesAhead(p)?.let { shown++; assertTrue("${it.lanes.size} lanes", it.lanes.size in 1..6 && it.lanes.any { l -> !l.take }) }
            }
        }
        assertTrue("lanes were looked at ($shown)", shown > 50)
    }

    /** The largest answer taken is 4 MB: junctions beside the line must not keep the route waiting for a minute. */
    @Test fun aFourMegabyteAnswerFullOfLanesIsReadInTime() {
        val long = List(60_000) { LatLon(10.0 + it * 0.0001, 77.6) }
        val xs = StringBuilder()
        repeat(30_000) { if (it > 0) xs.append(','); xs.append("{\"location\":[77.9,12.0],\"lanes\":[{\"valid\":false}]}") }
        val b = "{\"code\":\"Ok\",\"routes\":[{\"geometry\":${JSONObject.quote(encode(long))},\"distance\":1,\"duration\":1,\"legs\":[{\"steps\":[" +
            "{\"name\":\"a\",\"maneuver\":{\"type\":\"depart\",\"location\":[77.6,10.0]},\"intersections\":[$xs]}]}]}]}"
        assertTrue("under the limit: ${b.length}", b.length < 4 * 1024 * 1024)
        val done = java.util.concurrent.CompletableFuture.supplyAsync { val t = System.nanoTime(); OpenRoute.parseRoute(b, Destination("To", "", long.last())); (System.nanoTime() - t) / 1_000_000 }
        val ms = runCatching { done.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()
        assertTrue("reading it took ${ms ?: "more than 20,000"} ms here", ms != null && ms < 5_000)
    }

    private fun report(vararg ms: Pair<Double, Int>): Smoothness.Report {
        val s = FrameStats(6_000)
        ms.forEach { (v, n) -> repeat(n) { s.record(v) } }
        return Smoothness.Report.of(listOf(Smoothness.Window(s.histogram(Smoothness.BIN_MS, Smoothness.BINS), "Home", false)), true, 60f)
    }

    @Test fun noFramesOneFrameAndASixtyHertzScreenSayWhatTheyAre() {
        assertTrue(report().headline().startsWith("No frames"))
        assertTrue(report(4.0 to 1).headline().startsWith("Too few") && report(4.0 to 1).detail() == null)
        assertTrue(report(4.0 to 299).headline().startsWith("Too few"))
        assertTrue(report(4.0 to 300).headline().startsWith("Smooth: 100"))
        assertTrue(report(4.0 to 989, 9.0 to 11).headline().startsWith("Uneven"))
    }

    /** "Never better than measured" (Smoothness.pct): frames of 400 ms are not "50.0 ms". */
    @Test fun frozenFramesAreNotReportedAsFiftyMilliseconds() {
        val d = report(400.0 to 600).detail().orEmpty()
        assertFalse("every frame took 400 ms, About says: $d", Regex("median 50\\.0 ms, 99th percentile 50\\.0 ms").containsMatchIn(d) && "over" !in d && "more" !in d)
    }

    /** A timing that is no timing (negative, not a number) is not a fast frame. */
    @Test fun impossibleTimingsAreNotCountedAsSmooth() {
        for (bad in listOf(-1.0, Double.NaN, -1e12)) assertFalse("600 frames of $bad ms: ${report(bad to 600).headline()}", report(bad to 600).headline().startsWith("Smooth"))
    }
}
