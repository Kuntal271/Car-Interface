package dev.kuntal.cockpit.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.components.PictureFrame
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureSlot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picture another app shared ([from]), and what it can become. Nothing is kept before a tap; [used] hears what it was kept as, [leave] a no. */
@Composable
internal fun SharedPicture(from: Uri, used: (PictureSlot) -> Unit, leave: () -> Unit, io: CoroutineDispatcher = Dispatchers.IO) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var seen by remember { mutableStateOf<ImageBitmap?>(null) }
    var says by remember { mutableStateOf("Opening the picture\u2026") }
    LaunchedEffect(from) {
        seen = withContext(io) { OwnPictures.peek(ctx, from) }?.asImageBitmap()
        says = if (seen == null) NOT_A_PICTURE else "It stays on this unit. The theme takes its colours from it."
    }
    fun use(slot: PictureSlot) {
        val shown = seen?.asAndroidBitmap() ?: return
        scope.launch { if (withContext(io) { OwnPictures.put(ctx, slot, shown) }) used(slot) else says = "It could not be kept. Is there room on this unit?" }
    }
    seen?.let { PictureFrame(it, Modifier.at(60, 60).size(760.dp, 680.dp)) }
    Txt("Use this picture?", 44, 52, p.text, Modifier.at(870, 80).width(370.dp), CockpitFonts.Condensed)
    Txt(says, 22, 28, p.dim, Modifier.at(870, 144).width(350.dp), maxLines = 3)
    if (seen != null) {
        PillBtn(870, 280, 350, "Make it my theme", { use(PictureSlot.Screen) }, h = 76, primary = true, size = 25)
        PillBtn(870, 380, 350, "Only on standby", { use(PictureSlot.Standby) }, h = 76, size = 25)
        PillBtn(870, 480, 350, "Only behind Drive", { use(PictureSlot.Drive) }, h = 76, size = 25)
    }
    PillBtn(870, 620, 350, "Not now", leave, h = 76, size = 25)
}
