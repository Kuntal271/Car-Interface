package dev.kuntal.cockpit.testing

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import org.robolectric.Shadows.shadowOf

/**
 * The driver's "no" to Android's last question, the way Android hands it over. Calling onRequestPermissionsResult alone leaves the
 * activity believing its question is still open, and it then drops the next one.
 */
fun Activity.answerNo() {
    val asked = checkNotNull(shadowOf(this).lastRequestedPermission) { "nothing was asked" }
    val answer = Intent()
        .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES", asked.requestedPermissions)
        .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS", IntArray(asked.requestedPermissions.size) { PackageManager.PERMISSION_DENIED })
    shadowOf(this).internalCallDispatchActivityResult("@android:requestPermissions:", asked.requestCode, Activity.RESULT_OK, answer)
}
