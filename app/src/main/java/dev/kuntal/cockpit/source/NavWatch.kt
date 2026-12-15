package dev.kuntal.cockpit.source

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.service.notification.StatusBarNotification
import dev.kuntal.cockpit.data.NavGuide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google Maps' turn-by-turn, from the notification it keeps up while navigating ([MediaListener] hands every notification here; all
 * but Maps' ongoing one are dropped at once). [guide] is null when Maps is not navigating, or the notification access is not granted;
 * [arrow] is the turn arrow when the notification carries one.
 * Kept in memory only.
 */
object NavWatch {
    private val _guide = MutableStateFlow<NavGuide?>(null)
    val guide: StateFlow<NavGuide?> = _guide
    private val _arrow = MutableStateFlow<Bitmap?>(null)
    val arrow: StateFlow<Bitmap?> = _arrow

    /** One of Maps' live notifications: its turn and arrow, and whether Maps marked it as navigation. */
    private class Live(val guide: NavGuide, val arrow: Bitmap?, val navigation: Boolean)

    /**
     * Every live Maps notification that reads as a turn, newest last. Maps can keep a second ongoing one up (a trip summary, a
     * location share): the turn shown is the newest one marked as navigation, and one going away falls back to the others instead of
     * clearing the card while Maps still navigates.
     */
    private val live = LinkedHashMap<String, Live>()

    fun posted(sbn: StatusBarNotification, ctx: Context) {
        if (!isNav(sbn)) return
        val e = sbn.notification.extras
        val guide = NavGuide.from(
            e.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            e.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        ) ?: return
        val entry = Live(guide, arrow(sbn, ctx), sbn.notification.category == Notification.CATEGORY_NAVIGATION)
        synchronized(live) { live.remove(sbn.key); live[sbn.key] = entry }
        show()
    }

    fun removed(sbn: StatusBarNotification) {
        val had = synchronized(live) { live.remove(sbn.key) != null }
        if (had) show()
    }

    fun clear() { synchronized(live) { live.clear() }; show() }

    private fun show() {
        val now = synchronized(live) { live.values.lastOrNull { it.navigation } ?: live.values.lastOrNull() }
        _arrow.value = now?.arrow
        _guide.value = now?.guide
    }

    /** Maps' navigation notification: ongoing, and in the navigation category when Maps sets one. */
    private fun isNav(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != NavGuide.MAPS || !sbn.isOngoing) return false
        val cat = sbn.notification.category
        return cat == null || cat == Notification.CATEGORY_NAVIGATION || cat == Notification.CATEGORY_TRANSPORT || cat == Notification.CATEGORY_STATUS
    }

    /** The turn arrow: the notification's large icon, drawn into a bitmap of its own (the notification's may be recycled). */
    private fun arrow(sbn: StatusBarNotification, ctx: Context): Bitmap? = runCatching {
        val icon: Icon = sbn.notification.getLargeIcon() ?: return@runCatching null
        val d = icon.loadDrawable(ctx) ?: return@runCatching null
        if (d is BitmapDrawable && d.bitmap != null) return@runCatching d.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: SIZE
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: SIZE
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, w, h); d.draw(Canvas(b)) }
    }.getOrNull()

    private const val SIZE = 96
}
