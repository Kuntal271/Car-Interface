package dev.kuntal.cockpit.source

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.ui.screens.MapCamera
import dev.kuntal.cockpit.ui.screens.MapScene
import dev.kuntal.cockpit.ui.screens.MapStatus
import dev.kuntal.cockpit.ui.screens.MapSurface
import dev.kuntal.cockpit.ui.screens.SketchMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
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
import kotlin.math.abs

/**
 * The split screen's map on the unit: MapLibre Native drawing OpenFreeMap's vector tiles (OpenStreetMap data, no key, no account),
 * dark at night and the colourful "liberty" style by day. MapLibre keeps what it has drawn in its own cache (raised here to
 * [CACHE_BYTES]), so roads driven before still show without signal; a first run with no signal at all reports [MapStatus.Offline] and
 * the screen lays the sketch map over it, while the style is asked for again every [RETRY_MS].
 *
 * The car is MapLibre's location puck fed with our own fixes (no second GPS client); the camera follows it heading-up while moving
 * and keeps its last heading when the car stops, as navigation apps do. Every map gesture works (drag, pinch, two-finger rotate and
 * tilt, double tap); a drag stops the following until Recentre.
 */
class MapLibreSurface(private val app: Context) : MapSurface {

    /**
     * False where the GPU map cannot run: the native library does not load (Robolectric on a desktop JVM, an unsupported CPU) or the
     * GPU lacks OpenGL ES 3.0, which MapLibre 11 and later need (an old head unit would draw black). The sketch is drawn instead.
     */
    private val native: Boolean by lazy {
        val gl = app.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        if (gl < GLES_3) return@lazy false
        try {
            System.loadLibrary("maplibre")
            MapLibre.getInstance(app)
            OfflineManager.getInstance(app).setMaximumAmbientCacheSize(CACHE_BYTES, null)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Loads the native map at app start, so the first visit to the screen does not stall on it. */
    fun warm() { native }

    /** The latest scene and camera, for the map's own callbacks, which outlive the composition that set them up. */
    private class Now(val scene: MapScene, val camera: MapCamera)

    @Composable
    override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) {
        if (!native) { SketchMap.Map(scene, camera, modifier); return }
        val ctx = LocalContext.current
        val density = LocalDensity.current.density
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var style by remember { mutableStateOf<Style?>(null) }
        val view = remember { mapView(ctx) }
        val current by rememberUpdatedState(Now(scene, camera))
        val first = remember { scene.fix }
        Lifecycle(view)
        DisposableEffect(view) {
            current.camera.status = MapStatus.Loading            // a new view has drawn nothing yet, whatever the last one did
            view.addOnDidFailLoadingMapListener { current.camera.status = MapStatus.Offline }
            view.getMapAsync { m -> map = setUp(m, first) { current } }
            onDispose { }
        }
        // Day or night: a new style. Nothing touches the old one once it is asked for (it is cleared at once and would throw).
        val url = if (scene.night) DARK else DAY
        LaunchedEffect(map, url) {
            val m = map ?: return@LaunchedEffect
            fun load() {
                style = null
                m.setStyle(Style.Builder().fromUri(url)) { s ->
                    addRouteLayers(s)
                    puck(m, s, current.scene, density)
                    style = s
                    current.camera.status = MapStatus.Ready
                }
            }
            camera.status = MapStatus.Loading
            load()
            // Offline: ask again now and then, but keep the sketch up (the status stays Offline) until a style really loads.
            while (true) {
                snapshotFlow { current.camera.status }.first { it == MapStatus.Offline }
                delay(RETRY_MS)
                load()
            }
        }
        // All drawing on the style in one place, after checking it is still the live one.
        LaunchedEffect(style, scene.route, scene.destination, scene.stops, scene.ink) {
            val s = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
            drawRoute(s, scene)
        }
        val m = map
        if (m != null && style != null) Follow(m, scene, camera)
        AndroidView({ view }, modifier)
    }

    /**
     * The view, with every gesture on. A finger on the map tells the views around it to keep their hands off until it lifts, so no
     * screen-level swipe or scroll steals a pan or a pinch.
     */
    @SuppressLint("ClickableViewAccessibility")   // only claims the touch for the map; the map's own gesture handling still runs
    private fun mapView(ctx: Context): MapView {
        val opts = MapLibreMapOptions.createFromAttributes(ctx).textureMode(true).logoEnabled(false).attributionEnabled(false)
            .compassEnabled(false).rotateGesturesEnabled(true).tiltGesturesEnabled(true)
        return MapView(ctx, opts).apply {
            setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }

    private fun setUp(m: MapLibreMap, first: GeoFix?, current: () -> Now): MapLibreMap {
        OfflineMaps.attach(app, m)                     // kept areas (backlog 17): the area on screen, and the downloads
        with(m.uiSettings) {
            isAttributionEnabled = false
            isLogoEnabled = false
            isCompassEnabled = false
            isScrollGesturesEnabled = true
            isZoomGesturesEnabled = true
            isRotateGesturesEnabled = true
            isTiltGesturesEnabled = true
            isDoubleTapGesturesEnabled = true
        }
        m.setMinZoomPreference(MapMath.MIN_ZOOM)
        m.setMaxZoomPreference(MapMath.MAX_ZOOM)
        // The driver's pinch or drag is the only zoom fed back to the buttons: the map's own animations would overwrite a tap.
        var gesture = false
        m.addOnCameraMoveStartedListener { why ->
            // a drag ends the whole-route view where the driver left the map, as it ends following
            if (why == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                gesture = true; current().camera.touches++; current().camera.whole = false
            }
        }
        m.addOnCameraIdleListener {
            val cam = current().camera
            val z = m.cameraPosition.zoom.coerceIn(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM)
            if (gesture && abs(z - cam.zoom) > ZOOM_EPS) cam.zoom = z
            gesture = false
        }
        // Open on the car when it is known (no flight across the country from the fallback city on every visit).
        val start = first?.at?.takeIf { it.valid }
        m.cameraPosition = CameraPosition.Builder().target(latLng(start ?: MapMath.FALLBACK.at))
            .zoom(if (start != null) current().camera.zoom else CITY_ZOOM).build()
        return m
    }

    /** MapView's own lifecycle calls, from the screen's: created with it, destroyed when it leaves. */
    @Composable
    private fun Lifecycle(view: MapView) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(view) {
            var started = false
            var resumed = false
            view.onCreate(null)
            val o = LifecycleEventObserver { _, e ->
                when (e) {
                    Lifecycle.Event.ON_START -> { view.onStart(); started = true }
                    Lifecycle.Event.ON_RESUME -> { view.onResume(); resumed = true }
                    Lifecycle.Event.ON_PAUSE -> { view.onPause(); resumed = false }
                    Lifecycle.Event.ON_STOP -> { view.onStop(); started = false }
                    else -> Unit
                }
            }
            lifecycle.addObserver(o)
            onDispose {
                lifecycle.removeObserver(o)
                if (resumed) view.onPause()
                if (started) view.onStop()
                view.onDestroy()
            }
        }
    }

    /** Feeds each fix to the puck, and keeps the camera on the car (heading-up while moving) until the driver drags the map. */
    @SuppressLint("MissingPermission")        // the puck is fed our own fixes; it never asks Android for a location itself
    @Composable
    private fun Follow(m: MapLibreMap, scene: MapScene, camera: MapCamera) {
        val lc = m.locationComponent
        if (!lc.isLocationComponentActivated) return
        val current by rememberUpdatedState(camera)
        DisposableEffect(lc) {
            val l = object : OnCameraTrackingChangedListener {
                override fun onCameraTrackingDismissed() { current.follow = false }
                override fun onCameraTrackingChanged(mode: Int) = Unit
            }
            lc.addOnCameraTrackingChangedListener(l)
            onDispose { lc.removeOnCameraTrackingChangedListener(l) }
        }
        val fix = scene.fix
        val heading = remember { floatArrayOf(0f) }               // the last heading the car drove with: kept while it stands
        LaunchedEffect(fix) {
            if (fix == null) return@LaunchedEffect
            if (fix.moving) heading[0] = fix.bearing ?: heading[0]
            lc.isLocationComponentEnabled = true
            lc.forceLocationUpdate(location(fix, heading[0]))
        }
        val has = fix != null
        val moving = fix?.moving == true
        LaunchedEffect(camera.follow, moving, has) {
            if (!has) return@LaunchedEffect
            lc.cameraMode = when {
                !camera.follow -> CameraMode.NONE
                moving -> CameraMode.TRACKING_GPS
                else -> CameraMode.TRACKING
            }
        }
        ZoomAndTilt(m, scene.tilt, camera, has)
        // the whole route, and the car, in view at once ("show me the whole route"): flat, north up, with room for the cards
        LaunchedEffect(camera.whole) {
            val pts = scene.route + listOfNotNull(scene.fix?.at, scene.destination)
            if (!camera.whole || pts.size < 2) return@LaunchedEffect
            val b = LatLngBounds.Builder().apply { pts.forEach { include(LatLng(it.lat, it.lon)) } }.build()
            lc.cameraMode = CameraMode.NONE
            val fit = CameraUpdateFactory.newLatLngBounds(b, 0.0, 0.0, WHOLE_PAD, WHOLE_PAD, WHOLE_PAD, WHOLE_PAD)
            runCatching { m.animateCamera(fit, ZOOM_MS.toInt()) }
        }
    }

    /** The buttons' zoom, and the navigating lean: through the puck while it is followed, on the camera itself otherwise. */
    @Composable
    private fun ZoomAndTilt(m: MapLibreMap, tilt: Boolean, camera: MapCamera, has: Boolean) {
        val lc = m.locationComponent
        val tracking = camera.follow && has
        LaunchedEffect(camera.zoom, tracking) {
            if (tracking) lc.zoomWhileTracking(camera.zoom, ZOOM_MS)
            else if (abs(m.cameraPosition.zoom - camera.zoom) > ZOOM_EPS) m.animateCamera(CameraUpdateFactory.zoomTo(camera.zoom), ZOOM_MS.toInt())
        }
        LaunchedEffect(tilt, tracking) {
            if (tracking) lc.tiltWhileTracking(if (tilt) NAV_TILT else 0.0, ZOOM_MS)
            else if (!tilt) m.animateCamera(CameraUpdateFactory.tiltTo(0.0), ZOOM_MS.toInt())     // a drive ended while panned
        }
    }

    /** The car: the navigation arrow always (the compass would show the phone's heading, not the car's), in the palette's colour. */
    private fun puck(m: MapLibreMap, s: Style, scene: MapScene, density: Float) {
        val lc = m.locationComponent
        // our own drawn car on this style (night review M1, M4): every location layer shows it, or nothing; never a stale stock marker
        s.addImage(CarMarker.IMAGE, CarMarker.bitmap(scene.ink.car.toArgb(), scene.ink.carEdge.toArgb(), density))
        s.addImage(CarMarker.NONE, CarMarker.none())
        val opts = LocationComponentOptions.builder(app)
            .gpsName(CarMarker.IMAGE).foregroundName(CarMarker.IMAGE).foregroundStaleName(CarMarker.IMAGE)
            .backgroundName(CarMarker.NONE).backgroundStaleName(CarMarker.NONE).bearingName(CarMarker.NONE)
            .enableStaleState(false)
            .accuracyAlpha(0f)
            .pulseEnabled(false)
            .elevation(0f)
            .trackingGesturesManagement(true)
            .padding(intArrayOf(0, (PUCK_DROP * density).toInt(), 0, 0))
            .build()
        if (lc.isLocationComponentActivated) { lc.applyStyle(opts); return }        // a new day/night style: the car takes its colours
        lc.activateLocationComponent(LocationComponentActivationOptions.Builder(app, s).useDefaultLocationEngine(false).locationComponentOptions(opts).build())
        lc.renderMode = RenderMode.GPS
        lc.setMaxAnimationFps(PUCK_FPS)
    }

    /** The route line (with a darker edge so it reads over any road colour) under the labels, and the destination dot. */
    private fun addRouteLayers(s: Style) {
        s.addSource(GeoJsonSource(ROUTE))
        s.addSource(GeoJsonSource(DEST))
        val below = s.layers.firstOrNull { it is SymbolLayer }?.id
        // wider as the map zooms in (night review M5): a thread at city zoom, a road's width at a junction
        fun line(id: String, extra: Float) = LineLayer(id, ROUTE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineWidth(
                Expression.interpolate(
                    Expression.linear(), Expression.zoom(),
                    Expression.stop(Z_CITY, LINE_CITY + extra), Expression.stop(Z_STREET, LINE_STREET + extra), Expression.stop(Z_NEAR, LINE_NEAR + extra),
                ),
            ),
        )
        val casing = line(ROUTE_EDGE, EDGE_EXTRA)
        val line = line(ROUTE_LINE, 0f)
        val dot = CircleLayer(DEST_DOT, DEST).withProperties(PropertyFactory.circleRadius(DOT_R), PropertyFactory.circleStrokeWidth(DOT_EDGE))
        if (below != null) { s.addLayerBelow(casing, below); s.addLayerBelow(line, below) } else { s.addLayer(casing); s.addLayer(line) }
        s.addLayer(dot)
    }

    private fun drawRoute(s: Style, scene: MapScene) {
        // the car takes a new look's colours too, not only a new style's (the image replaces the one of that name)
        s.addImage(CarMarker.IMAGE, CarMarker.bitmap(scene.ink.car.toArgb(), scene.ink.carEdge.toArgb(), app.resources.displayMetrics.density))
        s.getLayer(ROUTE_EDGE)?.setProperties(PropertyFactory.lineColor(scene.ink.casing.toArgb()))
        s.getLayer(ROUTE_LINE)?.setProperties(PropertyFactory.lineColor(scene.ink.route.toArgb()))
        val isStop = Expression.has(STOP)
        s.getLayer(DEST_DOT)?.setProperties(
            PropertyFactory.circleColor(Expression.switchCase(isStop, Expression.color(scene.ink.route.toArgb()), Expression.color(scene.ink.car.toArgb()))),
            PropertyFactory.circleRadius(Expression.switchCase(isStop, Expression.literal(STOP_R), Expression.literal(DOT_R))),
            PropertyFactory.circleStrokeColor(scene.ink.casing.toArgb()),
        )
        val pts = scene.route.filter { it.valid }
        val line = if (pts.size >= 2) Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it.lon, it.lat) })) else null
        (s.getSource(ROUTE) as? GeoJsonSource)?.let { src -> if (line != null) src.setGeoJson(line) else src.setGeoJson(EMPTY) }
        // The destination and the stops on the way in one source: a stop is smaller and in the route's colour ([STOP] set).
        val dots = listOfNotNull(scene.destination?.takeIf { it.valid }?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }) +
            scene.stops.filter { it.valid }.map { v -> Feature.fromGeometry(Point.fromLngLat(v.lon, v.lat)).also { it.addBooleanProperty(STOP, true) } }
        (s.getSource(DEST) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(dots))
    }

    private companion object {
        const val DARK = "https://tiles.openfreemap.org/styles/dark"
        const val DAY = "https://tiles.openfreemap.org/styles/liberty"
        const val GLES_3 = 0x30000
        const val CACHE_BYTES = 256L * 1024 * 1024
        const val RETRY_MS = 15_000L
        const val CITY_ZOOM = 11.0
        const val ZOOM_MS = 300L
        const val WHOLE_PAD = 96                         // px around the whole route: clear of the turn card and the bottom row
        const val ZOOM_EPS = 0.05
        const val NAV_TILT = 45.0
        const val PUCK_DROP = 220f                    // dp of top padding: the car sits low, so more of the road ahead shows
        const val PUCK_FPS = 30
        const val ROUTE = "cockpit-route"
        const val DEST = "cockpit-dest"
        const val ROUTE_EDGE = "cockpit-route-edge"
        const val ROUTE_LINE = "cockpit-route-line"
        const val DEST_DOT = "cockpit-dest-dot"
        const val Z_CITY = 12f
        const val Z_STREET = 16f
        const val Z_NEAR = 19f
        const val LINE_CITY = 6f
        const val LINE_STREET = 13f
        const val LINE_NEAR = 22f
        const val EDGE_EXTRA = 5f
        const val DOT_R = 9f
        const val STOP_R = 7f
        const val STOP = "stop"
        const val DOT_EDGE = 3f
        val EMPTY: FeatureCollection = FeatureCollection.fromFeatures(emptyList())

        fun latLng(p: LatLon) = LatLng(p.lat, p.lon)

        /** A fix as Android's Location for the puck; a car standing still keeps the heading it last drove with. */
        fun location(f: GeoFix, heading: Float) = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = f.lat
            longitude = f.lon
            bearing = if (f.moving) f.bearing ?: heading else heading
            f.speedMps?.takeIf { it.isFinite() && it >= 0f }?.let { speed = it }
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }
}
