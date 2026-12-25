package dev.kuntal.cockpit.voice.android

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import dev.kuntal.cockpit.voice.core.CloseReplies
import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.CockpitReplies
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenHands
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.inReverse
import kotlin.concurrent.thread

/**
 * The app the cockpit opened last and has not come back from, in a pop-up window or full screen: what "close this app" means.
 * Forgotten when Cockpit is back on the whole screen ([backInFront]); null when the driver opened something from elsewhere.
 */
object OpenedApps {
    @Volatile var last: String? = null
        private set

    fun opened(pkg: String?) { last = pkg }
    fun backInFront() { last = null }
}

/**
 * "Close YouTube", "close this app", "go back". No app may end another one on Android, so closing is what the driver means by it: its
 * sound stops, it leaves the screen (Cockpit comes over it, a pop-up window included), and where Android still allows it (up to 13)
 * its process in the background is ended too. What she says is what happened: when Android keeps Cockpit behind the app, she says that.
 */
class AppCloser(
    private val ctx: Context,
    private val main: Handler,
    private val mayStartUi: () -> Boolean,
    private val host: () -> MegHost?,
    /** A route was handed to Google Maps and is not known to have ended (MegEffects). */
    private val handedToMaps: () -> Boolean = { false },
    /** Brings Cockpit to the front; false when Android does not let it. */
    private val front: () -> Boolean,
) {
    fun close(e: Effect.Close, r: Replies): Did {
        val say = CloseReplies(r.lang)
        val h = host()
        return when (val what = e.what) {
            CloseWhat.Back -> back(h, r)
            CloseWhat.Everything -> everything(h, say)
            is CloseWhat.Screen -> if (h != null && h.inFront && OpenedApps.last == null) closeScreen(h, what.key, say) else current(h, say)
            is CloseWhat.App -> app(h, checkNotNull(e.pkg), e.label, say)
            else -> current(h, say)
        }
    }

    /** Whatever is over the cockpit; with nothing over it, the cockpit's own panel or screen. */
    private fun current(h: MegHost?, say: CloseReplies): Did {
        val pkg = OpenedApps.last
        if (pkg != null) return app(h, pkg, label(pkg), say)
        if (h == null || !h.inFront) return if (comeForward(wait = false)) Did.Saying(say.closed(null, paused = false)) else Did.Failed(say.cannot(null))
        return if (h.cockpit(CockpitAct.Back) is CockpitDid.Done) Did.Saying(say.screenClosed()) else Did.Failed(say.nothingOpen())
    }

    private fun app(h: MegHost?, pkg: String, label: String?, say: CloseReplies): Did {
        val sounding = h != null && h.soundFrom == pkg && h.media(MediaOp.Pause)
        val guides = if (pkg == TaskSpecs.GOOGLE_MAPS) stillGuides(h, handedToMaps(), label ?: "Maps", say) else null
        val inFront = h?.inFront == true
        if (onTop(pkg, inFront) && !comeForward(wait = sounding) && !inFront) return Did.Failed(say.cannot(label))
        if (guides != null) return Did.Instead(guides)
        endBehind(pkg)
        return Did.Saying(say.closed(label, sounding))
    }

    /**
     * Whether [pkg] may be what the driver looks at, so Cockpit has to come over it: opened last, or Cockpit is behind something it did
     * not open. Another app opened after it means this one is behind already, and that other one stays in front.
     */
    private fun onTop(pkg: String, inFront: Boolean): Boolean = OpenedApps.last.let { last -> last == pkg || (last == null && !inFront) }

    private fun everything(h: MegHost?, say: CloseReplies): Did {
        val last = OpenedApps.last
        h?.cockpit(CockpitAct.Clear)
        val away = (h?.inFront == true && last == null) || comeForward(wait = false) || h?.inFront == true
        if (!away) return Did.Failed(say.cannot(last?.let(::label)))
        last?.let(::endBehind)
        return Did.Saying(say.everything())
    }

    /** The BACK key: in Cockpit its own, over another app the app's (screen control's hands), else Cockpit comes back. */
    private fun back(h: MegHost?, r: Replies): Did {
        val say = CockpitReplies(r.lang)
        if (h != null && h.inFront && OpenedApps.last == null) return say.did(CockpitAct.Back, h.cockpit(CockpitAct.Back))
        val hands = h?.screen?.takeIf { it.ready }
        if (hands != null) { press(hands); return say.did(CockpitAct.Back, CockpitDid.Done()) }
        return if (comeForward(wait = false)) say.did(CockpitAct.Back, CockpitDid.Done())
            else Did.Failed(CloseReplies(r.lang).cannot(OpenedApps.last?.let(::label)))
    }

    /** A look at a screen blocks, and this is the main thread. */
    private fun press(hands: ScreenHands) { thread(name = "meg-back") { hands.look()?.let { hands.act(ScreenAct.Back, it) } } }

    /**
     * Cockpit over the app. A video still playing as it leaves goes into a small floating picture on top of Cockpit: after a pause it
     * gets a moment to stop first ([wait]).
     */
    private fun comeForward(wait: Boolean): Boolean {
        if (!mayStartUi()) return false
        if (!wait) return front()
        main.postDelayed({ front() }, PAUSE_FIRST_MS)
        return true
    }

    /** Ends what is left of [pkg] behind Cockpit. From Android 14 an app may do this to itself only: then it just stays in the background. */
    private fun endBehind(pkg: String) {
        if (pkg == ctx.packageName || Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        main.postDelayed({
            try { ctx.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg) } catch (_: SecurityException) { }
        }, END_AFTER_MS)
    }

    private fun label(pkg: String): String? = try {
        ctx.packageManager.let { pm -> pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) { null }

    companion object {
        const val PAUSE_FIRST_MS = 350L
        const val END_AFTER_MS = 1_500L
    }
}

private fun closeScreen(h: MegHost, key: String, say: CloseReplies): Did = when (h.cockpit(CockpitAct.CloseScreen(key))) {
    is CockpitDid.Done -> Did.Saying(say.screenClosed())
    CockpitDid.InReverse -> Did.Failed(inReverse(say.lang))
    else -> Did.Failed(say.notShowing())
}

/** Google Maps is guiding a route now, as its navigation notification says. */
internal fun googleGuides(h: MegHost?): Boolean = (h?.mapsSight as? MapsSight.Live)?.own == false

/** Cockpit cannot tell whether Google Maps guides: no notification access, or none in this build. */
private fun mapsUnseen(h: MegHost?): Boolean = h?.mapsSight.let { it == null || it == MapsSight.NoAccess || it == MapsSight.NoListener }

/**
 * What she says when Google Maps' route goes on behind Cockpit; null when it guides none, or ended it. A route [handed] to it is only a
 * maybe, and only where its notification cannot be read: where it can, that says whether the route goes on.
 */
private fun stillGuides(h: MegHost?, handed: Boolean, name: String, say: CloseReplies): String? = when {
    googleGuides(h) -> say.stillGuiding(name).takeIf { h?.endMapsRoute() != true }
    handed && mapsUnseen(h) -> say.mayStillGuide(name)
    else -> null
}

/** Closes something ([Effect.Close]) or works one of the cockpit's controls ([Effect.Cockpit]); what she says about it. */
internal fun AppCloser.run(e: Effect, h: MegHost?, r: Replies, front: (String?) -> Boolean): Did = when (e) {
    is Effect.Close -> close(e, r)
    is Effect.Cockpit -> cockpitAct(h, e.act, r, front)
    else -> Did.Done
}

/** One of the cockpit's own controls ([Effect.Cockpit]); what it shows comes to the front with Cockpit when that is behind another app. */
internal fun cockpitAct(h: MegHost?, act: CockpitAct, r: Replies, front: (String?) -> Boolean): Did {
    if (h == null) return Did.Failed(r.appClosed())
    val did = h.cockpit(act)
    val hidden = act.shows && did is CockpitDid.Done && !h.inFront && !front(null)
    return if (hidden) Did.Saying(r.appBehind()) else CockpitReplies(r.lang).did(act, did)
}

/** One of the cockpit's controls worked: done, so already, or its page is open. The rest did not. */
private fun CockpitReplies.did(act: CockpitAct, did: CockpitDid): Did = when (did) {
    is CockpitDid.Done, CockpitDid.Already, CockpitDid.PageOpened -> Did.Saying(say(act, did))
    CockpitDid.Nothing, CockpitDid.NotHere, CockpitDid.Blocked, CockpitDid.InReverse -> Did.Failed(say(act, did))
}
