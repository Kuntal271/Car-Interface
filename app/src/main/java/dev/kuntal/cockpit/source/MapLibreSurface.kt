package dev.kuntal.cockpit.source

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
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
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

/**
 * The split screen's map on the unit: MapLibre Native drawing OpenFreeMap's vector tiles (OpenStreetMap data, no key, no account),
 * dark at night and the colourful "liberty" style by day. MapLibre keeps what it has drawn in its own cache (raised here to
 * [CACHE_BYTES]), so roads driven before still show without signal; a first run with no signal at all reports [MapStatus.Offline] and
 * the screen lays the sketch map over it, while the style is asked for again every [RETRY_MS].
 *
 * The car is MapLibre's location puck fed with our own fixes (no second GPS client); the camera follows it heading-up while moving
 * and keeps its last heading when the car stops, as navigation apps do.
 */
class MapLibreSurface(private val app: Context) : MapSurface {

    /** False where the native library cannot load (Robolectric on a desktop JVM, an unsupported CPU): the sketch is drawn instead. */
    private val native: Boolean by lazy {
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

    @Composable
    override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) {
        if (!native) { SketchMap.Map(scene, camera, modifier); return }
        val ctx = LocalContext.current
        val density = LocalDensity.current.density
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var style by remember { mutableStateOf<Style?>(null) }
        var styleUrl by remember { mutableStateOf<String?>(null) }
        val view = remember {
            MapView(ctx, MapLibreMapOptions.createFromAttributes(ctx).textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(false))
                .apply { onCreate(null) }
        }
        val current by rememberUpdatedState(camera)
        Lifecycle(view)
        DisposableEffect(view) {
            view.addOnDidFailLoadingMapListener { current.status = MapStatus.Offline }
            view.getMapAsync { m ->
                m.uiSettings.isAttributionEnabled = false
                m.uiSettings.isLogoEnabled = false
                m.uiSettings.isCompassEnabled = false
                m.setMinZoomPreference(MapMath.MIN_ZOOM)
                m.setMaxZoomPreference(MapMath.MAX_ZOOM)
                m.addOnCameraIdleListener { current.zoom = m.cameraPosition.zoom.coerceIn(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM) }
                m.cameraPosition = CameraPosition.Builder().target(latLng(MapMath.FALLBACK.at)).zoom(CITY_ZOOM).build()
                map = m
            }
            onDispose { }
        }
        // Day or night: a new style (and the route layers on it); the camera and the puck stay as they are.
        val url = if (scene.night) DARK else DAY
        LaunchedEffect(map, url, camera.status == MapStatus.Offline) {
            val m = map ?: return@LaunchedEffect
            if (styleUrl == url && camera.status != MapStatus.Offline) return@LaunchedEffect
            if (camera.status == MapStatus.Offline) delay(RETRY_MS)
            camera.status = MapStatus.Loading
            styleUrl = url
            m.setStyle(Style.Builder().fromUri(url)) { s ->
                addRouteLayers(s, scene)
                activatePuck(m, s, scene, density)
                style = s
                current.status = MapStatus.Ready
            }
        }
        val s = style
        if (s != null && s.isFullyLoaded) {
            LaunchedEffect(s, scene.route, scene.destination) { drawRoute(s, scene.route, scene.destination) }
            LaunchedEffect(s, scene.ink) { inkRoute(s, scene) }
        }
        val m = map
        if (m != null && style != null) Follow(m, scene, camera)
        AndroidView({ view }, modifier)
    }

    /** MapView's own lifecycle calls, from the screen's. */
    @Composable
    private fun Lifecycle(view: MapView) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle, view) {
            var started = false
            var resumed = false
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
        LaunchedEffect(fix) {
            if (fix == null) return@LaunchedEffect
            lc.isLocationComponentEnabled = true
            lc.forceLocationUpdate(location(fix))
        }
        val moving = fix?.moving == true
        LaunchedEffect(camera.follow, moving, fix != null) {
            if (fix == null) return@LaunchedEffect
            lc.renderMode = if (moving) RenderMode.GPS else RenderMode.COMPASS
            lc.cameraMode = when {
                !camera.follow -> CameraMode.NONE
                moving -> CameraMode.TRACKING_GPS
                else -> CameraMode.TRACKING
            }
        }
        LaunchedEffect(camera.zoom, camera.follow) {
            if (camera.follow && fix != null) lc.zoomWhileTracking(camera.zoom, ZOOM_MS)
            else if (kotlin.math.abs(m.cameraPosition.zoom - camera.zoom) > ZOOM_EPS) m.animateCamera(CameraUpdateFactory.zoomTo(camera.zoom), ZOOM_MS.toInt())
        }
        LaunchedEffect(scene.tilt, camera.follow) {
            if (camera.follow && fix != null) lc.tiltWhileTracking(if (scene.tilt) NAV_TILT else 0.0, ZOOM_MS)
        }
    }

    private fun activatePuck(m: MapLibreMap, s: Style, scene: MapScene, density: Float) {
        val lc = m.locationComponent
        if (lc.isLocationComponentActivated) return
        val opts = LocationComponentOptions.builder(app)
            .foregroundTintColor(scene.ink.car.toArgb())
            .bearingTintColor(scene.ink.car.toArgb())
            .accuracyAlpha(0f)
            .pulseEnabled(false)
            .elevation(0f)
            .trackingGesturesManagement(true)
            .padding(intArrayOf(0, (PUCK_DROP * density).toInt(), 0, 0))
            .build()
        lc.activateLocationComponent(LocationComponentActivationOptions.Builder(app, s).useDefaultLocationEngine(false).locationComponentOptions(opts).build())
        lc.setMaxAnimationFps(PUCK_FPS)
    }

    /** The route line (with a darker edge so it reads over any road colour) under the labels, and the destination dot. */
    private fun addRouteLayers(s: Style, scene: MapScene) {
        s.addSource(GeoJsonSource(ROUTE))
        s.addSource(GeoJsonSource(DEST))
        val below = s.layers.firstOrNull { it is SymbolLayer }?.id
        val casing = LineLayer(ROUTE_EDGE, ROUTE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND), PropertyFactory.lineWidth(EDGE_W),
        )
        val line = LineLayer(ROUTE_LINE, ROUTE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND), PropertyFactory.lineWidth(LINE_W),
        )
        val dot = CircleLayer(DEST_DOT, DEST).withProperties(PropertyFactory.circleRadius(DOT_R), PropertyFactory.circleStrokeWidth(DOT_EDGE))
        if (below != null) { s.addLayerBelow(casing, below); s.addLayerBelow(line, below) } else { s.addLayer(casing); s.addLayer(line) }
        s.addLayer(dot)
        inkRoute(s, scene)
    }

    private fun inkRoute(s: Style, scene: MapScene) {
        s.getLayer(ROUTE_EDGE)?.setProperties(PropertyFactory.lineColor(scene.ink.casing.toArgb()))
        s.getLayer(ROUTE_LINE)?.setProperties(PropertyFactory.lineColor(scene.ink.route.toArgb()))
        s.getLayer(DEST_DOT)?.setProperties(
            PropertyFactory.circleColor(scene.ink.route.toArgb()), PropertyFactory.circleStrokeColor(scene.ink.casing.toArgb()),
        )
    }

    private fun drawRoute(s: Style, route: List<LatLon>, dest: LatLon?) {
        (s.getSource(ROUTE) as? GeoJsonSource)?.setGeoJson(if (route.size >= 2) lineJson(route) else EMPTY)
        (s.getSource(DEST) as? GeoJsonSource)?.setGeoJson(dest?.let { pointJson(it) } ?: EMPTY)
    }

    private companion object {
        const val DARK = "https://tiles.openfreemap.org/styles/dark"
        const val DAY = "https://tiles.openfreemap.org/styles/liberty"
        const val CACHE_BYTES = 256L * 1024 * 1024
        const val RETRY_MS = 15_000L
        const val CITY_ZOOM = 11.0
        const val ZOOM_MS = 300L
        const val ZOOM_EPS = 0.05
        const val NAV_TILT = 45.0
        const val PUCK_DROP = 220f                    // dp of top padding: the car sits low, so more of the road ahead shows
        const val PUCK_FPS = 30
        const val ROUTE = "cockpit-route"
        const val DEST = "cockpit-dest"
        const val ROUTE_EDGE = "cockpit-route-edge"
        const val ROUTE_LINE = "cockpit-route-line"
        const val DEST_DOT = "cockpit-dest-dot"
        const val LINE_W = 7f
        const val EDGE_W = 11f
        const val DOT_R = 9f
        const val DOT_EDGE = 3f
        const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

        fun latLng(p: LatLon) = LatLng(p.lat, p.lon)

        fun lineJson(pts: List<LatLon>) = buildString(pts.size * COORD_CHARS) {
            append("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
            pts.forEachIndexed { i, p -> if (i > 0) append(','); append('[').append(p.lon).append(',').append(p.lat).append(']') }
            append("]}}")
        }

        fun pointJson(p: LatLon) = """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""

        const val COORD_CHARS = 40

        fun location(f: GeoFix) = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = f.lat
            longitude = f.lon
            f.bearing?.takeIf { it.isFinite() }?.let { bearing = it }
            f.speedMps?.takeIf { it.isFinite() }?.let { speed = it }
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }
}
