package dev.kuntal.cockpit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalContext
import dev.kuntal.cockpit.data.CockpitData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The usual trip about now for Home's Maps tile ([dev.kuntal.cockpit.data.UsualTile]), read once a minute off the main thread from
 * Meg's navigations, the drives and the map's own places. Null with "Usual trips" off ([enabled]) and in snapshot mode.
 */
@Composable
internal fun rememberUsual(data: CockpitData, enabled: Boolean, io: CoroutineDispatcher = Dispatchers.IO): State<dev.kuntal.cockpit.data.UsualTile.Usual?> {
    val ctx = LocalContext.current
    return androidx.compose.runtime.produceState<dev.kuntal.cockpit.data.UsualTile.Usual?>(null, data, enabled) {
        if (!enabled || DebugHooks.snapshot) { value = null; return@produceState }
        val prefs = ctx.getSharedPreferences("opennav", android.content.Context.MODE_PRIVATE)
        val store = dev.kuntal.cockpit.source.NavStore(prefs, wall = System::currentTimeMillis)
        while (true) {
            value = withContext(io) {
                runCatching {
                    dev.kuntal.cockpit.data.UsualTile.find(
                        dev.kuntal.cockpit.voice.android.Meg.get(ctx).navLog.all(), data.trips.all(), store.saved(), store.recents(),
                        System.currentTimeMillis(), ZoneId.systemDefault(),
                    )
                }.getOrNull()
            }
            delay(USUAL_CHECK_MS)
        }
    }
}

private const val USUAL_CHECK_MS = 60_000L
