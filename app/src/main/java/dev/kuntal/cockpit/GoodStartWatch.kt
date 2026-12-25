package dev.kuntal.cockpit

import android.content.Context
import android.content.SharedPreferences
import dev.kuntal.cockpit.data.BuildStamp
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.GoodStart
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.RouteRunning
import dev.kuntal.cockpit.data.RoutineFinder
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.StartFacts
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.Routine
import dev.kuntal.cockpit.voice.core.ServiceLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * "One good start" (third round): on the day's first drive Meg says one warm sentence ([GoodStart]) with one small line in the status
 * bar of the screen that hosts her. It covers nothing and takes no tap; there is no microphone and never a notification. It is said
 * within [GoodStart.WINDOW_MS] of the start or not at all, never over music, a call, guidance, an alert or reverse. The day, the lines
 * said this week and the driver's language are kept in [prefs]. No network: the line is built here from what the unit already knows.
 * Started by CockpitCore beside [CarWatch].
 */
class GoodStartWatch(
    private val prefs: SharedPreferences,
    private val feed: Feed,
    private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /** A time before this is a unit whose clock is not set yet. */
    private val earliest: Long = WallClock.EARLIEST_MS,
) {
    /** What it reads each time it looks. */
    interface Feed {
        val state: VehicleUiState?
        val settings: Settings
        val service: List<ServiceLine>
        val music: Boolean
        val guiding: Boolean
        val reversing: Boolean
        /** The usual trip about now, from Meg's navigation log; null when none (or Meg never started). */
        val routine: Routine?
        /** Meg is up on a screen, idle, with no call, and the screen is Home. */
        val megFree: Boolean
        /** Not one trip driven with Cockpit yet. */
        val firstEver: Boolean get() = false
        fun say(text: String, lang: Lang)
    }

    private var since = -1L
    private val began = elapsed()

    init {
        DriverLang.last = prefs.getString(LANG, null)?.let { n -> Lang.entries.firstOrNull { it.name == n } }
        DriverLang.onHeard = { prefs.edit().putString(LANG, it.name).apply() }
    }

    fun start(scope: CoroutineScope): Job = scope.launch {
        while (true) { tick(); delay(CarWatch.TICK_MS) }
    }

    /** One look: notes the start, and says the line when it may. */
    fun tick() {
        val t = elapsed()
        val s = feed.state
        val running = s != null && running(s)
        since = if (!running) -1L else if (since < 0) t else since
        // Until the unit's clock is set there is no "today" and no morning or evening: nothing is said and nothing is kept
        val now = wall()
        if (!WallClock.plausible(now, earliest)) return
        val today = RoutineFinder.day(now, zone()).toEpochDay()
        if (!running || prefs.getLong(DAY, NEVER) == today) return
        val ms = t - since
        when {
            GoodStart.tooLate(ms) -> prefs.edit().putLong(DAY, today).apply()        // dropped, not queued
            // the start-up car alerts and service reminder go first (CarWatch): she never talks over one waiting
            t - began >= AFTER_ALERTS_MS -> greet(s, ms, now)
        }
    }

    private fun greet(s: VehicleUiState?, ms: Long, now: Long) {
        val today = RoutineFinder.day(now, zone()).toEpochDay()
        val set = feed.settings
        // a driver already busy with the screen since Cockpit came up (a rotation or a fold included) is not greeted. A process that
        // lives for days has been touched yesterday: then only touches from a minute before this start on count.
        val busySince = maxOf(began, since - GoodStart.WINDOW_MS)
        val m = GoodStart.Moment(set.goodStart, true, ms, feed.megFree && touchedAt < busySince, feed.music, feed.guiding, feed.reversing,
            s?.sample?.speedKmh ?: 0.0)
        if (!GoodStart.mayGreet(m)) return
        val facts = GoodStart.Facts(
            // the start-up service reminder says what is due when it is on: one of the two, never both
            dueThisWeek = if (set.spokenAlerts) null else StartFacts.dueThisWeek(feed.service),
            // the same for low fuel, which the car alerts say, and for the usual trip, which she offers to start seconds later
            fuelLowPct = if (set.spokenAlerts) null else StartFacts.fuelLow(s?.sample?.fuelPct),
            rainOnRoute = false,                 // no weather source on the unit yet: never a guess
            usualTrip = feed.routine?.takeIf { !set.megRoutines }?.let { StartFacts.trip(it.destination, it.usualMin) },
            firstEver = feed.firstEver,
        )
        val lang = StartFacts.lang(DriverLang.last)
        val history = prefs.getString(SAID, "").orEmpty().split('\n').filter { it.isNotBlank() }
        val line = GoodStart.line(Instant.ofEpochMilli(now).atZone(zone()), lang, facts, GoodStart.recent(history, today))
        feed.say(line.text, lang)
        prefs.edit().putLong(DAY, today).putString(SAID, GoodStart.said(history, line.id, today).joinToString("\n")).apply()
    }

    /** The engine runs, as for the usual trips ([CarWatch]): rpm, or the GPS as the source (the unit starts with the ignition). */
    private fun running(s: VehicleUiState) = (s.link == Link.Connected || s.link == Link.Simulated) &&
        ((s.sample?.rpm ?: 0.0) > 0 || s.sourceKey == Settings.GPS_KEY)

    companion object {
        /**
         * The watch over the app's own state: the hub's [state], the [settings], the current [data], the Canbox's [odoKm] and
         * [reversing]; Meg as she is ([Meg.current]), on a screen or not at all.
         */
        fun of(
            ctx: Context, state: () -> VehicleUiState?, settings: () -> Settings, data: () -> CockpitData, odoKm: () -> Int?,
            reversing: () -> Boolean,
        ) = GoodStartWatch(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE), object : Feed {
            private fun meg() = Meg.current()?.takeIf { it.host != null }
            override val state get() = state()
            override val settings get() = settings()
            override val service get() = MegCar.service(data(), odoKm())
            override val music get() = data().media?.current()?.playing == true
            override val guiding get() = RouteRunning.on.value || NavWatch.guide.value != null
            override val reversing get() = reversing()
            override val routine get() = Meg.current()?.navLog?.all()?.let { RoutineFinder.suggest(it, System.currentTimeMillis(), ZoneId.systemDefault()) }
            override val firstEver get() = data().trips.all().isEmpty()
            override val megFree get() = onHome && meg()?.canAnnounce == true
            override fun say(text: String, lang: Lang) { meg()?.announce("Meg", text, Mood.Warm, lang, light = true) }
        }, earliest = maxOf(WallClock.EARLIEST_MS, BuildStamp.madeMs(BuildConfig.BUILD) ?: 0L))

        /** Cockpit shows Home (CockpitApp sets it): she greets there and nowhere else. */
        @Volatile var onHome = false
        /** When the driver last touched the screen ([elapsed] time; CockpitApp sets it). Once they have begun with it, no hello. */
        @Volatile var touchedAt = Long.MIN_VALUE

        const val PREFS = "good_start"

        /** Today's hello was said, or dropped: music that carries on no longer waits for it (CarryOnWatch). */
        fun doneToday(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(DAY, NEVER) ==
            RoutineFinder.day(System.currentTimeMillis(), ZoneId.systemDefault()).toEpochDay()
        private const val DAY = "day"
        private const val SAID = "said"
        private const val LANG = "lang"
        private const val NEVER = Long.MIN_VALUE
        /** Meg's start ([MainActivity.MEG_START_DELAY_MS]), the first car alert after it, and two of its looks. */
        const val AFTER_ALERTS_MS = MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2 * CarWatch.TICK_MS
    }
}
