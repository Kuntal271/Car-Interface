package dev.kuntal.cockpit.ui.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.kuntal.cockpit.data.WallClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The time, to the minute, for every clock on screen and for what follows the day. The minute timer stands still while the unit or phone
 * sleeps, so a wake used to show the time it fell asleep for up to a minute: the time is read again at Android's own minute tick (due at
 * once on a wake), when the screen comes on, when the clock or zone is set, and when Cockpit comes back. The same minute writes nothing,
 * so nothing is drawn between two minutes. [frozen] (snapshot mode) stands still.
 */
@Composable
internal fun rememberNow(frozen: LocalDateTime?): State<LocalDateTime> {
    val ctx = LocalContext.current
    val now = remember { mutableStateOf(frozen ?: readNow()) }
    val reAim = remember { Channel<Unit>(Channel.CONFLATED) }
    fun look() { now.value = frozen ?: readNow(); reAim.trySend(Unit) }
    DisposableEffect(ctx) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = look() }
        ctx.registerReceiver(r, IntentFilter().apply { RE_READ.forEach(::addAction) })
        onDispose { ctx.unregisterReceiver(r) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { look() }
    LaunchedEffect(Unit) {
        while (frozen == null) {
            now.value = readNow()
            val ms = System.currentTimeMillis() % MINUTE_MS
            withTimeoutOrNull(MINUTE_MS - ms + JUST_AFTER_MS) { reAim.receive() }      // just after the next minute, or a new aim
        }
    }
    return now
}

/** The day of [now]: a reader is told only when the day changes, not each minute. */
@Composable
internal fun rememberToday(now: State<LocalDateTime>): State<LocalDate> = remember(now) { derivedStateOf { now.value.toLocalDate() } }

/**
 * The day the look of the day goes by. Read on a change of [screen], when Cockpit comes back to the front, and once a unit that starts
 * without a time has been told it; never at midnight itself, so the colours do not change in the middle of a night drive.
 */
@Composable
internal fun rememberLookDay(screen: Dest, now: State<LocalDateTime>): LocalDate {
    val clockSet by remember(now) { derivedStateOf { WallClock.plausible(now.value.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) } }
    fun read() = Snapshot.withoutReadObservation { now.value.toLocalDate() }
    val day = remember(screen, clockSet) { mutableStateOf(read()) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { day.value = read() }        // the same day writes nothing
    return day.value
}

private fun readNow(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

private val RE_READ = listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_SCREEN_ON, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
private const val MINUTE_MS = 60_000L
private const val JUST_AFTER_MS = 25L
