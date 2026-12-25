package dev.kuntal.cockpit.voice.core

/** What the driver can have the cockpit itself do, by voice: everything the quick panel, Drive, the map and Trips have a control for. */
sealed interface CockpitAct {
    /** An absolute [level] in percent, or a relative [step] when [level] is null. The cockpit's own screen, as the panel's slider. */
    data class Brightness(val level: Int? = null, val step: Int = 0) : CockpitAct
    /** Android's own brightness again (its automatic one, where the unit has it). */
    data object BrightnessAuto : CockpitAct
    /** The night colours on or off now, as the panel's Night tile (when they come on by themselves is a setting). */
    data class Night(val on: Boolean) : CockpitAct
    /** The standby clock on (screen "off") or away. */
    data class Standby(val on: Boolean) : CockpitAct
    data class QuickPanel(val open: Boolean) : CockpitAct
    /** Drive's face: cluster, boost or cruise, or [NEXT] for the one after the face showing. */
    data class DriveView(val view: String) : CockpitAct
    /** Zoom of the cockpit's own map: +1 in, -1 out. */
    data class MapZoom(val by: Int) : CockpitAct
    data object MapRecentre : CockpitAct
    /** The whole route on the map at once ("show me the whole route", "poora rasta dikhao"); following comes back by itself. */
    data object MapWhole : CockpitAct
    /** "Save this map area", "is area ka map download karo": the map around here kept for use without signal (team maps builds it). */
    data object KeepArea : CockpitAct
    /** Traffic on the cockpit's own map, shown or hidden (team maps builds it). */
    data class Traffic(val on: Boolean) : CockpitAct
    /** The spoken turns of the cockpit's own map. */
    data class MapVoice(val on: Boolean) : CockpitAct
    data class ExportTrips(val all: Boolean) : CockpitAct
    data object DeleteLastTrip : CockpitAct
    data object DeleteLastFill : CockpitAct
    /**
     * The trip or fill-up she asked about, by its id, once the driver said yes (team meg). A drive saved or a fill logged between her
     * question and the yes is newer, so "the last one" at the yes would be the wrong record (qa-monkey round 2, finding 12).
     */
    data class DeleteRecord(val fill: Boolean, val id: Long) : CockpitAct
    /** The unit's own camera apps: "dashcam", "camera" (the rear view). */
    data class Camera(val what: String) : CockpitAct
    /** Wi-Fi, Bluetooth or the hotspot on or off, or its page of Android's settings when [on] is null. */
    data class Radio(val which: RadioKind, val on: Boolean? = null) : CockpitAct
    /** Android's own settings. */
    data object SystemSettings : CockpitAct
    /** The warning, notice or call card on screen now. */
    data object Dismiss : CockpitAct
    /** Closes the cockpit's [screen] ([Screens] key) when it is the one showing. */
    data class CloseScreen(val screen: String) : CockpitAct
    /** One step back, as the BACK key. */
    data object Back : CockpitAct
    /** Everything open over the screen away, and Home. */
    data object Clear : CockpitAct

    enum class RadioKind { Wifi, Bluetooth, Hotspot }

    companion object {
        const val NEXT = "next"
        /** A zoom to the end of the map's scale. */
        const val ALL_THE_WAY = 30
    }

    /** Whether the act changes nothing the driver can get back: she asks first. */
    val asksFirst: Boolean get() = this == DeleteLastTrip || this == DeleteLastFill

    /** Whether the driver asked to see something: with Cockpit behind another app it then comes to the front. */
    val shows: Boolean
        get() = when (this) {
            is DriveView, is MapZoom, MapRecentre, MapWhole, is ExportTrips, is Standby -> true
            is QuickPanel -> open
            else -> false
        }

    /** Whether it takes the screen in front away: not while the car is in reverse and that screen is the rear view. */
    val leavesScreen: Boolean
        get() = when (this) {
            is DriveView, is MapZoom, MapRecentre, is CloseScreen, Back, Clear -> true
            is Standby -> on
            else -> false
        }
}

/** What came of a [CockpitAct], so she says what happened and nothing else. */
sealed interface CockpitDid {
    /** Done; [value] is the new figure where there is one (brightness in percent). */
    data class Done(val value: Int? = null) : CockpitDid
    /** It was so already. */
    data object Already : CockpitDid
    /** Android keeps this one for its own page, which is open now. */
    data object PageOpened : CockpitDid
    /** There is nothing to do it to (no trip, no warning on screen). */
    data object Nothing : CockpitDid
    /** This unit or this build cannot: no such app, no such screen. */
    data object NotHere : CockpitDid
    /** Android keeps Cockpit, behind another app, from opening it: it is on the unit, and nothing appeared. */
    data object Blocked : CockpitDid
    /** The car is in reverse: the rear view stays, as it does for BACK and HOME. */
    data object InReverse : CockpitDid
}

/** What the driver wants closed. */
sealed interface CloseWhat {
    /** "Close this", "close the app", "close the pop-up": whatever is over the cockpit. */
    data object This : CloseWhat
    /** "Close everything", "sab band karo". */
    data object Everything : CloseWhat
    /** "Go back". */
    data object Back : CloseWhat
    /** Cockpit itself: it is the home screen and stays. */
    data object Cockpit : CloseWhat
    /** A screen of the cockpit by its [Screens] key: "close settings". */
    data class Screen(val key: String) : CloseWhat
    /** An installed app by name. [exact]: said in a way that also fits other things ("turn off X"), so only an app of that very name. */
    data class App(val name: String, val exact: Boolean = false) : CloseWhat
}
