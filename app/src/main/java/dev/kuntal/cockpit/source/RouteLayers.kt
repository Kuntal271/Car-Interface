package dev.kuntal.cockpit.source

import androidx.compose.ui.graphics.toArgb
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.ui.screens.MapInk
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * The route on a MapLibre style: its line, the destination and the stops. The line is in two sources ([near] and [far] of the road
 * ahead), drawn alike and meeting in one point, so what changes at every GPS fix is small.
 */
internal object RouteLayers {
    /** The route line (with a darker edge so it reads over any road colour) under the labels, and the destination dot. */
    fun add(s: Style) {
        listOf(FAR, NEAR, DEST).forEach { s.addSource(GeoJsonSource(it)) }
        val below = s.layers.firstOrNull { it is SymbolLayer }?.id
        // both edges first: neither may lie over the other piece's line where they meet
        val lines = listOf(line(FAR_EDGE, FAR, EDGE_EXTRA), line(NEAR_EDGE, NEAR, EDGE_EXTRA), line(FAR_LINE, FAR, 0f), line(NEAR_LINE, NEAR, 0f))
        lines.forEach { if (below != null) s.addLayerBelow(it, below) else s.addLayer(it) }
        s.addLayer(CircleLayer(DEST_DOT, DEST).withProperties(PropertyFactory.circleRadius(DOT_R), PropertyFactory.circleStrokeWidth(DOT_EDGE)))
    }

    /** Wider as the map zooms in (night review M5): a thread at city zoom, a road's width at a junction. */
    private fun line(id: String, source: String, extra: Float) = LineLayer(id, source).withProperties(
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        PropertyFactory.lineWidth(
            Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(Z_CITY, LINE_CITY + extra), Expression.stop(Z_STREET, LINE_STREET + extra), Expression.stop(Z_NEAR, LINE_NEAR + extra),
            ),
        ),
    )

    /** The look's colours, the car's too: a new look comes without a new style (the image replaces the one of that name). */
    fun ink(s: Style, ink: MapInk, density: Float) {
        s.addImage(CarMarker.IMAGE, CarMarker.bitmap(ink.car.toArgb(), ink.carEdge.toArgb(), density))
        for (id in listOf(FAR_EDGE, NEAR_EDGE)) s.getLayer(id)?.setProperties(PropertyFactory.lineColor(ink.casing.toArgb()))
        for (id in listOf(FAR_LINE, NEAR_LINE)) s.getLayer(id)?.setProperties(PropertyFactory.lineColor(ink.route.toArgb()))
        val isStop = Expression.has(STOP)
        s.getLayer(DEST_DOT)?.setProperties(
            PropertyFactory.circleColor(Expression.switchCase(isStop, Expression.color(ink.route.toArgb()), Expression.color(ink.car.toArgb()))),
            PropertyFactory.circleRadius(Expression.switchCase(isStop, Expression.literal(STOP_R), Expression.literal(DOT_R))),
            PropertyFactory.circleStrokeColor(ink.casing.toArgb()),
        )
    }

    fun near(s: Style, line: List<LatLon>) = draw(s, NEAR, line)
    fun far(s: Style, line: List<LatLon>) = draw(s, FAR, line)

    private fun draw(s: Style, source: String, line: List<LatLon>) {
        val src = s.getSource(source) as? GeoJsonSource ?: return
        val pts = line.filter { it.valid }
        if (pts.size >= 2) src.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it.lon, it.lat) }))) else src.setGeoJson(EMPTY)
    }

    /** The destination and the stops on the way in one source: a stop is smaller and in the route's colour ([STOP] set). */
    fun dots(s: Style, destination: LatLon?, stops: List<LatLon>) {
        val dots = listOfNotNull(destination?.takeIf { it.valid }?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }) +
            stops.filter { it.valid }.map { v -> Feature.fromGeometry(Point.fromLngLat(v.lon, v.lat)).also { it.addBooleanProperty(STOP, true) } }
        (s.getSource(DEST) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(dots))
    }

    private const val FAR = "cockpit-route"
    private const val NEAR = "cockpit-route-near"
    private const val DEST = "cockpit-dest"
    private const val FAR_EDGE = "cockpit-route-edge"
    private const val NEAR_EDGE = "cockpit-route-near-edge"
    private const val FAR_LINE = "cockpit-route-line"
    private const val NEAR_LINE = "cockpit-route-near-line"
    private const val DEST_DOT = "cockpit-dest-dot"
    private const val Z_CITY = 12f
    private const val Z_STREET = 16f
    private const val Z_NEAR = 19f
    private const val LINE_CITY = 6f
    private const val LINE_STREET = 13f
    private const val LINE_NEAR = 22f
    private const val EDGE_EXTRA = 5f
    private const val DOT_R = 9f
    private const val STOP_R = 7f
    private const val STOP = "stop"
    private const val DOT_EDGE = 3f
    private val EMPTY: FeatureCollection = FeatureCollection.fromFeatures(emptyList())
}
