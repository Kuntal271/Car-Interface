package dev.kuntal.cockpit.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max

/** The places a picture of the driver's own can stand, whatever the look (Settings > Display > Your pictures). */
enum class PictureSlot(val label: String, val where: String) {
    Screen("Theme", "Fills Home; its colours make the My picture theme"),
    Home("Home", "On the music card while nothing plays"),
    Drive("Drive", "Faint, behind the gauges"),
    Standby("Standby", "Beside the clock"),
}

/**
 * The driver's own pictures: chosen from this unit, copied small into Cockpit's private files and shown from there. They never leave
 * the unit: they are not in a saved copy of the settings, not in a report and not sent anywhere.
 */
object OwnPictures {
    private const val LONGEST = 1600
    private const val QUALITY = 90
    private val held = MutableStateFlow<Map<PictureSlot, ImageBitmap>?>(null)

    /** What each slot shows; null until [load] has looked. */
    val shown: StateFlow<Map<PictureSlot, ImageBitmap>?> = held

    private fun file(ctx: Context, slot: PictureSlot) = File(File(ctx.filesDir, "pictures"), slot.name.lowercase())

    /** Reads the kept pictures once per process. Call off the main thread. */
    fun load(ctx: Context) {
        if (held.value != null) return
        val found = PictureSlot.entries.mapNotNull { s ->
            file(ctx, s).takeIf(File::exists)?.let { f -> read(ImageDecoder.createSource(f)) }?.let { s to it.asImageBitmap() }
        }.toMap()
        if (held.compareAndSet(null, found)) OwnLook.from(found[PictureSlot.Screen]?.asAndroidBitmap())
    }

    /** Copies the picture at [from] into [slot]; false when it is not a picture this unit can open, and the slot keeps what it had. */
    fun put(ctx: Context, slot: PictureSlot, from: Uri): Boolean {
        val b = read(ImageDecoder.createSource(ctx.contentResolver, from)) ?: return false
        val f = file(ctx, slot)
        val whole = File(f.path + ".new")          // written whole, then renamed: a power cut leaves the old picture, never half of a new one
        val kept = try {
            f.parentFile?.mkdirs()
            val how = if (b.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG         // JPEG paints see-through parts black
            whole.outputStream().use { b.compress(how, QUALITY, it) } && whole.renameTo(f)
        } catch (_: IOException) {
            false
        }
        if (kept) held.update { it.orEmpty() + (slot to b.asImageBitmap()) } else whole.delete()
        if (kept && slot == PictureSlot.Screen) OwnLook.from(b)
        return kept
    }

    fun clear(ctx: Context, slot: PictureSlot) {
        file(ctx, slot).delete()
        held.update { it.orEmpty() - slot }
        if (slot == PictureSlot.Screen) OwnLook.from(null)
    }

    /** The picture at [from], to be looked at before it is kept; null when it cannot be opened. */
    fun peek(ctx: Context, from: Uri): Bitmap? = read(ImageDecoder.createSource(ctx.contentResolver, from))

    private fun read(src: ImageDecoder.Source): Bitmap? = try {
        ImageDecoder.decodeBitmap(src) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = max(info.size.width, info.size.height)
            if (long > LONGEST) d.setTargetSize(max(1, info.size.width * LONGEST / long), max(1, info.size.height * LONGEST / long))
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** The driver's picture for [slot], or null while there is none. */
@Composable
fun ownPicture(slot: PictureSlot, io: CoroutineDispatcher = Dispatchers.IO): ImageBitmap? {
    val ctx = LocalContext.current.applicationContext
    val all by OwnPictures.shown.collectAsState()
    LaunchedEffect(Unit) { withContext(io) { OwnPictures.load(ctx) } }
    return all?.get(slot)
}
