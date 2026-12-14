package dev.kuntal.cockpit.source

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Map tiles for the split screen: Esri's minimal grey "canvas" basemaps (dark at night, light by day), free and keyless. A tile is
 * looked for in memory, then on disk (the app's cache folder, so a known road works with no signal), then fetched; [tile] never
 * blocks, and [loaded] ticks when one arrives so the map redraws.
 */
class TileCache(ctx: Context) {
    private val dir = File(ctx.cacheDir, "tiles").apply { mkdirs() }
    private val mem = LruCache<String, ImageBitmap>(MEMORY_TILES)
    private val loading = ConcurrentHashMap.newKeySet<String>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(THREADS) { r -> Thread(r, "map-tiles").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private val _loaded = MutableStateFlow(0)
    val loaded: StateFlow<Int> = _loaded

    init { pool.execute(::prune) }

    /** The tile if it is at hand; otherwise null now, and [loaded] ticks once it has been read or fetched. */
    fun tile(z: Int, x: Int, y: Int, dark: Boolean): ImageBitmap? {
        val key = "${if (dark) "d" else "l"}-$z-$x-$y"
        mem.get(key)?.let { return it }
        val failed = failedAt[key]
        if (failed != null && System.currentTimeMillis() - failed < RETRY_MS) return null
        if (loading.add(key)) pool.execute { load(key, z, x, y, dark) }
        return null
    }

    private fun load(key: String, z: Int, x: Int, y: Int, dark: Boolean) {
        val file = File(dir, "$key.jpg")
        val bytes = try {
            if (file.isFile) file.readBytes() else fetch(z, x, y, dark)?.also { b -> runCatching { file.writeBytes(b) } }
        } catch (_: IOException) {
            null
        }
        val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (bmp == null) failedAt[key] = System.currentTimeMillis() else { failedAt.remove(key); mem.put(key, bmp.asImageBitmap()) }
        loading.remove(key)
        if (bmp != null) main.post { _loaded.value++ }
    }

    private fun fetch(z: Int, x: Int, y: Int, dark: Boolean): ByteArray? {
        val style = if (dark) "World_Dark_Gray_Base" else "World_Light_Gray_Base"
        val c = (URL("$ESRI/$style/MapServer/tile/$z/$y/$x").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "Cockpit car launcher")
        }
        return try {
            if (c.responseCode == HttpURLConnection.HTTP_OK) c.inputStream.use { it.readBytes() } else null
        } finally {
            c.disconnect()
        }
    }

    /** Keeps the disk cache to the most recent [DISK_TILES] tiles (about 40 MB at most). */
    private fun prune() {
        val files = dir.listFiles().orEmpty()
        if (files.size <= DISK_TILES) return
        files.sortedBy { it.lastModified() }.take(files.size - DISK_TILES).forEach { it.delete() }
    }

    private companion object {
        const val ESRI = "https://services.arcgisonline.com/arcgis/rest/services/Canvas"
        const val MEMORY_TILES = 96
        const val DISK_TILES = 4_000
        const val THREADS = 3
        const val TIMEOUT_MS = 8_000
        const val RETRY_MS = 20_000L
    }
}
