package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore

/** How a hand-off to another app went, so Meg can say the truth. */
enum class Handoff { Done, NeedsTap, NoApp }

/**
 * Hands tasks to the apps that own them (docs/VOICE.md 4.7): Google Maps for navigation, the paired phone for calls, YouTube Music
 * for songs. Each call fires one intent and never waits for the other app.
 */
class TaskLauncher(private val ctx: Context) {

    /** Opens [url] in [pkg] (Maps), then in whatever handles it, then [fallback]. Maps opens already navigating from the current fix. */
    fun openUrl(url: String, pkg: String?, fallback: String?): Handoff {
        if (pkg != null && start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))) return Handoff.Done
        if (fallback != null && start(Intent(Intent.ACTION_VIEW, Uri.parse(fallback)))) return Handoff.Done
        return if (start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) Handoff.Done else Handoff.NoApp
    }

    /**
     * Places the call through the paired phone. With CALL_PHONE granted it dials straight away; without it the dialer opens with the
     * number filled in and needs one tap (Meg says so).
     */
    fun call(telUri: String): Handoff {
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        if (granted && start(Intent(Intent.ACTION_CALL, Uri.parse(telUri)))) return Handoff.Done
        return if (start(Intent(Intent.ACTION_DIAL, Uri.parse(telUri)))) Handoff.NeedsTap else Handoff.NoApp
    }

    /**
     * Asks the music app to find and play [query] (the play-from-search intent that voice assistants use). YouTube Music starts the
     * best match on its own. When the app is missing, its web search opens instead.
     */
    fun playFromSearch(query: String, pkg: String): Handoff {
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (start(Intent(search).setPackage(pkg))) return Handoff.Done
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(query)))
        return if (start(web)) Handoff.NeedsTap else Handoff.NoApp
    }

    private fun start(i: Intent): Boolean = try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
}
