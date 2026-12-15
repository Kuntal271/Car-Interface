package dev.kuntal.cockpit.ui.shell

import android.content.Context
import android.content.Intent

/**
 * Starts the stock apps the dock and Home tiles point at. Vendor apps (radio, phone, camera, CarPlay / Android Auto) stay
 * untouched; this only fires an intent. Returns false when nothing on the device handles it, so the UI can say so.
 */
object AppLauncher {
    /** The notice when [launch] fails, naming the thing the driver tapped ("dash cam", not "camera"). */
    fun notFound(what: String): String = "No ${name(what)} app found on this unit"

    private fun name(what: String) = when (what) {
        "dashcam", "camera" -> "dash cam"
        "media" -> "music"
        else -> what
    }

    fun launch(ctx: Context, what: String): Boolean {
        val intent = when (what) {
            "maps" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS)
            "music", "media" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
            "phone" -> Intent(Intent.ACTION_DIAL)
            // the dash cam: one id everywhere (Home's Dash cam shortcut, the quick panel). "camera" is the old id stored in settings.
            // Video, not the still-photo camera: a dash cam app answers the video intent; the phone's selfie camera is not a dash cam.
            "dashcam", "camera" -> Intent(android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA)
            else -> return false           // radio and the unit's own apps need their package names (Settings, after the unit is inspected)
        }
        // not only "nothing handles it": a ROM can refuse an intent with a SecurityException (a camera behind a permission)
        return try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
    }
}
