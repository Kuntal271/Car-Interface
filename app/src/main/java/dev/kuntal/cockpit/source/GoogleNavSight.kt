package dev.kuntal.cockpit.source

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import dev.kuntal.cockpit.voice.core.MapsSight

/**
 * What Meg can see of Google Maps' navigation: its route from [NavWatch], or why she cannot see it. The plain phone demo removes the
 * notification listener from its manifest ([MapsSight.NoListener]); elsewhere it needs Notification access ([MapsSight.NoAccess]).
 * Cheap enough to read on every turn: one package-manager lookup (cached) and one settings read.
 */
object GoogleNavSight {
    @Volatile private var declared: Boolean? = null

    fun of(ctx: Context): MapsSight {
        val app = ctx.applicationContext ?: ctx
        if (!declared(app)) return MapsSight.NoListener
        if (!granted(app)) return MapsSight.NoAccess
        val guide = NavWatch.guide.value ?: return MapsSight.Idle(NavWatch.endedAt)
        return MapsSight.Live(guide, NavWatch.since)
    }

    /** The build declares the listener: the phone demo without -PdemoListener removes it. */
    private fun declared(ctx: Context): Boolean = declared ?: try {
        ctx.packageManager.getServiceInfo(ComponentName(ctx, MediaListener::class.java), 0); true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }.also { declared = it }

    private fun granted(ctx: Context): Boolean =
        runCatching { ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx) }.getOrDefault(false)

    /** Tests: the build's answer is looked up again. */
    internal fun forget() { declared = null }
}
