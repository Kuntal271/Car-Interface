package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.voice.android.AppStarts
import dev.kuntal.cockpit.voice.android.Away
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings

/**
 * Starts the stock apps the dock and Home tiles point at. Vendor apps (radio, phone, camera, CarPlay / Android Auto) stay
 * untouched; this only fires an intent. Returns false when nothing on the device handles it, so the UI can say so.
 */
object AppLauncher {
    /** The notice when [launch] fails, naming the thing the driver tapped ("dash cam", not "camera"). */
    fun notFound(what: String): String = if (what == "eq") NO_SOUND_SETTINGS else "No ${name(what)} app found on this unit"

    private fun name(what: String) = when (what) {
        "dashcam", "camera" -> "dash cam"
        "media" -> "music"
        else -> what
    }

    /** The device has a phone to call with: some app takes a number. */
    fun hasPhone(ctx: Context): Boolean =
        runCatching { ctx.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:1")), 0) != null }.getOrDefault(false)

    fun launch(ctx: Context, what: String): Boolean {
        val intent = when (what) {
            "eq" -> return soundPanel(ctx)
            "maps" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS)
            "music", "media" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
            "phone" -> Intent(Intent.ACTION_DIAL)
            // the dash cam: one id everywhere (Home's Dash cam shortcut, the quick panel). "camera" is the old id stored in settings.
            // Video, not the still-photo camera: a dash cam app answers the video intent; the phone's selfie camera is not a dash cam.
            "dashcam", "camera" -> Intent(android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA)
            else -> return false           // radio and the unit's own apps need their package names (Settings, after the unit is inspected)
        }
        // not only "nothing handles it": a ROM can refuse an intent with a SecurityException (a camera behind a permission)
        return AppStarts.start(ctx, intent)
    }

    /** The notice for a failed [launch] that names the thing as the screen calls it ([nice]). */
    fun refused(what: String, nice: String): String = if (what == "eq") NO_SOUND_SETTINGS else "No $nice app found on this unit"

    /** When even the sound settings would not open. */
    const val NO_SOUND_SETTINGS = "This unit has no sound settings to open"
    const val EQ_REQUEST = 4207

    /**
     * The phone's or unit's own equaliser (night M5): "eq" fell through to "no such app" on every device. The panel is started for a
     * result, from the activity, because Android's stock panel closes at once without a calling package, which a new-task start never
     * has. Without an activity, or when nothing answers, the system's sound settings.
     */
    private fun soundPanel(ctx: Context): Boolean {
        val panel = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName)
        val act = generateSequence(ctx) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is Activity } as? Activity
        if (act != null && runCatching { act.startActivityForResult(panel, EQ_REQUEST) }.isSuccess) {
            Away.opened()
            return true
        }
        return AppStarts.start(ctx, Intent(Settings.ACTION_SOUND_SETTINGS))
    }
}
