package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.voice.core.Replies

/**
 * The microphone was refused and the driver asked for Meg (qa-drive round 2, item 21). She used to say "Allow it once on the screen"
 * with nothing on the screen to allow it with. Now the screen offers it: Android's question when the app in front can still ask
 * ([MegHost.askMicrophone]), else Cockpit's page in Android's settings, where the microphone is switched on. What she says matches
 * what is on the screen.
 */
internal fun askForMicrophone(ctx: Context, host: MegHost?, r: Replies): String = when {
    host?.askMicrophone?.invoke() == true -> r.micAsked()
    openAppDetails(ctx) -> r.micInSettings()
    else -> r.needsPermission("the microphone")
}

/**
 * Android's own question for the microphone, over [a]: also the first time ever, since nothing asks at the start (PM, night round 4).
 * False when it would not show: Android stops asking after two refusals, and then answers no without a dialog. Its answer goes where
 * the first start's does ([MainActivity.onRequestPermissionsResult]).
 */
internal fun askMicOnScreen(a: Activity?): Boolean {
    if (a == null || ReadyAccess.refused(a, Manifest.permission.RECORD_AUDIO)) return false
    ReadyAccess.markAsked(a, listOf(Manifest.permission.RECORD_AUDIO))
    a.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MainActivity.REQ_MEG)
    return true
}

/** Cockpit's own page in Android's settings (Permissions, Microphone). False when it could not be opened. */
internal fun openAppDetails(ctx: Context): Boolean =
    AppStarts.start(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
