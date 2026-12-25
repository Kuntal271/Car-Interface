package dev.kuntal.cockpit.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.CancellationSignal
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Reads a picture another app hands over, taking that app for a hostile one: it may answer late or never, send without end, throw
 * anything, or point back at our own files. It gets [WITHIN_MS] and [MAX_BYTES] on a thread of its own, and the picture is opened
 * from our copy of it. Anything wrong is "not a picture", never a crash: this process is the car's Home screen.
 */
object PictureReader {
    private const val LONGEST = 1600
    /** Room for a phone's 50 Mpx photo; some formats unpack whole, four bytes a pixel, whatever size is asked for. */
    private const val MAX_PIXELS = 64_000_000L
    const val MAX_BYTES = 40L * 1024 * 1024
    /** Long enough for a gallery to fetch a photo it keeps online. */
    const val WITHIN_MS = 30_000L
    private const val WORKERS = 3
    private const val IDLE_S = 5L

    /** A call into another app cannot be broken off, so a stuck one keeps its thread: at most [WORKERS], then new ones are refused. */
    private val workers = ThreadPoolExecutor(0, WORKERS, IDLE_S, TimeUnit.SECONDS, SynchronousQueue()) { r ->
        Thread(r, "picture-read").apply { isDaemon = true }
    }

    /** The picture at [from], no larger than Cockpit shows; null when there is none to be had. Blocks up to [withinMs]. */
    fun read(ctx: Context, from: Uri, withinMs: Long = WITHIN_MS): Bitmap? {
        if (ours(ctx, from)) return null
        val stop = CancellationSignal()
        val job = runCatching { workers.submit<Bitmap?> { copied(ctx, from, stop) } }.getOrNull() ?: return null
        return runCatching { job.get(withinMs, TimeUnit.MILLISECONDS) }.getOrElse {
            job.cancel(true)
            runCatching { stop.cancel() }
            null
        }
    }

    /** Opens [src] small enough to show; null when it is broken, too large, or no picture. */
    fun decode(src: ImageDecoder.Source): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val (w, h) = info.size.width to info.size.height
            if (w.toLong() * h > MAX_PIXELS) throw IOException("too large: $w x $h")
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = max(w, h)
            if (long > LONGEST) d.setTargetSize(max(1, w * LONGEST / long), max(1, h * LONGEST / long))
        }
    }.getOrNull()

    /** A link to Cockpit itself: another app must not have us open what it may not open. */
    private fun ours(ctx: Context, from: Uri): Boolean =
        from.scheme == "content" && from.host.orEmpty().let { it == ctx.packageName || it.startsWith(ctx.packageName + ".") }

    private fun copied(ctx: Context, from: Uri, stop: CancellationSignal): Bitmap? {
        val copy = File.createTempFile("shared", null, ctx.cacheDir)
        return try {
            val whole = open(ctx, from, stop)?.use { i -> copy.outputStream().use { o -> copy(i, o::write, stop) } } ?: false
            if (whole) decode(ImageDecoder.createSource(copy)) else null
        } finally {
            copy.delete()
        }
    }

    private fun open(ctx: Context, from: Uri, stop: CancellationSignal): InputStream? =
        if (from.scheme == "content") ctx.contentResolver.openTypedAssetFileDescriptor(from, "image/*", null, stop)?.createInputStream()
        else ctx.contentResolver.openInputStream(from)

    /** Copies [from] whole; false when it is more than [MAX_BYTES] or nobody waits for it any more. */
    private fun copy(from: InputStream, to: (ByteArray, Int, Int) -> Unit, stop: CancellationSignal): Boolean {
        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
        var sum = 0L
        var n = from.read(buf)
        while (n >= 0 && sum <= MAX_BYTES && !stop.isCanceled) {
            to(buf, 0, n)
            sum += n
            n = from.read(buf)
        }
        return n < 0 && sum <= MAX_BYTES
    }
}
