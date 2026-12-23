package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.shell.Dest

/** What each Home tile, shortcut and reading looks like and does (Settings > Home chooses which ones are shown). */
object HomeParts {
    fun tileIcon(t: HomeTile): Ic = when (t) {
        HomeTile.Maps -> Ic.Nav
        HomeTile.Radio -> Ic.Radio
        HomeTile.Climate -> Ic.Snow
        HomeTile.Service -> Ic.Calendar
        HomeTile.Mileage -> Ic.Fuel
        HomeTile.LastTrip -> Ic.Route
        HomeTile.SideBySide -> Ic.Split
        HomeTile.DriveScore -> Ic.Gauge
    }

    fun tileLabel(t: HomeTile): String = t.label           // the value line says "FM": "Radio · FM" above it said it twice

    /**
     * Maps goes where the dock's Maps goes. Radio takes the same path as Media > Radio and Meg's "radio": the demo radio with [demo]
     * data on, else the unit's radio app.
     */
    fun tileAction(t: HomeTile, demo: Boolean): HomeAction = when (t) {
        HomeTile.Maps -> HomeAction.Go(Dest.Maps)
        // no radio app can be started on a real unit yet (AppLauncher knows no radio package): the tile says so and its tap offers
        // Settings > Home to put something else there, instead of a refusal
        HomeTile.Radio -> if (demo) HomeAction.Go(Dest.RadioDemo) else HomeAction.Edit
        HomeTile.Climate -> HomeAction.Go(Dest.Car)
        HomeTile.Service -> HomeAction.Go(Dest.Diagnostics)
        HomeTile.Mileage, HomeTile.LastTrip, HomeTile.DriveScore -> HomeAction.Go(Dest.Trips)
        HomeTile.SideBySide -> HomeAction.Go(Dest.Apps)      // HomeScreen opens the saved pair through onSplitPair when it has one
    }

    /** Without [car] data the Diagnostics shortcut is the service dates: the same icon as the Service tile. */
    fun linkIcon(l: HomeLink, car: Boolean): Ic = if (!car && l == HomeLink.Diagnose) Ic.Calendar else linkIcon(l)

    /** Every shortcut has its icon (a table: one line each; HomeShortcutIdsTest checks that none is missing). */
    fun linkIcon(l: HomeLink): Ic = LINK_ICONS.getValue(l)

    private val LINK_ICONS = mapOf(
        HomeLink.Trips to Ic.Route,
        HomeLink.Parking to Ic.Park,
        HomeLink.Diagnose to Ic.Pulse,
        HomeLink.Sound to Ic.Eq,
        HomeLink.DashCam to Ic.Camera,
        HomeLink.Car to Ic.Car,
        HomeLink.Media to Ic.Music,
        HomeLink.Drive to Ic.Gauge,
        HomeLink.Apps to Ic.Grid,
        HomeLink.Settings to Ic.Sliders,
        HomeLink.SideBySide to Ic.Split,
        HomeLink.Phone to Ic.Phone,
        HomeLink.GoHome to Ic.Home,
        HomeLink.GoWork to Ic.Flag,
    )

    fun linkAction(l: HomeLink): HomeAction = LINK_ACTIONS.getValue(l)

    private val LINK_ACTIONS = mapOf(
        HomeLink.Trips to HomeAction.Go(Dest.Trips),
        HomeLink.Parking to HomeAction.Go(Dest.Parking),
        HomeLink.Diagnose to HomeAction.Go(Dest.Diagnostics),
        HomeLink.Sound to HomeAction.Go(Dest.Sound),
        HomeLink.DashCam to HomeAction.Launch("dashcam"),
        HomeLink.Car to HomeAction.Go(Dest.Car),
        HomeLink.Media to HomeAction.Go(Dest.Media),
        HomeLink.Drive to HomeAction.Go(Dest.Drive),
        HomeLink.Apps to HomeAction.Go(Dest.Apps),
        HomeLink.Settings to HomeAction.Go(Dest.Settings),
        HomeLink.SideBySide to HomeAction.Go(Dest.Apps),
        HomeLink.Phone to HomeAction.Go(Dest.Phone),
        HomeLink.GoHome to HomeAction.Drive(work = false),
        HomeLink.GoWork to HomeAction.Drive(work = true),
    )

    /** The saved side-by-side pair when both apps are installed ([apps]), else null: the caller then opens Apps to pick one. */
    fun splitPair(apps: List<AppEntry>, left: String, right: String): Pair<AppEntry, AppEntry>? {
        val l = apps.firstOrNull { it.pkg == left } ?: return null
        val r = apps.firstOrNull { it.pkg == right } ?: return null
        return l to r
    }

    /** Home's header in Cockpit Lite, which knows the GPS and no engine. */
    fun gpsText(link: Link): String = if (link == Link.Connected) "GPS" else "No GPS yet"

    /**
     * Cockpit Lite's Home header: a quiet greeting for the hour (0 to 23). The Speed and Trip A cards right under it already say
     * whether there is a GPS fix and how far the trip is; the header used to repeat both.
     */
    fun greeting(hour: Int): String = when (hour) {
        in MORNING -> "Good morning"
        in AFTERNOON -> "Good afternoon"
        in EVENING -> "Good evening"
        else -> "Drive safe tonight"
    }

    private val MORNING = 5..11
    private val AFTERNOON = 12..16
    private val EVENING = 17..22

    /** Home's header: "Engine off" only from a live reading of a stopped engine, never from missing data. */
    fun engineText(link: Link, rpm: Double?): String = when {
        link == Link.Connecting || link == Link.Lost -> "Not connected"
        link == Link.Off || rpm == null -> "No OBD data"
        rpm > ENGINE_ON_RPM -> "Engine on"
        else -> "Engine off"
    }

    private const val ENGINE_ON_RPM = 400.0

    fun vitalIcon(v: HomeVital): Ic = when (v) {
        HomeVital.Coolant, HomeVital.Oil -> Ic.Thermo
        HomeVital.EngineLoad -> Ic.Pulse
        HomeVital.Battery -> Ic.Batt
        HomeVital.Intake -> Ic.Fan
        HomeVital.Outside -> Ic.Sun
    }
}
