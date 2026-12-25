package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.data.ScreenBlocking
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.ScreenAccess
import android.content.Context
import android.content.Intent
import android.os.Handler
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.MarkServicedAt
import dev.kuntal.cockpit.voice.core.ForgetParked
import dev.kuntal.cockpit.voice.core.ParkedHost
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.ScreenReplies
import dev.kuntal.cockpit.voice.core.SettingsReplies
import dev.kuntal.cockpit.voice.core.SplitOutcome
import dev.kuntal.cockpit.voice.core.SplitReplies
import dev.kuntal.cockpit.voice.core.SplitResult
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.PictureSearch
import dev.kuntal.cockpit.voice.core.ThemeMatch
import dev.kuntal.cockpit.voice.core.ThemeReplies
import dev.kuntal.cockpit.voice.core.ThemeStep
import dev.kuntal.cockpit.voice.core.ThemeStepEffect
import dev.kuntal.cockpit.voice.core.inReverse
import dev.kuntal.cockpit.voice.core.WhatsAppChat

/**
 * Carries out what the planner decided ([Effect]s): in the cockpit through its [host], or handed to another app. Main thread. Each
 * effect returns what came of it ([Did]).
 */
class MegEffects(
    private val ctx: Context,
    private val main: Handler,
    private val memos: FileMemoStore,
    private val host: () -> MegHost?,
    /** Forgets the places driven to (Settings > Maps' "Forget recent places"). */
    private val forgetPlaces: () -> Unit = { RecentPlaces.forget(ctx) },
    /** Says [String] later, in its language: what came of a place saved after waiting for a fix. */
    private val later: (String, dev.kuntal.cockpit.voice.core.Lang) -> Unit = { _, _ -> },
) {
    /** A place being saved while the GPS finds the car; cancelled when Meg is closed or shut down. */
    val saver = PlaceSaver({ host()?.navigator }, later)

    private val launcher = TaskLauncher(ctx)
    /** Settings and Home's layout by voice (team meg). */
    val prefs = PrefEffects(ctx)
    internal val songs = MegSongs(SongStart(ctx, main, launcher), launcher, host, { mapsGuides }, ::bringAppToFront)
    private val closer = AppCloser(ctx, main, { launcher.mayStartUi }, host, { mapsGuides }) { bringAppToFront(null) }
    /** The fill-up just logged, while it can be undone by voice. */
    val undo = FuelUndo()
    private var pendingScreen: String? = null
    /**
     * A route went to Google Maps (the open map could not find the place, or a stop was added, which only Maps takes). Maps keeps
     * guiding behind the cockpit until the driver ends it there: no app can end it from outside, so "stop navigation" must not
     * answer "Navigation stopped." while Maps still talks.
     */
    private var mapsHandedAt: Long? = null
    /**
     * Over once Maps' navigation notification went away after the hand-off (arrived, or ended in Maps), as MegKnows counts it. Without
     * notification access nothing ends it but "stop navigation".
     */
    private val mapsGuides: Boolean
        get() = mapsHandedAt?.let { at -> ((host()?.mapsSight as? MapsSight.Idle)?.endedAtMs ?: 0L) <= at } ?: false

    /** The place the cockpit's own map is looking up for this turn, until [mapAnswer] reports it; null when none. */
    var lookingUp: String? = null
    /** Where the map's answer goes (the controller): the place, whether the map found it, and whether it searched at all. Main thread. */
    var mapAnswer: (String, Boolean, Boolean) -> Unit = { _, _, _ -> }

    /** A play was sent this turn: her "Playing." waits until music is heard (PlayWait, team media). Read and cleared by the controller. */
    var startingMusic = false

    /** A route the cockpit's map is taking while Android keeps Cockpit behind another app; null when it is on screen. */
    var behind: String? = null

    /**
     * She opened the split screen for a trip or a search, and it is still the one on show, also behind Google Maps: not the driver's own
     * choice of it, should Google Maps take this trip or a later one. Over once it is left, or the driver asks for a screen.
     */
    var openedSplit = false

    /** The host now, for the route's notice ([shown], team maps). */
    internal val hostNow: MegHost? get() = host()

    /** The app registered its host again: a screen asked for while it was behind Maps opens now. */
    fun arrived(h: MegHost) { pendingScreen?.let { pendingScreen = null; h.openScreen(it) } }

    /** Carries out one effect. */
    fun act(e: Effect, r: Replies): Did {
        if (e.leavesCockpit) songs.cancel()
        return when (e) {
            is Effect.OpenScreen, is Effect.SetVolume, is Effect.StepVolume, is Effect.Mute, is Effect.Media, is Effect.Control -> Did.orWhy(cockpit(e, r))
            is Effect.RemoveStop, Effect.ForgetRecents, is Effect.SaveHere -> onMap(host()?.navigator, e, r, forgetPlaces, saver)
            is Effect.MarkServiced, is MarkServicedAt, is Effect.LogFuel, is Effect.Remember, is Effect.Forget, Effect.ResetTrip -> Did.orWhy(record(e, r))
            is Effect.YouTubeSearch, is Effect.ShowApp, is Effect.Split, is Effect.PlayFromSearch -> media(e, r)
            is Effect.OpenApp -> launcher.open(e.pkg, e.label, r)
            is Effect.SetTheme, is ThemeStepEffect, is PictureSearch -> look(e, host(), launcher, r)
            is Effect.ScreenSwitch, is Effect.ScreenBlock, Effect.ScreenBlockedList -> screenSetting(ctx, e, ScreenReplies(r.lang))
            is Effect.Cockpit, is Effect.Close -> closer.run(e, host(), r, ::bringAppToFront)
            else -> handOff(e, r)
        }
    }

    /** In the cockpit itself, through its host. */
    private fun cockpit(e: Effect, r: Replies): String? = when (e) {
        is Effect.OpenScreen -> { openedSplit = false; openScreen(host(), e.screen, r, ::bringAppToFront) }
        // No host: the cockpit is not composed, nothing would change, so she must not say "Volume 12."
        // (Not `host()?.let { …; null } ?: closed`: the let's null would fall through to the elvis after every success.)
        is Effect.SetVolume -> withHost(r) { it.setVolume(e.level); null }
        is Effect.StepVolume -> withHost(r) { it.stepVolume(e.step); null }
        is Effect.Mute -> withHost(r) { it.mute(e.on); null }
        // No media session (nothing started yet, or the app is gone): "I couldn't open the music player" read as if the unit had none.
        is Effect.Media -> if (host()?.media(e.op) == true) { startingMusic = e.op == dev.kuntal.cockpit.voice.core.MediaOp.Play; null } else r.noPlayer()
        is Effect.Control -> withHost(r) { if (it.control(e.ctl)) null else r.controlUnsupported() }
        else -> null
    }

    /** Kept on the unit: her notes, the fuel log, the service log. */
    private fun record(e: Effect, r: Replies): String? = when (e) {
        is MarkServicedAt -> withHost(r) { h ->
            if (!h.clockSet()) r.clockNotSet() else if (h.markServicedOn(e.item, e.epochDay)) null else r.failed("the service log")
        }
        is Effect.MarkServiced -> withHost(r) { h ->
            if (!h.clockSet()) r.clockNotSet() else if (h.markServiced(e.item)) null else r.failed("the service log")
        }
        is Effect.LogFuel -> withHost(r) { h -> undo.log(h, e, r) }
        is Effect.Remember -> { memos.add(e.text, System.currentTimeMillis()); null }
        is Effect.Forget -> { memos.delete(e.ids); null }
        // The same request the Trip screen's reset makes: the data source honours it on its next sample.
        Effect.ResetTrip -> { dev.kuntal.cockpit.data.TripResets.a.set(true); null }
        else -> null
    }

    /** Handed to another app: Maps, the phone, Messages. */
    private fun handOff(e: Effect, r: Replies): Did = when (e) {
        // where the car was left (item 10); with no screen hosting her nothing is forgotten, so she says the app is closed
        ForgetParked -> Did.orWhy(withHost(r) { h -> (h as? ParkedHost)?.forgetParked(); null })
        is Effect.OpenUrl -> if (inApp(e)) Did.Done else {
            songs.cancel()
            handed(launcher.openUrl(e.url, e.pkg, e.fallback), "Maps", r) {
                if (TaskSpecs.startsNavigation(e.url)) mapsHandedAt = System.currentTimeMillis()
                backToSplit(e.url)
            }
        }
        // The open map's route ends, and Google Maps' too when its notification offers that. Without it (no notification access) she
        // goes Home and says to end it there, as without the open map.
        Effect.EndNavigation -> {
            host()?.navigator?.stop()
            if (host()?.endMapsRoute() == true) { mapsHandedAt = null; Did.Done }
            else if (mapsGuides || googleGuides(host())) {
                mapsHandedAt = null; cockpit(Effect.OpenScreen("home"), r); Did.Instead(r.navStopped())
            } else Did.Done
        }
        is Effect.Call -> launcher.ring(ctx, host(), e.number, r)
        is Effect.Message -> handed(launcher.message(e.number, e.body), "Messages", r)
        is WhatsAppChat -> launcher.whatsApp(ctx, e, r)
        is Effect.SetPref, is Effect.SetHome, is Effect.Remind, is Effect.Unremind -> Did.orWhy(prefs.run(e, r))      // team meg
        else -> Did.Done
    }

    /** YouTube, YouTube Music, and two apps side by side. */
    private fun media(e: Effect, r: Replies): Did = when (e) {
        // The planned reply already says to tap a video: YouTube never starts one by itself, so Done and NeedsTap read the same.
        is Effect.YouTubeSearch -> handed(launcher.youTubeSearch(e.query), "YouTube", r)
        is Effect.ShowApp -> launcher.open(e.pkg, APP_NAMES[e.pkg] ?: "YouTube Music", r)
        // asked here, not in SplitLauncher: Apps and Home's tile use that with Cockpit in front
        is Effect.Split -> if (!launcher.mayStartUi) Did.Failed(r.blocked(if (r.lang == Lang.En) "two apps" else "do apps"))
            else split(launcher.splits.open(e.left, e.right), SplitReplies(r.lang))
        is Effect.PlayFromSearch -> songs.play(e, r)
        else -> Did.Done
    }

    /**
     * The cockpit's own map takes the route or the search when there is one, and the split screen (map and music) comes to the
     * front; Google Maps is only the fallback. True when it was taken.
     */
    private fun inApp(e: Effect.OpenUrl): Boolean {
        val h = host() ?: return false
        val n = h.navigator ?: return false
        val taken = e.nav?.let { trip ->
            lookingUp = trip.destination
            // Always posted: the map may answer at once or seconds later (a search over the network). An answer that comes while
            // navigate() is still running was not searched for at all (no position to search around): she must not say "couldn't find".
            var calling = true
            n.navigate(trip.destination, trip.stops) { found ->
                val searched = !calling
                main.post { mapAnswer(trip.destination, found, searched) }
            }.also { calling = false; if (!it) lookingUp = null }
        } ?: e.nearby?.let { n.search(it) } ?: false
        if (!h.onSplit) {
            if (taken) cockpit(Effect.OpenScreen("split"), Replies(Lang.En))
            openedSplit = taken && h.onSplit                             // on it already, it stays whose it was
        }
        // Android kept Cockpit behind the app in front (no "Display over other apps"): the route must still be shown ([shown])
        behind = e.nav?.destination?.takeIf { taken && !h.inFront && !launcher.mayStartUi }
        return taken
    }

    /**
     * A route handed to Google Maps: it keeps guiding behind, and the split screen comes back over it. Nothing to say. Started from
     * another screen only when Cockpit can read Maps' notification and so shows its turns: else the driver needs Maps itself.
     */
    private fun backToSplit(url: String) {
        val h = host() ?: return
        val turns = h.mapsSight is MapsSight.Idle || h.mapsSight is MapsSight.Live
        val chosen = h.onSplit && !openedSplit
        if ((chosen || turns) && TaskSpecs.startsNavigation(url)) {
            val still = ComeBack.start()                                // anything opened since, by voice or touch, keeps its screen
            main.postDelayed({
                when {
                    !still() -> Unit
                    host()?.onSplit == true -> bringAppToFront(null)
                    host()?.inFront != true -> openScreen(host(), "split", Replies(Lang.En), ::bringAppToFront)      // else back by hand already
                }
            }, BACK_TO_SPLIT_MS)
        }
    }

    private inline fun withHost(r: Replies, act: (MegHost) -> String?): String? = host().let { h -> if (h == null) r.appClosed() else act(h) }

    /**
     * Brings the cockpit back over Maps; [screen], when given, opens as soon as the app registers its host again. False when Android
     * does not let it come forward (it would drop the start without a word) or the start failed.
     */
    private fun bringAppToFront(screen: String?): Boolean {
        if (screen != null) pendingScreen = screen
        if (!launcher.mayStartUi) return false
        return cockpitToFront(ctx)
    }

    companion object {
        const val BACK_TO_SPLIT_MS = 6_000L          // long enough for Maps to start the route and speak its first instruction
    }
}

/** Opens another app's screen, or stops the music: a song still starting must not bring Cockpit back over it. */
private val Effect.leavesCockpit: Boolean
    get() = when (this) {
        is Effect.OpenApp, is Effect.ShowApp, is Effect.YouTubeSearch, is Effect.Split, is Effect.Call, is Effect.Message, is Effect.Media,
        is Effect.Close, is PictureSearch, is WhatsAppChat -> true
        else -> false
    }

/** An app opened by name: it opened, or why not. */
private fun TaskLauncher.open(pkg: String, label: String, r: Replies): Did =
    Did.orWhy(when { !mayStartUi -> r.blocked(label); showApp(pkg) -> null; else -> r.failed(label) })

/** Two apps side by side: they opened, or why not. */
private fun split(s: SplitResult, say: SplitReplies): Did =
    if (s.outcome == SplitOutcome.Windows || s.outcome == SplitOutcome.Adjacent) Did.Saying(say.said(s)) else Did.Failed(say.said(s))

/** The apps [Effect.ShowApp] opens besides YouTube Music, as she names them when one does not open. */
private val APP_NAMES = mapOf(TaskSpecs.YOUTUBE to "YouTube", TaskSpecs.GOOGLE_MAPS to "Google Maps")

/** The cockpit's look: a theme by name, the next one, or a picture looked for to make one. */
private fun look(e: Effect, h: MegHost?, launcher: TaskLauncher, r: Replies): Did = when {
    e is PictureSearch -> handed(launcher.openUrl(e.url, null, null), "the browser", r)
    h == null -> Did.Failed(r.appClosed())
    e is Effect.SetTheme -> theme(h, e.name, r.lang, e.night)
    e is ThemeStepEffect -> stepTheme(h, e.step, r.lang)
    else -> Did.Done
}

/** "Switch to Midnight theme", "starlight": the theme the cockpit has by that name ([ThemeMatch]), applied, and said only once it is. */
private fun theme(h: MegHost, name: String, lang: Lang, night: Boolean): Did {
    val names = h.themeNames
    val match = ThemeMatch.find(name, names)
    val say = ThemeReplies(lang)
    return when {
        names.isEmpty() -> Did.Failed(say.closed())
        match == null -> Did.Failed(say.miss(Planner.titleCase(name), ThemeMatch.close(name, names)))
        h.setTheme(match, night) -> Did.Saying(SettingsReplies(lang).let { if (night) it.nightThemeSet(match) else it.themeSet(match) })
        else -> Did.Failed(say.closed())
    }
}

/** "Next theme", "surprise me with a theme", "which theme is this": from the one on now, in the order of the Themes page. */
private fun stepTheme(h: MegHost, step: ThemeStep, lang: Lang): Did {
    val to = ThemeMatch.step(step, h.themeName, h.themeRound, System.nanoTime().toInt())
    return when {
        to == null -> Did.Failed(ThemeReplies(lang).closed())
        step == ThemeStep.Which -> Did.Saying(ThemeReplies(lang).which(to))
        h.setTheme(to) -> Did.Saying(SettingsReplies(lang).themeSet(to))
        else -> Did.Failed(ThemeReplies(lang).closed())
    }
}

/**
 * A screen of the cockpit. Behind another app (or gone) the cockpit must come to the front ([front]), which Android refuses a
 * background app: the screen is then ready for when the driver opens it, and she says so rather than "Opening Settings." over the
 * other app. Nothing opened at all (a unit with no radio app and no stand-in): she says so instead of "Opening Radio."
 */
internal fun openScreen(h: MegHost?, screen: String, r: Replies, front: (String?) -> Boolean): String? {
    if (h?.reversing == true && screen != "parking") return inReverse(r.lang)
    h?.openScreen(screen)
    return when {
        h != null && !h.opened -> r.failed("the $screen")
        (h != null && h.inFront) || front(if (h == null) screen else null) -> null
        else -> r.readyBehind(screen)
    }
}

/**
 * Screen control's settings by voice (ADR-0016): changed in the store Settings shows, and said as they now are, read back after the
 * change. A build without the accessibility service has nothing to switch: she says so and changes nothing.
 */
private fun screenSetting(ctx: Context, e: Effect, s: ScreenReplies): Did {
    if (!ScreenAccess.inBuild(ctx)) return Did.Failed(s.screenNotInBuild())
    val store = SettingsStore.get(ctx)
    val before = store.flow.value
    return when (e) {
        is Effect.ScreenSwitch -> {
            store.update { it.copy(screenControl = e.on ?: it.screenControl, screenWhileMoving = e.whileMoving ?: it.screenWhileMoving) }
            val now = store.flow.value
            Did.Saying(if (e.on != null) s.screenOn(now.screenControl) else s.whileMoving(now.screenWhileMoving))
        }
        is Effect.ScreenBlock -> {
            if (e.pkg == null) return Did.Failed(s.noApp(e.label))
            store.update { it.copy(screenBlocked = if (e.block) it.screenBlocked + e.pkg else it.screenBlocked - e.pkg) }
            val was = e.pkg in before.screenBlocked
            val now = e.pkg in store.flow.value.screenBlocked
            Did.Saying(if (e.block) s.blocked(e.label, already = was && now) else s.unblocked(e.label, already = !was && !now))
        }
        else -> {
            val apps = InstalledApps.lastQuery.ifEmpty { InstalledApps.query(ctx) }
            Did.Saying(s.blockedList(before.screenBlocked.map { ScreenBlocking.name(it, apps) }.sortedBy { it.lowercase() }))
        }
    }
}

/** On the cockpit's own map ([n]): a stop off the route, or where the car stands saved as Home or Work; her words when not done. */
private fun onMap(n: MegNavigator?, e: Effect, r: Replies, forget: () -> Unit, saver: PlaceSaver): Did = when (e) {
    is Effect.SaveHere -> saver.save(e, r.lang).let { if (saver.waiting) Did.Instead(it.orEmpty()) else Did.orWhy(it) }
    Effect.ForgetRecents -> { forget(); Did.Done }
    // not taken off: our map is guiding with none left, or the route is Google Maps', which takes no change from outside
    is Effect.RemoveStop -> if (taken(n, e)) Did.Done else Did.Failed(if (n?.trip != null) r.noStops() else r.stopNotRemoved())
    else -> Did.Done
}

/** The stop or stops [e] names taken off the route by [n]: one at its place, the next or last, or every one in turn. */
private fun taken(n: MegNavigator?, e: Effect.RemoveStop): Boolean = when {
    n == null -> false
    e.all -> generateSequence { n.removeStop(true).takeIf { it } }.take(MAX_STOPS_OFF).count() > 0
    e.index != null -> n.removeStop(e.next, e.index)
    else -> n.removeStop(e.next)
}

/** More than a route can hold ([dev.kuntal.cockpit.voice.core.NavSession.MAX_STOPS]): "remove all" never loops for long. */
private const val MAX_STOPS_OFF = 16

/** Saving where the car stands while the GPS may still be finding it ([MegNavigator.saveHere]); one at a time. */
class PlaceSaver(
    private val navigator: () -> MegNavigator?,
    private val later: (String, dev.kuntal.cockpit.voice.core.Lang) -> Unit,
) {
    private var saving: dev.kuntal.cockpit.data.SaveWait? = null

    /** The GPS is still looking for the car: what came of it is said later. */
    val waiting: Boolean get() = saving != null

    /** Meg was closed or shut down: a place still waiting for a fix is not saved, and the GPS rests. */
    fun cancel() { saving?.cancel(); saving = null }

    /**
     * Where the car stands saved as Home or Work. Known at once (a fresh fix, a place there already, no map): her words now, null for
     * the planned "Done". Else "One moment" now, and what came of it later ([later]): saved, or why not; never a GPS figure.
     */
    fun save(e: Effect.SaveHere, lang: dev.kuntal.cockpit.voice.core.Lang): String? {
        val words = dev.kuntal.cockpit.voice.core.SaveHereReplies(lang)
        val n = navigator() ?: return words.say(dev.kuntal.cockpit.data.SaveHere.NotHere, e.kind)
        cancel()
        var now: dev.kuntal.cockpit.data.SaveHere? = null
        var asked = false
        val wait = n.saveHere(e.kind, e.replace) { a ->
            if (!asked) now = a else { saving = null; later(words.say(a, e.kind) ?: words.saved(e.kind), lang) }
        }
        asked = true
        now?.let { return words.say(it, e.kind) }
        if (wait.waiting) saving = wait
        return words.finding()
    }
}
