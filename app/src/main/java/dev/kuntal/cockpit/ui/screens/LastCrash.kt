package dev.kuntal.cockpit.ui.screens

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.kuntal.cockpit.data.CrashWords
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import java.io.File
import java.time.ZoneId

/** The last crash the unit recorded: its words, and the record itself (null: none). */
internal class LastCrash(val headline: String, val record: String)

/** Read once as About opens: the record of the last crash (told already or not), if there is one. Files the app keeps, never sent. */
@Composable
internal fun rememberLastCrash(): LastCrash? {
    val ctx = LocalContext.current
    return remember {
        listOf(CRASH_FILE, CRASH_SEEN).map { File(ctx.filesDir, it) }.filter { it.isFile }.maxByOrNull { it.lastModified() }
            ?.let { f -> runCatching { f.readText() }.getOrNull() }
            ?.let { r -> CrashWords.headline(r, ZoneId.systemDefault())?.let { LastCrash(it, r) } }
    }
}

/** "Last error", when and what, and Save: the system's own file picker, so the driver chooses where it goes. Nothing is sent. */
@Composable
internal fun CrashRow(c: LastCrash, y: Int) = Box(Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as Application
    var said by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) said = runCatching {
            app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(c.record.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
            "Saved. It holds the build and what broke, no places or notes"
        }.getOrElse { "Not saved: ${it.javaClass.simpleName}" }
    }
    SettingRow(X, y, "Last error", said ?: c.headline, last = true) {
        PillBtn(0, 0, BTN_W, "Save", {
            said = try { save.launch("cockpit-error.txt"); null } catch (_: android.content.ActivityNotFoundException) { NO_PICKER_HERE }
        }, size = BTN_TEXT)
    }
}

internal const val CRASH_FILE = "last-crash.txt"           // MainActivity's CrashRecord.FILE and SEEN
internal const val CRASH_SEEN = "last-crash-seen.txt"
private const val NO_PICKER_HERE = "No file picker on this unit: it can't be saved here"
private const val X = 412
private const val BTN_W = 200
private const val BTN_TEXT = 19
