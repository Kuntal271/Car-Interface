package dev.kuntal.cockpit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.kuntal.cockpit.data.AlertKind
import dev.kuntal.cockpit.data.CarAlerts
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriveReminder
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.DriveReminders
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.TurnHold
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.RoutineFinder
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.StartFacts
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.RoutineReplies
import dev.kuntal.cockpit.voice.core.ServiceReplies
import dev.kuntal.cockpit.voice.core.ServiceStages
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Who hears what [CarWatch] decides. Meg while a screen hosts her: Home's Meg panel shows her over other apps, so she speaks over
 * YouTube Music or Maps as in front. With no screen (Android destroyed the activity behind another app), a notification: there is
 * nobody to show her panel, and a question asked into the void would be heard but never answered.
 */
interface CarVoice {
    /** An alert or an offer can go out now: Meg is idle with no call, or there is no Meg and the notification always can. */
    val free: Boolean
    /** The language of what is said unasked: the one the driver last spoke, English when her voice here cannot read Hinglish. */
    val lang: Lang get() = Lang.En
    /** [onCut]: a call or another app's sound cut her off before the end. */
    fun alert(title: String, says: String, onCut: () -> Unit = {})
    /**
     * A usual trip offered: Meg says [says] and listens for the answer to [q]; the notification shows [title] and [note] instead.
     * False when it could not go out now; it is tried again later.
     */
    fun offer(says: String, q: Question, title: String, note: String): Boolean
    /** The navigation log the usual trips are found in; null when Meg was never started in this process. */
    fun navLog(): List<NavStart>?
}

/** Meg, when she exists and a screen hosts her; else the notification ([CarNotice]). Main thread. */
class MegOrNotice(private val ctx: Context, private val meg: () -> MegController?) : CarVoice {
    private fun hosted() = meg()?.takeIf { it.host != null }
    override val free get() = hosted()?.canAnnounce ?: true
    override val lang get() = StartFacts.lang(DriverLang.last).takeIf { it == Lang.En || hosted()?.readsHinglish != false } ?: Lang.En
    override fun alert(title: String, says: String, onCut: () -> Unit) {
        hosted()?.announce(title, says, lang = LocalGrammar.detectLang(says), onCut = onCut) ?: CarNotice.post(ctx, title, says)
    }
    override fun offer(says: String, q: Question, title: String, note: String): Boolean {
        val m = hosted() ?: return true.also { CarNotice.post(ctx, title, note) }
        return m.offer(says, q, LocalGrammar.detectLang(says), own = true)
    }
    override fun navLog(): List<NavStart>? = meg()?.navLog?.all()
}

/** A car alert (or a usual trip) as a notification, when no screen hosts Meg. Heard once, a tap opens Cockpit. */
object CarNotice {
    const val CHANNEL = "car_alerts"
    private var next = 0

    fun post(ctx: Context, title: String, says: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Car alerts", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun titled() = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
        // The words can be a reminder's or name a place: a lock screen told to hide such things shows the title alone.
        val n = titled()
            .setContentText(says)
            .setStyle(android.app.Notification.BigTextStyle().bigText(says))
            .setVisibility(android.app.Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(titled().build())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(BASE_ID + (next++ % KEPT), n) }      // notifications refused by the owner: nothing to do, never a crash
    }

    private const val BASE_ID = 100
    private const val KEPT = 5
}

/** What [CarWatch] reads, each time it looks: the hub's last state (null when nobody runs the source), the settings, the data. */
interface CarFeed {
    val state: VehicleUiState?
    val settings: Settings
    val data: CockpitData
    /** [data] each time "Demo data" changes it. */
    val datas: Flow<CockpitData>
    val odoKm: Int?
    /** The drive a restart cut short ran this long (the trip checkpoint); null when none. */
    val resumedDriveMs: Long? get() = null
    /** In that drive, the driving time at which the break line had been said (0: not). */
    val resumedBreakSaidMs: Long get() = 0L
    /** The break line was said at this driving time of the drive now (0: not, or a new drive): kept with the trip checkpoint. */
    fun breakSaid(ms: Long) = Unit
    /** Cockpit's own navigation is saying a direction now. */
    val navSpeaking: Boolean get() = false
    /** A turn is close by distance, on our own map or Google Maps' (source/TurnNear.kt), directions muted or not. */
    val turnNear: Boolean get() = false
    /** The best speed now (the adapter's, else the GPS's), km/h; null when none is known: a turn holds only a moving car. */
    val speedKmh: Double? get() = null
}

/**
 * Car alerts and usual-trip offers, decided in the process next to the vehicle hub (ADR-0008 part 3), not in a screen: they go on
 * while another app is in front, and with the activity destroyed. One per process (CockpitCore starts it in its scope, so it ends
 * with the core): coming back to the front starts nothing a second time, so nothing is said twice.
 */
class CarWatch(
    private val ctx: Context,
    private val feed: CarFeed,
    private val voice: CarVoice,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val alerts = CarAlerts(PrefsSeenCodes(ctx))
    private val ticker = AlertTicker(alerts)
    private val on get() = feed.settings.spokenAlerts
    // a turn the car is taking holds a line, at most a minute (qa-drive 52): one wait for the alerts, one for the reminders
    private val alertHold = TurnHold()
    private val turnHold = TurnHold()

    /** Runs until [scope] ends (CockpitCore's: the watch ends with the core). Main thread. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        launch { faults() }
        launch { mileage() }
        launch { alerts() }
        launch { routines() }
        launch { reminders() }
    }

    /**
     * Backlog 7: over the chosen speed, and time for a break ([DriveReminders]). Only from a real source's speed (the adapter, or the
     * GPS in Lite), never the simulator's. Held during a turn, a call, Meg talking, and for [NAV_QUIET_MS] after a spoken direction.
     * Each has its own Off (Settings > Driving); "Car alerts" is about the engine, the codes and the papers, not these (night M19, M22).
     */
    private suspend fun reminders() {
        delay(MainActivity.MEG_START_DELAY_MS + FIRST_ALERT_AFTER_MS)
        val rule = DriveReminders().apply { feed.resumedDriveMs?.let { resume(it, feed.resumedBreakSaidMs) } }
        var kept = feed.resumedBreakSaidMs           // what the checkpoint holds already
        var navAt = Long.MIN_VALUE / 2
        while (true) {
            val t = elapsed()
            if (feed.navSpeaking) navAt = t
            val s = feed.settings
            rule.lang = voice.lang
            val kmh = feed.state?.takeIf { it.link == Link.Connected }?.sample?.speedKmh
            // Meg is asked last, and only with a reminder on: asking looks at the phone, twice a second for as long as the process lives
            val asked = s.speedReminderKmh != DrivingChoices.OFF || s.breakReminderH > 0
            val quiet = !asked || t - navAt < NAV_QUIET_MS || turnHold.holds(t, feed.turnNear, feed.speedKmh) || !voice.free
            rule.tick(t, kmh, s.speedReminderKmh, s.breakReminderH, quiet, s.speedUnit)
                ?.let {
                    // cut off by a call: the break is said again after it; "you're over 60" is old by then
                    if (it is DriveReminder.Speed) voice.alert(SPEED_TITLE, it.says) else voice.alert(BREAK_TITLE, it.says, rule::breakCutOff)
                }
            if (rule.breakSaidAtMs != kept) { kept = rule.breakSaidAtMs; feed.breakSaid(kept) }      // a restart does not say it again
            delay(TICK_MS)
        }
    }

    /** New fault codes as they are read, from whichever data ("Demo data") is current. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun faults() {
        feed.datas.flatMapLatest { d -> d.diag?.let { diag -> diag.updates().map { diag to it } } ?: emptyFlow() }
            .collect { (diag, codes) -> ticker.faults(codes, diag.demo, elapsed(), on) }
    }

    /** The fuel log's mileage, for the range in the low-fuel line: worked out off the main thread, as it reads every trip. */
    private var kmpl: Double? = null

    private suspend fun mileage() {
        delay(MainActivity.MEG_START_DELAY_MS)
        while (true) {
            val d = feed.data                        // main thread only
            kmpl = withContext(io) { MegCar.stats(d).kmPerL }
            delay(MILEAGE_EVERY_MS)
        }
    }

    private suspend fun alerts() {
        delay(MainActivity.MEG_START_DELAY_MS)
        voice.lang                                   // for a Hinglish driver her voice starts now, to know what it can read by the first alert
        delay(FIRST_ALERT_AFTER_MS)
        var papersOn: LocalDate? = null              // the day the papers and the service were last looked at
        while (true) {
            val t = elapsed()
            val now = wall()
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            // each day the process sees, not once per process (a launcher runs for days); never by a clock not set yet (night M18)
            // after the first look only with the car running: a process that lives on said them at midnight, to a parked car
            val newDay = today != papersOn && WallClock.plausible(now)
            val someone = papersOn == null || feed.state?.let(::running) == true
            if (on && newDay && someone) { papersOn = today; papers(now) }
            feed.settings.let { alerts.temp = it.tempUnit; alerts.dist = it.speedUnit }       // Settings > Units
            alerts.lang = voice.lang
            // nobody runs the source (the simulator with no screen): nothing to read, and the queue waits
            // held over a turn, ours or Google Maps' (TurnNear), as the reminders are; said once it is done
            // "stop now" waits for a call and for Meg, never for a turn (night review C5)
            val free = { k: AlertKind -> voice.free && (k == AlertKind.EngineStop || !alertHold.holds(t, feed.turnNear, feed.speedKmh)) }
            feed.state?.let { s -> ticker.tick(s, t, kmpl, on, free)?.let { voice.alert(it.title, it.says, ticker::cutOff) } }
            delay(TICK_MS)
        }
    }

    /** What is newly due on the service list, said once it is free; told only when it went out. */
    private fun papers(now: Long) {
        val told = ServiceTold(ctx)
        val service = ServiceStages.next(MegCar.service(feed.data, feed.odoKm, now), told.load())
        if (service.news.isEmpty()) told.save(service.told)            // forget what a new record settled
        ticker.service(ServiceReplies(voice.lang).reminder(service.news), elapsed(), on) { told.save(service.told) }
    }

    private suspend fun routines() {
        delay(MainActivity.MEG_START_DELAY_MS + FIRST_OFFER_AFTER_MS)
        val offered = OfferedToday(ctx)
        var runningSince = -1L
        while (true) {
            val running = feed.state?.let(::running) == true
            val now = wall()
            val t = elapsed()                       // a clock corrected mid-drive is no new start
            runningSince = if (!running) -1L else if (runningSince < 0) t else runningSince
            val justStarted = running && t - runningSince < START_WINDOW_MS && WallClock.plausible(now)
            if (feed.settings.megRoutines && justStarted && voice.free) {
                val log = withContext(io) { voice.navLog() }
                if (log != null) offer(offered, if (feed.settings.madeUpCar) log + demoLog(now, ZoneId.systemDefault()) else log, now)
            }
            delay(CHECK_MS)
        }
    }

    /** The engine runs. Without car data there is no rpm: a drive starts when the GPS comes up (the unit starts with the ignition). */
    private fun running(s: VehicleUiState) = (s.link == Link.Connected || s.link == Link.Simulated) &&
        ((s.sample?.rpm ?: 0.0) > 0 || s.sourceKey == Settings.GPS_KEY)

    /** Asks about the trip the [log] says is due now, if there is one not offered today. */
    private fun offer(offered: OfferedToday, log: List<NavStart>, now: Long) {
        val zone = ZoneId.systemDefault()
        val today = RoutineFinder.day(now, zone)
        val r = RoutineFinder.suggest(log, now, zone, offered.keys(today)) ?: return
        val q = Question.Confirm(MegCommand.Navigate(r.destination), "Start navigation", "Not now")
        val say = RoutineReplies(voice.lang)
        val note = say.note(r)
        if (voice.offer(say.offer(r), q, say.title(), note)) offered.add(today, RoutineFinder.key(r.destination))
    }

    companion object {
        const val TICK_MS = 1_000L
        const val NAV_QUIET_MS = 10_000L
        const val SPEED_TITLE = "Speed"
        const val BREAK_TITLE = "Time for a break"
        const val FIRST_ALERT_AFTER_MS = 3_000L
        const val MILEAGE_EVERY_MS = 60_000L
        const val FIRST_OFFER_AFTER_MS = 12_000L     // after the start-up and any car alert
        const val CHECK_MS = 20_000L
        const val START_WINDOW_MS = 5 * 60_000L      // only at the start of a drive, not in the middle of one
    }
}
