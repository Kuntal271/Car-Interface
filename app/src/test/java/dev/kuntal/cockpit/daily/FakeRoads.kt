package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.Destination

/**
 * The router and the place search as the drive tests need them: a straight road between the points asked for, one leg per stop as OSRM
 * answers, and [places] for every search. [online] false: no answer at all. [meanwhile] runs once while a route is on its way.
 */
class FakeRoads(private val places: List<Destination>) {
    var online = true
    var meanwhile: () -> Unit = {}
    val asked = mutableListOf<String>()

    fun get(url: String): String? {
        asked += url
        if (!online) return null
        if ("nominatim" in url) return places.joinToString(",", "[", "]") {
            """{"lat":"${it.at.lat}","lon":"${it.at.lon}","category":"amenity","type":"fuel","name":"${it.name}","display_name":"${it.name}, ${it.detail}"}"""
        }
        meanwhile.also { meanwhile = {} }()
        return route(url.substringAfter("/driving/").substringBefore('?').split(';').map { p -> p.split(',').let { it[1].toDouble() to it[0].toDouble() } })
    }

    private fun route(via: List<Pair<Double, Double>>): String {
        val line = via.zipWithNext().flatMap { (a, b) ->
            (0 until PARTS).map { i -> a.first + (b.first - a.first) * i / PARTS to a.second + (b.second - a.second) * i / PARTS }
        } + via.last()
        fun step(type: String, name: String, at: Pair<Double, Double>) =
            """{"name":"$name","maneuver":{"type":"$type","location":[${at.second},${at.first}]}}"""
        val legs = via.zipWithNext().joinToString(",") { (a, b) -> """{"steps":[${step("depart", "MG Road", a)},${step("arrive", "", b)}]}""" }
        return """{"code":"Ok","routes":[{"geometry":"${polyline6(line)}","distance":3000,"duration":${420 + 120 * (via.size - 2)},"legs":[$legs]}]}"""
    }

    private fun polyline6(points: List<Pair<Double, Double>>): String {
        val out = StringBuilder()
        fun put(delta: Long) {
            var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
            while (v >= 0x20) { out.append(((v and 0x1f) or 0x20).plus(63).toInt().toChar()); v = v shr 5 }
            out.append((v + 63).toInt().toChar())
        }
        var lat = 0L
        var lon = 0L
        for ((a, b) in points) {
            val y = Math.round(a * 1e6)
            val x = Math.round(b * 1e6)
            put(y - lat); put(x - lon); lat = y; lon = x
        }
        return out.toString().replace("\\", "\\\\")
    }

    private companion object { const val PARTS = 20 }
}
