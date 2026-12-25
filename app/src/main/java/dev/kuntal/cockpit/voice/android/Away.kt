package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.kuntal.cockpit.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether an app or a phone settings page that Cockpit itself opened covers it now. While it does, a small button over it leads back
 * (ui/shell/BackWindow.kt): a phone has no key for that. Leaving Cockpit any other way (the phone's Home key) is the driver's own wish
 * and shows nothing. Main thread.
 */
object Away {
    private var openedAt: Long? = null
    private var stopped = false
    private val _over = MutableStateFlow(false)
    val over: StateFlow<Boolean> = _over

    /** Cockpit opened something: it covers Cockpit as soon as Cockpit stops, or already does when Cockpit was behind. */
    fun opened() {
        openedAt = SystemClock.uptimeMillis()
        if (stopped) _over.value = true
    }

    /** Cockpit's screen stopped. A start longer ago is not why. */
    fun left() {
        stopped = true
        _over.value = openedAt?.let { SystemClock.uptimeMillis() - it < SOON_MS } == true
        openedAt = null
    }

    /** Cockpit's screen is back. */
    fun back() {
        stopped = false
        none()
    }

    /** No button for what is open now: the driver closed it or went elsewhere, or it is the dialer with an emergency number. */
    fun none() {
        openedAt = null
        _over.value = false
    }

    private const val SOON_MS = 10_000L
}

/** Brings Cockpit's screen to the front as it was. False when the start failed; Android may also drop it without a word (UiStarts). */
fun cockpitToFront(ctx: Context): Boolean = runCatching {
    ctx.applicationContext.startActivity(
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
    )
}.isSuccess
