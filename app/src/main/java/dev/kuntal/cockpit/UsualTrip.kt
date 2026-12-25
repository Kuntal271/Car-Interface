package dev.kuntal.cockpit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.UsualTile
import dev.kuntal.cockpit.source.NavStore
import dev.kuntal.cockpit.voice.android.Meg
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The usual trip about now for Home's Maps tile ([UsualTile]), read once a minute off the main thread from Meg's navigations, the
 * drives and the map's own places. Null with "Usual trips" off ([enabled]) and in snapshot mode. Meg is only looked at, never made
 * here: she is built on the main thread.
 */
@Composable
internal fun rememberUsual(data: CockpitData, enabled: Boolean, io: CoroutineDispatcher = Dispatchers.IO): State<UsualTile.Usual?> {
    val ctx = LocalContext.current
    val usual = remember(data, enabled) { mutableStateOf<UsualTile.Usual?>(null) }
    LaunchedEffect(data, enabled) {
        if (!enabled || DebugHooks.snapshot) return@LaunchedEffect
        val store = NavStore(ctx.getSharedPreferences("opennav", Context.MODE_PRIVATE), wall = System::currentTimeMillis)
        while (true) {
            usual.value = withContext(io) { look(data, store) }
            delay(USUAL_CHECK_MS)
        }
    }
    return usual
}

private fun look(data: CockpitData, store: NavStore): UsualTile.Usual? = runCatching {
    val log = Meg.current()?.navLog?.all().orEmpty()
    UsualTile.find(log, data.trips.all(), store.saved(), store.recents(), System.currentTimeMillis(), ZoneId.systemDefault())
}.getOrNull()

private const val USUAL_CHECK_MS = 60_000L
