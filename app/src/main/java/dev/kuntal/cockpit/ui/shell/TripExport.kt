package dev.kuntal.cockpit.ui.shell

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import dev.kuntal.cockpit.data.TripCsv
import dev.kuntal.cockpit.data.TripRecord
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Trips as CSV. [write] saves to a place the owner picked in the system's save dialog (a USB stick, Downloads, a cloud drive);
 * [save] is the fallback for a unit without that dialog: the app's own storage folder, no permission needed.
 */
object TripExport {
    fun fileName(zone: ZoneId = ZoneId.systemDefault()): String =
        "trips-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(LocalDateTime.now(zone)) + ".csv"

    /** Two exports in the same minute keep both files: "trips-…-1432.csv", then "trips-…-1432-2.csv". */
    private fun free(dir: File, name: String): File {
        val stem = name.removeSuffix(".csv")
        return generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) name else "$stem-$it.csv") }.first { !it.exists() }
    }

    private fun count(n: Int) = "$n trip${if (n == 1) "" else "s"}"

    fun write(ctx: Context, uri: Uri, trips: List<TripRecord>, zone: ZoneId = ZoneId.systemDefault()): String = try {
        val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
        out.use { o -> o.bufferedWriter().use { it.write(TripCsv.build(trips, zone)) } }       // the stream is closed even if the writer is never made
        "Saved ${count(trips.size)} as CSV"
    } catch (_: Exception) { "Couldn't save the CSV file there" }

    fun save(ctx: Context, trips: List<TripRecord>, zone: ZoneId = ZoneId.systemDefault()): String = try {
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "exports").apply { mkdirs() }
        val f = free(dir, fileName(zone))
        f.writeText(TripCsv.build(trips, zone))
        "Saved ${f.name} (${count(trips.size)}) to the unit's storage"
    } catch (_: Exception) { "Couldn't save the CSV file" }
}

/**
 * The trips waiting for the system "save as" dialog's answer, as ids (STRESS-17): a LongArray, which a Bundle holds, so rememberSaveable
 * keeps it across rotation, activity recreation and process death. Resolve it with [dev.kuntal.cockpit.data.TripSelection.resolve].
 */
@Composable
fun rememberPendingExport(): MutableState<LongArray> = rememberSaveable { mutableStateOf(LongArray(0)) }
