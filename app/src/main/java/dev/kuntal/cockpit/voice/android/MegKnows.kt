package dev.kuntal.cockpit.voice.android

import android.content.Context
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MAX_VOLUME_DEFAULT
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import java.util.Random
import java.util.TimeZone

/**
 * What Meg knows between turns: the trip she started, her notes, the trips she learns routines from, and the world around the car;
 * and from it what the planner ([plan]) and the chat model ([facts]) are given. Main thread, except [facts] (the brain's thread).
 */
class MegKnows(private val ctx: Context, private val host: () -> MegHost?) {
    private val settings = SettingsStore.get(ctx)
    /** The trip she started; a guess when the cockpit has no map of its own (Google Maps never says when a route ends). */
    var nav: NavSession? = null
        private set
    /** Her notes and the navigations she started (for routines): files of the app's own, on the unit. */
    val memos = FileMemoStore(java.io.File(ctx.filesDir, "meg-notes.tsv"))
    val navLog = FileNavLog(java.io.File(ctx.filesDir, "meg-navigations.tsv"))
    /** Where the car is and the weather there, for her chat. */
    val world = MegWorld(ctx)
    private val sparks = Random()

    /** What the planner is told for a turn in [lang]. */
    fun plan(lang: Lang): PlanContext {
        val h = host()
        // Her idea of the trip was a guess that never learnt when the route ended: the cockpit's own map knows, so it wins.
        if (h?.navigator?.active == false) nav = null
        val s = settings.flow.value
        return PlanContext(
            lang, contacts = { ContactsReader.read(ctx) }, apps = { InstalledApps.query(ctx) }, nav = nav, volumeMax = h?.volumeMax ?: MAX_VOLUME_DEFAULT,
            car = { h?.car() }, fuel = { h?.fuel() }, service = { h?.service() }, drive = { h?.drive() },
            memos = { memos.all() }, nowMs = { System.currentTimeMillis() }, zone = TimeZone.getDefault().id,
            temp = s.tempUnit, dist = s.speedUnit, inAppNav = h?.navigator != null, volumeLevel = h?.volumeLevel,
            contactsAllowed = ContactsReader.granted(ctx), press = s.pressureUnit,  // refused contacts: "call Mom" says so
            playing = { h?.playingFacts() },
        )
    }

    /** What she knows when she chats. Off the main thread: the car's readings may be read from the vehicle source. */
    fun facts(): BrainFacts {
        val h = host()
        val s = settings.flow.value
        return BrainFacts(
            time = MegHarness.now(System.currentTimeMillis(), TimeZone.getDefault().id),
            car = h?.car(), nav = nav, memos = memos.all(), seed = sparks.nextInt(), playing = h?.playing(), world = world.sentence(),
            temp = s.tempUnit, dist = s.speedUnit, cockpit = cockpit(h),
        )
    }

    /** Cockpit itself as she is told it: the screen in front (when the app is) and the settings. */
    private fun cockpit(h: MegHost?): String = listOfNotNull(
        h?.takeIf { it.inFront }?.cockpitScreen?.let { "On Cockpit's own screen: $it" },
        h?.cockpitSettings?.let { "Cockpit's settings: $it" },
    ).joinToString("\n")

    /** The trip after a done turn ([out]); a new route (not a stop added to one) goes into the log routines are learned from. */
    fun after(out: Outcome.Done) {
        if (out.clearNav) nav = null
        out.nav?.let { started(it) }
    }

    /** The trip after the earlier parts of a several-part request that then asked a question. */
    fun started(n: NavSession) {
        if (n.stops.isEmpty() && n != nav) navLog.add(NavStart(System.currentTimeMillis(), n.destination, n.label))
        nav = n
    }
}
