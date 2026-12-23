package dev.kuntal.cockpit.ui.screens

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where bringing a copy in has got to: nothing yet, a copy read and waiting for "Add", or a line to show (done, or why not). */
private sealed interface CopyState {
    data object Idle : CopyState
    data class Ready(val copy: CopyFormat.Read.Ok, val holds: String) : CopyState
    data class Said(val line: String) : CopyState
}

/**
 * Settings > About: "Save a copy" writes one readable file of everything (backlog 13) where the driver chooses (a USB stick,
 * Downloads); "Bring a copy in" shows what a copy holds and adds it after one more tap. A file that is cut, foreign, newer or too big
 * changes nothing and says why. Nothing is sent anywhere.
 */
@Composable
internal fun CopyRows(y: Int, io: CoroutineDispatcher = Dispatchers.IO) = Box(Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as Application
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf<CopyState>(CopyState.Idle) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch { saved = withContext(io) { save(app, uri) } }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { state = withContext(io) { read(app, uri) } }
    }
    // one line each, in the row's own height (its hairline is under it): the help is as wide as the button leaves room for
    SettingRow(X, y, "Save a copy", saved ?: "Anyone can read it. No reminders or learned drive times", helpWidth = HELP_W) {
        PillBtn(0, 0, BTN_W, "Save", { if (!tryLaunch { save.launch("cockpit-copy.txt") }) saved = NO_PICKER }, size = BTN_TEXT)
    }
    val line = when (val s = state) {
        CopyState.Idle -> "Settings, places, notes, fuel, service and trips"
        is CopyState.Ready -> "This copy holds ${s.holds}"
        is CopyState.Said -> s.line
    }
    // the last row, with no hairline: a long "This copy holds ..." takes a second line above the next row's title
    SettingRow(X, y + ROW, "Bring a copy in", line, last = true, helpWidth = HELP_W) {
        when (val s = state) {
            is CopyState.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillBtn(0, 0, SMALL_W, "Cancel", { state = CopyState.Idle }, size = BTN_TEXT)
                PillBtn(0, 0, SMALL_W, "Add", {
                    scope.launch { state = CopyState.Said(withContext(io) { "Added " + CockpitCopyIo.bringIn(app, s.copy).said() }) }
                }, size = BTN_TEXT, primary = true)
            }
            else -> PillBtn(0, 0, BTN_W, "Open", {
                if (!tryLaunch { open.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) }) state = CopyState.Said(NO_PICKER)
            }, size = BTN_TEXT)
        }
    }
}

/** Android's file picker opened; false on a unit that has none (it threw instead of opening: the launcher used to stop). */
private fun tryLaunch(launch: () -> Unit): Boolean = try {
    launch(); true
} catch (_: android.content.ActivityNotFoundException) {
    false
}

private const val NO_PICKER = "No file picker on this unit: a copy can't be saved or opened"

private fun save(app: Application, uri: Uri): String = try {
    val text = CockpitCopyIo.make(app)
    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
    "Saved. Anyone with the file can read your places and notes"
} catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
    "Not saved: ${e.javaClass.simpleName}"
}

private fun read(ctx: Context, uri: Uri): CopyState = try {
    val size = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    val read = CopyFormat.read(size) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty() }
    when (read) {
        is CopyFormat.Read.Ok -> CopyState.Ready(read, CockpitCopyIo.counts(ctx, read).said())
        is CopyFormat.Read.Bad -> CopyState.Said("Not taken: " + why(read.why))
    }
} catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
    CopyState.Said("Not taken: the file could not be read (${e.javaClass.simpleName})")
}

internal fun why(w: CopyFormat.Why) = when (w) {
    CopyFormat.Why.TooBig -> "it is over 50 MB"
    CopyFormat.Why.Foreign -> "it is not a Cockpit copy"
    CopyFormat.Why.Newer -> "it comes from a newer Cockpit. Update this one first"
    CopyFormat.Why.Cut -> "it was cut short"
}

private const val X = 412
private const val ROW = 72
private const val BTN_W = 200
private const val HELP_W = 496              // 708 less the button and a gap
private const val SMALL_W = 130
private const val BTN_TEXT = 19
