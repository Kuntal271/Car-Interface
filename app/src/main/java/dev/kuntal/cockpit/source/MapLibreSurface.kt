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
import dev.kuntal.cockpit.ui.screens.RoadAhead
import dev.kuntal.cockpit.ui.screens.SketchMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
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
        if (!gpuCanDraw(app)) return@lazy false
        try {
            System.loadLibrary(LIBRARY)
            MapLibre.getInstance(app)
            OfflineManager.getInstance(app).setMaximumAmbientCacheSize(CACHE_BYTES, null)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Starts the map engine, on the main thread as MapLibre wants it: at the first visit to the map or the first route ([preload]). */
    fun warm() { native }

    /** The latest scene and camera, for the map's own callbacks, which outlive the composition that set them up. */
    private class Now(val scene: MapScene, val camera: MapCamera)

    @Composable
    override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) {
        if (!native) {
            LaunchedEffect(camera) { camera.status = MapStatus.Ready }          // the sketch is the map here: nothing more to wait for
            SketchMap.Map(scene, camera, modifier)
            return
        }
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
                    RouteLayers.add(s)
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
        DrawRoute(style, scene)
        val m = map
        if (m != null) {
            // kept over a change of style: the look at the map stays as it was
            val car = remember(m) { CarCamera(LibreMoves(m) { current.scene.run { route + listOfNotNull(fix?.at, destination) } }) }
            DisposableEffect(car) { onDispose(car::stop) }
            if (style != null) Follow(m, car, scene, camera)
        }
        AndroidView({ view }, modifier)
    }

    /**
     * The route and its dots on the live style, each part only when it changes: at a fix that is the few points next to the car, not
     * the whole line, the colours and the car's picture again.
     */
    @Composable
    private fun DrawRoute(style: Style?, scene: MapScene) {
        // nothing touches a style that is no longer the live one
        fun live() = style?.takeIf { it.isFullyLoaded }
        val road = RoadAhead.of(scene.route)
        LaunchedEffect(style, scene.ink) { live()?.let { RouteLayers.ink(it, scene.ink, app.resources.displayMetrics.density) } }
        LaunchedEffect(style, scene.destination, scene.stops) { live()?.let { RouteLayers.dots(it, scene.destination, scene.stops) } }
        LaunchedEffect(style, road.near) { live()?.let { RouteLayers.near(it, road.near) } }
        LaunchedEffect(style, road.far) { live()?.let { RouteLayers.far(it, road.far) } }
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
            if (gesture && abs(z - cam.zoom) > LibreMoves.ZOOM_EPS) cam.zoom = z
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
    private fun Follow(m: MapLibreMap, car: CarCamera, scene: MapScene, camera: MapCamera) {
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
        val aim = Aim(fix != null, camera.follow, camera.whole, fix?.moving == true, camera.zoom, if (scene.tilt) NAV_TILT else 0.0)
        LaunchedEffect(aim) { car.aim(aim) }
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

    companion object {
        /**
         * Reads the map's library (10 to 13 MB) into the process away from the main thread, some time before the map is first shown,
         * which then only starts the engine ([warm]). Nothing of MapLibre is started here, and its library ties nothing to the thread
         * that loads it (13.0.2: JNI_OnLoad only registers its classes; look again when MapLibre is updated). Without the library, or
         * on a GPU that cannot draw the map, nothing happens and [native] settles it as before. True when it was loaded.
         */
        internal suspend fun preload(
            app: Context, io: CoroutineDispatcher = Dispatchers.IO, load: (String) -> Unit = { System.loadLibrary(it) },
        ): Boolean = withContext(io) {
            if (!gpuCanDraw(app)) return@withContext false
            try {
                load(LIBRARY)
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        private fun gpuCanDraw(app: Context): Boolean =
            (app.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= GLES_3

        private const val LIBRARY = "maplibre"
        private const val DARK = "https://tiles.openfreemap.org/styles/dark"
        private const val DAY = "https://tiles.openfreemap.org/styles/liberty"
        private const val GLES_3 = 0x30000
        private const val CACHE_BYTES = 256L * 1024 * 1024
        private const val RETRY_MS = 15_000L
        private const val CITY_ZOOM = 11.0
        private const val NAV_TILT = 45.0
        private const val PUCK_DROP = 220f                    // dp of top padding: the car sits low, so more of the road ahead shows
        private const val PUCK_FPS = 30

        private fun latLng(p: LatLon) = LatLng(p.lat, p.lon)

        /** A fix as Android's Location for the puck; a car standing still keeps the heading it last drove with. */
        private fun location(f: GeoFix, heading: Float) = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = f.lat
            longitude = f.lon
            bearing = if (f.moving) f.bearing ?: heading else heading
            f.speedMps?.takeIf { it.isFinite() && it >= 0f }?.let { speed = it }
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }
}
