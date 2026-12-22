package dev.kuntal.cockpit.voice.android

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the wake word's model (37 MB) into [root], and remembers what went wrong with it. A download that moved real data and still
 * gave no model (a full disk, a changed archive, a line that drops half way, a model that does not load) used to start again from
 * the first byte every minute, for ever: half a gigabyte in ten minutes over the driver's phone. Now each such failure makes the next
 * try wait longer ([WAITS_MS]), over restarts too, as a car starts several times a day. A failure that cost nothing (no network, no
 * such page) is not counted and is retried as before. Any thread, one [fetch] at a time.
 */
class ModelFetch(
    private val root: File,
    private val cache: File,
    private val name: String,
    private val marker: String,
    private val notes: Notes,
    private val now: () -> Long = System::currentTimeMillis,
    private val free: () -> Long = { root.apply { mkdirs() }.usableSpace },
    private val open: () -> InputStream,
) {
    /** How many costly failures in a row, and when the last one was; kept over restarts. */
    interface Notes {
        var failures: Int
        var lastMs: Long
    }

    /** How long until the next download may start; 0: now. A clock set back (1970 before the unit has the time) waits from now. */
    fun waitMs(): Long {
        val n = notes.failures
        if (n == 0) return 0
        val since = (now() - notes.lastMs).coerceAtLeast(0)
        return (WAITS_MS[(n - 1).coerceIn(0, WAITS_MS.lastIndex)] - since).coerceAtLeast(0)
    }

    /** The model loaded, or the driver asked to try again: nothing to wait for. */
    fun forget() { notes.failures = 0 }

    /** The model was there and did not load: getting it again costs a whole download, so it counts as one. */
    fun failed() {
        notes.failures += 1
        notes.lastMs = now()
    }

    /** Downloads and installs. Blocking. */
    @Throws(IOException::class)
    fun fetch() {
        if (free() < NEEDS_BYTES) throw IOException("not enough free space")           // before the download, not after it
        val tmp = File(cache, "$name.zip")
        var got = 0L
        try {
            open().use { input -> tmp.outputStream().use { out -> got = copy(input, out) { got = it } } }
            ModelInstall.install(tmp, root, name, marker)
        } catch (e: IOException) {
            if (got >= COSTLY_BYTES) failed()
            throw e
        } catch (e: IllegalStateException) {                                           // what was downloaded is not the model
            if (got >= COSTLY_BYTES) failed()
            throw e
        } finally {
            tmp.delete()
        }
    }

    private fun copy(input: InputStream, out: java.io.OutputStream, at: (Long) -> Unit): Long {
        val buf = ByteArray(CHUNK)
        var total = 0L
        var n = input.read(buf)
        while (n >= 0) {
            out.write(buf, 0, n)
            total += n
            at(total)
            n = input.read(buf)
        }
        return total
    }

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        /** After the first, second, third costly failure, and every one after that. */
        val WAITS_MS = longArrayOf(10 * MINUTE, HOUR, 6 * HOUR, 24 * HOUR)
        /** A failed download of at least this much counts. */
        const val COSTLY_BYTES = 1L shl 20
        /** The archive and the unpacked model beside it, with room to spare. */
        const val NEEDS_BYTES = 150L shl 20
        private const val CHUNK = 64 * 1024
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000

        /** The unit's own: from [url], with what went wrong kept in the app's preferences. */
        fun of(ctx: Context, name: String, marker: String, url: String): ModelFetch {
            val store = ctx.applicationContext.getSharedPreferences("wake_model", Context.MODE_PRIVATE)
            val notes = object : Notes {
                override var failures: Int
                    get() = store.getInt("failures", 0)
                    set(v) = store.edit().putInt("failures", v).apply()
                override var lastMs: Long
                    get() = store.getLong("last", 0)
                    set(v) = store.edit().putLong("last", v).apply()
            }
            return ModelFetch(File(ctx.filesDir, "vosk"), ctx.cacheDir, name, marker, notes) {
                (URL(url).openConnection() as HttpURLConnection).run {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    inputStream
                }
            }
        }
    }
}
