package dev.kuntal.cockpit

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.State
import androidx.lifecycle.Lifecycle
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FileParkedStore
import dev.kuntal.cockpit.data.MegMedia
import dev.kuntal.cockpit.data.Parking
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.GoogleNavSight
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.NavWatch
import dev.kuntal.cockpit.source.ScreenService
import dev.kuntal.cockpit.source.SpeedFeed
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.voice.android.MegCarHost
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegNavigator
import dev.kuntal.cockpit.voice.android.askMicOnScreen
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.ParkedHost
import java.io.File

/** What [CockpitHost] reads beside the shell's state. [goTo] opens a screen by name: true only when something really opened. */
internal class HostParts(
    val navigator: MegNavigator, val volume: SystemVolume, val data: () -> CockpitData, val live: State<VehicleUiState>,
    val speedGps: LocationFeed, val lifecycle: Lifecycle, val goTo: (String) -> Boolean,
    val recent: dev.kuntal.cockpit.data.RecentSearches? = null,
    /** The night colours are on now: the look on screen may be the one for after sunset. */
    val night: () -> Boolean = { false },
)

/**
 * Meg's host: what she may change and read inside the cockpit (docs/VOICE.md), while CockpitApp is composed. The car half is [car] and
 * where the car was left is [parking] (Meg finds that one by a cast, so it must stay on this class).
 *
 * She also asks while another app is in front, where nothing recomposes: a member here reads a store or a state object when asked,
 * never a value worked out in the composition.
 */
internal class CockpitHost(
    private val ctx: Context, private val settings: SettingsStore, private val shell: ShellState, private val acts: CockpitActs,
    private val parts: HostParts, car: CarHost, parking: ParkingHost,
) : MegHost, MegCarHost by car, ParkedHost by parking {
    private val volume get() = parts.volume
    private val data get() = parts.data()
    private val now get() = settings.flow.value

    override val navigator get() = parts.navigator
    // Google Maps' route from its navigation notification (team maps), or why she cannot see it in this build
    override val mapsSight get() = GoogleNavSight.of(ctx)
    override val themeNames get() = ThemeChoices.all.map { it.name }
    // the one on screen, which after sunset may not be the day's
    override val themeName get() = ThemeChoices.now(now, parts.night(), java.time.LocalDate.now()).name
    // "next theme" passes by "My picture" while no picture was chosen: it would look like a plain blue one
    override val themeRound: List<String> get() {
        val own = ThemeChoices.resolve(ThemeId(OwnLook.ID)).name
        return themeNames.filter { it != own || OwnPictures.has(ctx, PictureSlot.Screen) }
    }
    // true only once the store holds it: what she says follows what the screen will draw
    // [night]: the look after sunset (S26); by day a look chosen by name turns "each day" off, as on the Themes page.
    // After sunset with a look of its own, "switch to Starlite" means what is on screen: changing the day's look showed nothing until morning
    override fun setTheme(name: String, night: Boolean) = ThemeChoices.all.firstOrNull { it.name == name }?.let { t ->
        if (night || (parts.night() && now.themePlan.night != null)) {
            settings.update { it.copy(themePlan = it.themePlan.copy(night = t.id)) }; now.themePlan.night == t.id
        } else { settings.update { it.copy(theme = t.id, themePlan = it.themePlan.copy(daily = false)) }; now.theme == t.id }
    } ?: false
    override val screenPrefs get() = now.screenPrefs()
    override fun openScreen(screen: String) {
        shell.wake()
        shell.quick = false
        if (reversing && screen != "parking") { shell.opened = false; return }
        // "change the theme", "wake phrases": Settings on that page (CockpitApp's key() rebuilds it on the new page)
        val page = if (screen.startsWith("settings/")) SettingsPage.byKey(screen.substringAfter('/')) else null
        page?.takeIf { it in SettingsPage.pages(now.carData) }?.let(shell::askPage)
        shell.opened = parts.goTo(if (screen.startsWith("settings/")) "settings" else screen)
    }
    override val opened get() = shell.opened
    override val screen get() = ScreenService.hands
    override val volumeMax get() = volume.max
    override val volumeLevel get() = volume.stepFrom
    override val volumeMuted get() = volume.muted
    override fun setVolume(level: Int) = volume.set(level)          // Meg already speaks the unit's own scale (PlanContext.volumeMax)
    override fun stepVolume(step: Int) = volume.step(step)
    override fun mute(on: Boolean) = volume.setMuted(on)
    // only true when it reached a player: Meg must not say "Paused." to nobody (data/MegMedia.kt)
    override fun media(op: MediaOp): Boolean = MegMedia.media(data.media, op)
    override fun control(ctl: MediaCtl): Boolean = MegMedia.control(data.media, ctl)
    override fun playSearch(query: String, pkg: String): Boolean = MegMedia.playSearch(data.media, query, pkg)
    override val songs get() = parts.recent
    override val inFront get() = parts.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    override val onSplit get() = shell.screen == Dest.Split
    override val onMedia get() = inFront && shell.screen == Dest.Media
    // What Meg's chat is told about Cockpit itself: the screen in front and the settings (MegCar.kt, MegCockpit)
    override val cockpitScreen get() = now.let { st -> MegCockpit.screen(shell.screen.name, parts.live.value, data, st.speedUnit, st.tempUnit) }
    override val cockpitSettings get() = now.let { MegCockpit.settings(it, ThemeChoices.resolve(it.theme).name) }
    override fun cockpit(act: CockpitAct) = acts.run(act)
    override val lastRecord = acts.lastRecord
    override val keepArea = acts.keepArea
    override val soundFrom get() = soundFrom(data.media)
    override fun endMapsRoute() = NavWatch.endRoute()
    override val reversing get() = shell.rearViewStays()
    // the microphone refused before: Android's question again while it still asks, else (false) she opens the app's page in Settings
    override val askMicrophone = { askMicOnScreen(ctx as? Activity) }
    override val speedKmh get() = SpeedFeed.read(parts.live.value, parts.speedGps).kmh
    override val speedSource get() = SpeedFeed.read(parts.live.value, parts.speedGps).source
}

/** Where the car was left (item 10): the spot the vehicle core notes when a trip ends, and where the unit is now. */
internal fun parkingHost(ctx: Context) =
    ParkingHost.of(FileParkedStore(File(ctx.filesDir, Parking.FILE)), LocationFeed.of(ctx))
