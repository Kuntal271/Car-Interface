package dev.kuntal.cockpit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FuelEstimate
import dev.kuntal.cockpit.data.StoreChanges
import dev.kuntal.cockpit.ui.SnapshotFixtures
import dev.kuntal.cockpit.ui.screens.DriveExtras
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the Drive faces gather (the fuel average, the 0-100 runs), for one source: another choice of [sourceKey] starts afresh, or the
 * simulator's driving was averaged into the real car's range. The Cruise range is by the fuel log's mileage, as Meg says it, read
 * again whenever a fill-up is logged.
 */
@Composable
internal fun rememberDriveExtras(sourceKey: String, data: CockpitData, io: CoroutineDispatcher = Dispatchers.IO): DriveExtras {
    val extras = remember(sourceKey) { if (DebugHooks.snapshot) SnapshotFixtures.driveExtras() else DriveExtras() }
    val stored by StoreChanges.changes.collectAsStateWithLifecycle()
    LaunchedEffect(data, stored, extras) {
        extras.logKmPerL = withContext(io) { MegCar.stats(data).kmPerL }
        FuelEstimate.logKmPerL = extras.logKmPerL           // the low-fuel banner's "about N km left", the same figure
    }
    return extras
}
