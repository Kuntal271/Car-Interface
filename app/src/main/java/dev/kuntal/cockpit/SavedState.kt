package dev.kuntal.cockpit

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * What the shell saved for its return, marked with the build that saved it. Another build's is not read ([mine]): it may name a screen
 * this one no longer has (the invented radio, taken out in v51), and reading that name crashes the start after the update.
 */
internal object SavedState : Application.ActivityLifecycleCallbacks {
    const val BY = "savedBy"

    fun mine(saved: Bundle?): Bundle? = saved?.takeIf { it.getString(BY) == BuildConfig.BUILD }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = outState.putString(BY, BuildConfig.BUILD)
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
