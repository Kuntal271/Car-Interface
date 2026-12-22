package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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

/** Cockpit's own page in Android's settings (Permissions, Microphone). False when it could not be opened. */
internal fun openAppDetails(ctx: Context): Boolean = runCatching {
    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    ctx.startActivity(i)
}.isSuccess
