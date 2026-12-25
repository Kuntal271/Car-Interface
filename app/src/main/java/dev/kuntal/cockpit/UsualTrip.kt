package dev.kuntal.cockpit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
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
 * drives and the map's own places, while Cockpit is on the screen. [known] outlives Home. Null with "Usual trips" off
 * ([enabled]) and in snapshot mode. Meg is only looked at, never made here: she is built on the main thread.
 */
@Composable
internal fun rememberUsual(
    data: CockpitData, enabled: Boolean, known: UsualKnown, io: CoroutineDispatcher = Dispatchers.IO,
): State<UsualTile.Usual?> {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val usual = remember(known) { known.forgetOld(); known.state }
    LaunchedEffect(data, enabled, known, lifecycle) {
        if (!enabled || DebugHooks.snapshot) return@LaunchedEffect
        val store = NavStore(ctx.getSharedPreferences("opennav", Context.MODE_PRIVATE), wall = System::currentTimeMillis)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            known.forgetOld()                                   // back after hours behind another app
            while (true) {
                known.keep(withContext(io) { look(data, store) })
                delay(USUAL_CHECK_MS)
            }
        }
    }
    return usual
}

private fun look(data: CockpitData, store: NavStore): UsualTile.Usual? = runCatching {
    val log = Meg.current()?.navLog?.all().orEmpty()
    UsualTile.find(log, data.trips.all(), store.saved(), store.recents(), System.currentTimeMillis(), ZoneId.systemDefault())
}.getOrNull()

private const val USUAL_CHECK_MS = 60_000L
