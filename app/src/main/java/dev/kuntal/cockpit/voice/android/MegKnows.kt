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
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.TripFacts
import java.util.Random
import java.util.TimeZone

/**
 * What Meg knows between turns: the trip she started, her notes, the trips she learns routines from, and the world around the car;
 * and from it what the planner ([plan]) and the chat model ([facts]) are given. Main thread, except [facts] (the brain's thread).
 */
class MegKnows(private val ctx: Context, private val host: () -> MegHost?) {
    private val settings = SettingsStore.get(ctx)
    /** The trip she started. It ends when the cockpit's map stops guiding, or Google Maps takes its navigation notification down. */
    var nav: NavSession? = null
        private set
    /** Her notes and the navigations she started (for routines): files of the app's own, on the unit. */
    val memos = FileMemoStore(java.io.File(ctx.filesDir, "meg-notes.tsv"), WRITER)
    val navLog = FileNavLog(java.io.File(ctx.filesDir, "meg-navigations.tsv"), WRITER)
    /** Where the car is and the weather there, for her chat. */
    val world = MegWorld(ctx)
    private val sparks = Random()

    /** What the planner is told for a turn in [lang]. */
    fun plan(lang: Lang): PlanContext {
        val h = host()
        // Her idea of the trip was a guess that never learnt when the route ended: the cockpit's own map knows, so it wins.
        if (h?.navigator?.active == false) nav = null
        val sight = sight(h)
        if (ended(h, sight)) nav = null
        val s = settings.flow.value
        return PlanContext(
            lang, contacts = { ContactsReader.read(ctx) }, apps = { InstalledApps.query(ctx) }, nav = trip(h), volumeMax = h?.volumeMax ?: MAX_VOLUME_DEFAULT,
            car = { h?.car() }, fuel = { h?.fuel() }, service = { h?.service() }, drive = { h?.drive() },
            parked = { (h as? dev.kuntal.cockpit.voice.core.ParkedHost)?.parked() },
            here = { (h as? dev.kuntal.cockpit.voice.core.ParkedHost)?.hereNow()?.let { it.copy(area = world.areaNear(it.lat, it.lon)) } },
            memos = { memos.all() }, nowMs = { System.currentTimeMillis() }, zone = TimeZone.getDefault().id,
            temp = s.tempUnit, dist = s.speedUnit, inAppNav = h?.navigator != null, volumeLevel = h?.volumeLevel, volumeMuted = h?.volumeMuted == true,
            contactsAllowed = ContactsReader.granted(ctx), press = s.pressureUnit, settings = { settings.flow.value },  // refused contacts: "call Mom" says so
            maps = { sight },
            playing = { h?.playingFacts() }, themes = { h?.themeNames.orEmpty() },
            carData = s.carData,
            lastRecord = { fill -> h?.lastRecord?.invoke(fill) },
            keepArea = { h?.keepArea?.invoke() },
            reminders = { ReminderBook.get(ctx).all() },
            saved = { k -> h?.navigator?.saved(k)?.name },
            lastDrive = { to, from -> h?.lastDrive?.invoke(to, from) },
        )
    }

    /** What she knows when she chats. Off the main thread: the car's readings may be read from the vehicle source. */
    fun facts(): BrainFacts {
        val h = host()
        val sight = sight(h)
        val trip = h?.navigator?.trip ?: nav.takeUnless { ended(h, sight) }            // over, though no turn has been planned since
        val s = settings.flow.value
        return BrainFacts(
            time = MegHarness.now(System.currentTimeMillis(), TimeZone.getDefault().id),
            car = h?.car().takeIf { s.carData }, nav = trip, memos = memos.all(), seed = sparks.nextInt(), playing = h?.playing(), world = world.sentence(),
            temp = s.tempUnit, dist = s.speedUnit, cockpit = cockpit(h),
            maps = TripFacts.line(sight),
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
        navAt = System.currentTimeMillis()
    }

    /** When she last started a trip: Google Maps taking a route down after that ends it. */
    @Volatile private var navAt = 0L

    /** The route being guided: the cockpit's own map's when it is guiding, else what Google Maps' navigation notification shows. */
    /**
     * The trip as it is: the one our map is guiding (picked by touch, kept over a restart, or hers), with the stops it really has
     * left; else the one she started in Google Maps.
     */
    private fun trip(h: MegHost?): NavSession? = h?.navigator?.trip ?: nav

    private fun sight(h: MegHost?): MapsSight =
        h?.navigator?.guide?.let { MapsSight.Live(it, own = true) } ?: h?.mapsSight ?: MapsSight.NoListener

    /**
     * Her trip is over: Google Maps' navigation notification went away after she started it (arrived, or ended in Maps), and the
     * cockpit's own map is not guiding it. Before, she guessed: Maps never says when a route ends, but its notification does.
     */
    private fun ended(h: MegHost?, sight: MapsSight): Boolean =
        sight is MapsSight.Idle && (sight.endedAtMs ?: 0L) > navAt && h?.navigator?.active != true

    internal companion object {
        /** Notes and trips are written (and synced: tens of ms on a slow card) here, in order; what she knows changes at once in memory. */
        internal val WRITER: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "meg-notes-io").apply { isDaemon = true } }
    }
}
