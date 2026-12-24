package dev.kuntal.cockpit.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PictureFrame
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.ownPicture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings > Display > Your pictures: one of the driver's own on Home, Drive and standby. They stay on this unit. */
@Composable
internal fun PicturesPage(io: CoroutineDispatcher = Dispatchers.IO) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val ctx = LocalContext.current.applicationContext
    var trouble by remember { mutableStateOf<String?>(null) }
    val pick = rememberOwnPick(io) { ok -> trouble = if (ok) null else NOT_A_PICTURE }
    Txt("They stay on this unit and show in every theme", 18, 22, p.dim, Modifier.at(X, 146))
    PictureSlot.entries.forEachIndexed { i, slot ->
        val y = TOP + i * PITCH
        val picture = ownPicture(slot)
        Box(Modifier.at(X, y).size(THUMB_W.dp, THUMB_H.dp).key(border = p.hair), contentAlignment = Alignment.Center) {
            if (picture == null) Icon(Ic.Camera, 40, p.dim) else PictureFrame(picture, Modifier.fillMaxSize())
        }
        Txt(slot.label, 24, 28, p.text, Modifier.at(TEXT_X, y + 4), weight = FontWeight.SemiBold)
        Txt(slot.where, 18, 22, p.dim, Modifier.at(TEXT_X, y + 34).width(480.dp))
        PillBtn(TEXT_X, y + 64, 150, if (picture == null) "Choose" else "Change", {
            trouble = if (pick(slot)) null else NO_CHOOSER
        }, size = 19)
        if (picture != null) PillBtn(TEXT_X + 166, y + 64, 150, "Remove", { OwnPictures.clear(ctx, slot) }, size = 19)
        if (i > 0) Box(Modifier.at(X, y - 11).size(708.dp, 1.dp).background(p.hairSoft))
    }
    trouble?.let { Txt(it, 19, 23, p.warn, Modifier.at(X, 742).width(708.dp)) }
}

/** Opens Android's picture picker for a slot (false: this unit has none) and keeps what was chosen; [done] hears whether that worked. */
@Composable
internal fun rememberOwnPick(io: CoroutineDispatcher = Dispatchers.IO, done: (Boolean) -> Unit): (PictureSlot) -> Boolean {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // survives the picker: Android may put Cockpit away while it is open
    var asking by rememberSaveable { mutableStateOf<PictureSlot?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val slot = asking
        asking = null
        if (uri != null && slot != null) scope.launch { done(withContext(io) { OwnPictures.put(ctx, slot, uri) }) }
    }
    return { slot -> asking = slot; opened { pick.launch("image/*") } }
}

private fun opened(launch: () -> Unit): Boolean = try {
    launch(); true
} catch (_: android.content.ActivityNotFoundException) {
    false
}

internal const val NOT_A_PICTURE = "That file could not be opened as a picture"
internal const val NO_CHOOSER = "No picture picker on this unit"
private const val X = 412
private const val TOP = 186
private const val PITCH = 146
private const val THUMB_W = 172
private const val THUMB_H = 124
private const val TEXT_X = 608
