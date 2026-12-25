package dev.kuntal.cockpit

import android.os.SystemClock
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.UsualTile

/**
 * The usual trip as last looked up, kept across visits to Home so the Maps tile does not say "Where to?" first each time. One older than
 * [KEEP_MS] is forgotten: this morning's trip is not offered in the evening, not even for a moment.
 */
internal class UsualKnown(private val elapsed: () -> Long = SystemClock::elapsedRealtime) {
    private val trip = mutableStateOf<UsualTile.Usual?>(null)
    private var readAt = 0L
    val state: State<UsualTile.Usual?> get() = trip

    fun keep(found: UsualTile.Usual?) { trip.value = found; readAt = elapsed() }
    fun forgetOld() { if (elapsed() - readAt > KEEP_MS) trip.value = null }

    private companion object { const val KEEP_MS = 5 * 60_000L }
}
