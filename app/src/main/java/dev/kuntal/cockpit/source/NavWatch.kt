package dev.kuntal.cockpit.source

import android.app.Notification
import android.app.PendingIntent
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

    /**
     * The route Maps is navigating, by number, or 0 while none is: only from a notification Maps marked as navigation, never its location
     * share or trip summary. The number stays through a listener that loses access and gets it back; the next route has another.
     */
    private val _route = MutableStateFlow(0)
    val route: StateFlow<Int> = _route
    private var number = 1                                // guarded by [live]

    /** The clock the times below are read from (tests set their own). */
    @Volatile var clock: () -> Long = System::currentTimeMillis
    /** When the route now shown began to show (0 while none does). */
    @Volatile var since: Long = 0L
        private set
    /**
     * When Maps' last route went away: its navigation notification was removed, which is how Maps ends a route (arrived, or ended
     * by the driver). Null when none has. The listener losing access or reconnecting is not a route ending, so [clear] leaves it.
     */
    @Volatile var endedAt: Long? = null
        private set

    /** One of Maps' live notifications: its turn and arrow, and whether Maps marked it as navigation. */
    private class Live(val guide: NavGuide, val arrow: Bitmap?, val navigation: Boolean, val exit: PendingIntent?)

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
        val drawn = arrow(sbn, ctx)
        synchronized(live) {
            // Maps posts the same arrow every second as the distance counts down: the bitmap already on screen stays
            val before = live.remove(sbn.key)?.arrow
            val arrow = if (before != null && drawn != null && before.sameAs(drawn)) before else drawn
            live[sbn.key] = Live(guide, arrow, sbn.notification.category == Notification.CATEGORY_NAVIGATION, exit(sbn.notification))
        }
        show()
    }

    fun removed(sbn: StatusBarNotification) {
        val gone = synchronized(live) {
            live.remove(sbn.key)?.also { g -> if (g.navigation && live.values.none { it.navigation }) number++ }
        }
        if (gone != null) show(ending = true)
    }

    fun clear() { synchronized(live) { live.clear() }; show() }

    /** Forgets the times too (tests: the object outlives one test). */
    fun reset() { clear(); since = 0L; endedAt = null }

    private fun show(ending: Boolean = false) {
        val (now, nr) = synchronized(live) { (live.values.lastOrNull { it.navigation } ?: live.values.lastOrNull()) to number }
        val was = _guide.value
        if (was == null && now != null) since = clock()
        if (was != null && now == null) { since = 0L; if (ending) endedAt = clock() }
        _arrow.value = now?.arrow
        _guide.value = now?.guide
        _route.value = if (now?.navigation == true) nr else 0
    }

    /**
     * Ends Maps' route with the notification's own Exit button, as a tap on it does: no other app can end it. False when Maps is not
     * navigating or its notification has no such button. With [marked], only a notification Maps marked as navigation counts: what
     * nobody asked to end by name must not press a location share's Stop.
     */
    fun endRoute(marked: Boolean = false): Boolean {
        val exit = synchronized(live) { live.values.lastOrNull { it.exit != null && (it.navigation || !marked) }?.exit } ?: return false
        return try { exit.send(); true } catch (_: PendingIntent.CanceledException) { false }
    }

    private fun exit(n: Notification): PendingIntent? =
        n.actions.orEmpty().firstOrNull { a -> EXIT.containsMatchIn(a.title?.toString().orEmpty()) }?.actionIntent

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
    /** The button's words in the languages the owner's phone may be in. */
    private val EXIT = Regex("\\b(exit|end|stop|quit)\\b|बाहर|बंद|समाप्त", RegexOption.IGNORE_CASE)
}
