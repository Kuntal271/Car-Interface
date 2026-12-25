package dev.kuntal.cockpit.source

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import dev.kuntal.cockpit.data.AreaBounds
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.OfflineArea
import dev.kuntal.cockpit.data.OfflineAreas
import dev.kuntal.cockpit.data.OfflineDevice
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.data.OfflineStore
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

/**
 * Kept map areas on the unit (backlog 17, docs/OFFLINE-MAPS.md): MapLibre's OfflineManager at its default settings, which is what
 * OpenFreeMap allows for offline downloads, one download per look (day and night: each brings its style, sprites and fonts), each
 * within 3,000 tiles and 50 MB. Every map request carries Cockpit's own User-Agent, as OpenFreeMap asks of apps.
 *
 * Only a device can run it (the native library); the rules are in [OfflineKeeper] and tested with a fake store.
 */
object OfflineMaps {
    /** The styles a kept area is downloaded for: they must be the ones the map draws (MapLibreSurface). */
    const val DAY = "https://tiles.openfreemap.org/styles/liberty"
    const val NIGHT = "https://tiles.openfreemap.org/styles/dark"
    /** Unique to this app, as OpenFreeMap asks, and nothing personal: no name, link, address or package (it goes with every request). */
    const val USER_AGENT = "Cockpit-car-launcher/0.1 (Android)"

    /**
     * The map's hook (MapLibreSurface.setUp): the live map's visible area for "Keep this area", and the keeper started if it was not.
     */
    fun attach(app: Context, m: MapLibreMap) {
        // the area on screen, read on the main thread when the camera settles; Meg's question may be planned on another thread
        fun read() = runCatching {
            m.projection.visibleRegion.latLngBounds.let { AreaBounds(it.latitudeSouth, it.longitudeWest, it.latitudeNorth, it.longitudeEast) }
        }.getOrNull()
        val last = java.util.concurrent.atomic.AtomicReference(read())
        m.addOnCameraIdleListener { last.set(read()) }
        OfflineHub.shown = { last.get() }
        OfflineHub.open = { open(app) }
        OfflineHub.keeper()
    }

    /** Set at start (CockpitCore): the Settings list can open the keeper before the map was ever shown. */
    fun install(app: Context) { OfflineHub.open = { open(app) } }

    /**
     * The keeper on MapLibre's own store, our User-Agent on every map request, and stopped downloads picked up again. Null where the
     * native map cannot load (a JVM test, an unsupported CPU). Main thread: MapLibre is started there.
     */
    private fun open(app: Context): OfflineKeeper? {
        val ctx = app.applicationContext
        val ok = try {
            System.loadLibrary("maplibre"); MapLibre.getInstance(ctx); true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
        if (!ok) return null
        HttpRequestUtil.setOkHttpClient(mapClient())
        return OfflineKeeper(MapLibreStore(ctx), AndroidDevice(ctx), System::currentTimeMillis).also { k ->
            val watch = ConnectionWatch(ctx.getSystemService(ConnectivityManager::class.java), k)
            k.watch = watch::hold
            k.start()
        }
    }
}

/**
 * The client for every map request: Cockpit's User-Agent, and as many requests at once to the map's server as MapLibre's own client
 * makes. OkHttp's default is 5, which held back the map being drawn, not only a kept area.
 */
internal fun mapClient(): OkHttpClient = OkHttpClient.Builder()
    .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAPLIBRE_PER_HOST })
    .addNetworkInterceptor { c -> c.proceed(c.request().newBuilder().header("User-Agent", OfflineMaps.USER_AGENT).build()) }
    .build()

/**
 * The connection, watched only while a kept area downloads or waits ([OfflineKeeper.watch]): every change tells the keeper, on the
 * main thread, which pauses a Wi-Fi-only download on mobile data (a phone's hotspot counts, as Android marks it metered) and goes on
 * back on Wi-Fi. Unregistered as soon as nothing downloads.
 */
internal class ConnectionWatch(private val cm: ConnectivityManager?, private val keeper: OfflineKeeper) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var on: ConnectivityManager.NetworkCallback? = null

    fun hold(need: Boolean) = main.post { if (need) register() else unregister() }

    val registered: Boolean get() = on != null

    private fun register() {
        if (on != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) { main.post(keeper::connectionChanged) }
            override fun onLost(network: android.net.Network) { main.post(keeper::connectionChanged) }
            override fun onAvailable(network: android.net.Network) { main.post(keeper::connectionChanged) }
        }
        val c = cm ?: return
        runCatching { c.registerDefaultNetworkCallback(cb) }.onSuccess { on = cb }
    }

    private fun unregister() {
        val cb = on ?: return
        on = null
        runCatching { cm?.unregisterNetworkCallback(cb) }
    }
}

/** Connection and storage as Android reports them. */
private class AndroidDevice(private val app: Context) : OfflineDevice {
    private val caps get() = app.getSystemService(ConnectivityManager::class.java)?.let { cm -> cm.getNetworkCapabilities(cm.activeNetwork) }
    override val online get() = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    override val metered get() = caps?.let { !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) } ?: false
    override val freeBytes get() = runCatching { StatFs(app.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
}

/** One area is two regions in MapLibre's database, tied together by the area id in their metadata. */
private class MapLibreStore(app: Context) : OfflineStore {
    private val om = OfflineManager.getInstance(app)
    // the screen's own pixel ratio: the sprites (icons) come in 1x and 2x, and the map asks for the one of its screen
    private val pixelRatio = app.resources.displayMetrics.density
    private val parts = HashMap<Long, MutableMap<String, Part>>()

    /** One look's region and its last status. */
    private class Part(val region: OfflineRegion, var meta: Meta) {
        var done = 0L; var total = 0L; var bytes = 0L; var complete = false; var error: AreaState? = null; var active = false

        fun take(s: OfflineRegionStatus) {
            done = s.completedResourceCount; total = s.requiredResourceCount; bytes = s.completedResourceSize; complete = s.isComplete
            if (s.completedResourceCount > 0 && error == AreaState.Waiting) error = null
        }
    }

    private data class Meta(val areaId: Long, val look: String, val mobileOk: Boolean, val name: String) {
        fun bytes() = "$MAGIC|$areaId|$look|${if (mobileOk) 1 else 0}|$name".toByteArray()
        companion object {
            fun of(b: ByteArray): Meta? {
                val f = ArrayDeque(String(b).split('|', limit = FIELDS).takeIf { it.size == FIELDS && it.first() == MAGIC } ?: return null)
                f.removeFirst()
                val id = f.removeFirst().toLongOrNull() ?: return null
                val look = f.removeFirst()
                val mobile = f.removeFirst() == "1"
                return Meta(id, look, mobile, f.removeFirst())
            }
        }
    }

    override fun list(done: (List<OfflineArea>) -> Unit) = om.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
        override fun onList(offlineRegions: Array<OfflineRegion>?) {
            offlineRegions.orEmpty().forEach { r -> Meta.of(r.metadata)?.let { m -> add(r, m) } }
            val ids = synchronized(parts) { parts.keys.toList() }
            var left = ids.sumOf { id -> synchronized(parts) { parts[id]?.size ?: 0 } }
            if (left == 0) { done(emptyList()); return }
            ids.forEach { id ->
                synchronized(parts) { parts[id]?.values?.toList() }.orEmpty().forEach { p ->
                    p.region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) { status?.let { p.take(it) }; if (--left == 0) done(areas()) }
                        override fun onError(error: String?) { if (--left == 0) done(areas()) }
                    })
                }
            }
        }
        override fun onError(error: String) = done(emptyList())
    })

    override fun keep(b: AreaBounds, name: String, savedMs: Long, mobileOk: Boolean, update: (OfflineArea) -> Unit) {
        val bounds = LatLngBounds.from(b.north, b.east, b.south, b.west)
        for ((look, url) in listOf(DAY_LOOK to OfflineMaps.DAY, NIGHT_LOOK to OfflineMaps.NIGHT)) {
            val def = OfflineTilePyramidRegionDefinition(url, bounds, OfflineAreas.MIN_ZOOM.toDouble(), OfflineAreas.MAX_ZOOM.toDouble(), pixelRatio, false)
            om.createOfflineRegion(def, Meta(savedMs, look, mobileOk, name).bytes(), object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    val p = add(offlineRegion, Meta(savedMs, look, mobileOk, name))
                    run(p, update)
                }
                override fun onError(error: String) = update(fake(savedMs, name, mobileOk, if (full(error)) AreaState.FullDisk else AreaState.Failed))
            })
        }
    }

    override fun resume(id: Long, useMobile: Boolean, update: (OfflineArea) -> Unit) {
        val ps = synchronized(parts) { parts[id]?.values?.toList() }.orEmpty()
        if (useMobile) ps.filter { !it.meta.mobileOk }.forEach { p ->
            p.meta = p.meta.copy(mobileOk = true)
            p.region.updateMetadata(p.meta.bytes(), object : OfflineRegion.OfflineRegionUpdateMetadataCallback {
                override fun onUpdate(metadata: ByteArray) = Unit
                override fun onError(error: String) = Unit             // asked again after a restart, no more
            })
        }
        ps.filter { !it.complete }.forEach { run(it, update) }
    }

    override fun pause(id: Long) {
        synchronized(parts) { parts[id]?.values?.toList() }.orEmpty().forEach { it.active = false; it.region.setDownloadState(OfflineRegion.STATE_INACTIVE) }
    }

    override fun delete(id: Long, done: () -> Unit) {
        val list = synchronized(parts) { parts.remove(id)?.values?.toList() }.orEmpty()
        var left = list.size
        if (left == 0) { done(); return }
        list.forEach { p ->
            p.region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            p.region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() { if (--left == 0) done() }
                override fun onError(error: String) { if (--left == 0) done() }
            })
        }
    }

    private fun run(p: Part, update: (OfflineArea) -> Unit) {
        p.error = null; p.active = true
        p.region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                p.take(status)
                // OpenFreeMap's 50 MB per download, held to whatever the estimate said
                if (p.bytes > OfflineAreas.MAX_BYTES && !p.complete) { p.error = AreaState.TooBig; stop(p) }
                if (p.complete) stop(p)
                area(p.meta.areaId)?.let(update)
            }
            override fun onError(error: OfflineRegionError) {
                // a lost connection is waited out (MapLibre retries by itself); a full disk or anything else stops it, said in words
                p.error = when {
                    full(error.message) -> AreaState.FullDisk
                    error.reason == OfflineRegionError.REASON_CONNECTION -> AreaState.Waiting
                    else -> AreaState.Failed
                }
                if (p.error != AreaState.Waiting) stop(p)
                area(p.meta.areaId)?.let(update)
            }
            override fun mapboxTileCountLimitExceeded(limit: Long) { p.error = AreaState.TooBig; stop(p); area(p.meta.areaId)?.let(update) }
        })
        p.region.setDownloadState(OfflineRegion.STATE_ACTIVE)
    }

    private fun stop(p: Part) { p.active = false; p.region.setDownloadState(OfflineRegion.STATE_INACTIVE) }

    private fun add(r: OfflineRegion, m: Meta): Part = synchronized(parts) {
        Part(r, m).also { parts.getOrPut(m.areaId) { HashMap() }[m.look] = it }
    }

    private fun areas(): List<OfflineArea> = synchronized(parts) { parts.keys.toList() }.mapNotNull(::area).sortedByDescending { it.savedMs }

    /**
     * The area from its looks: sizes and counts added, the worst state of the two. Null once it is deleted: MapLibre still delivers a
     * status it had queued before.
     */
    private fun area(id: Long): OfflineArea? {
        val ps = synchronized(parts) { parts[id]?.values?.toList() }.orEmpty()
        val m = ps.firstOrNull()?.meta ?: return null
        val state = ps.firstNotNullOfOrNull { it.error }
            ?: when { ps.all { it.complete } -> AreaState.Done; ps.any { it.active } -> AreaState.Downloading; else -> AreaState.Paused }
        return OfflineArea(id, m.name, id, ps.sumOf { it.bytes }, ps.sumOf { it.done }, ps.sumOf { it.total }, state, m.mobileOk)
    }

    private companion object {
        const val MAGIC = "cockpit-area"
        const val FIELDS = 5
        const val DAY_LOOK = "day"
        const val NIGHT_LOOK = "night"
    }
}

/** MapLibre 13's own HttpRequestImpl: 20 requests at once to one host. */
private const val MAPLIBRE_PER_HOST = 20

/** An area that could not even be created: its name and why. */
private fun fake(id: Long, name: String, mobileOk: Boolean, s: AreaState) = OfflineArea(id, name, id, 0, 0, 0, s, mobileOk)

/** The storage is full, as SQLite or the system says it. */
private fun full(message: String?) = message?.lowercase()?.let { "full" in it || "no space" in it || "enospc" in it } == true
