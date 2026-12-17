package dev.kuntal.cockpit.data

/**
 * Meg's screen control switch as the Settings page sees it (ADR-0016), handed down by the composition root (ui/ does not reach the
 * accessibility service itself, as with the notification-access card). [enabled]: switched on in Android's Accessibility settings;
 * [openSettings]: opens them (false: no such page on this unit); [openRestricted]: Android 13+ only (null before), the app's info page where "Allow restricted
 * settings" ungreys the switch for a sideloaded app; [available]: false in the plain phone demo, which has no service to switch on.
 */
class ScreenAccess(
    val available: Boolean,
    val enabled: () -> Boolean,
    val openSettings: () -> Boolean,
    val openRestricted: (() -> Boolean)?,
)
