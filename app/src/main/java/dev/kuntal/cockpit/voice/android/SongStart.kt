package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.data.SongWatch

/**
 * "Play Kesariya" when YouTube Music has to open its own screen for it (it is not the player yet, or does not take a search quietly):
 * the app starts the song full screen, and Cockpit comes back over it as soon as the song plays, so the music goes on behind Cockpit's
 * own Media screen. It used to open as a pop-up over everything Cockpit shows, Meg included. Main thread.
 */
class SongStart(
    private val ctx: Context,
    private val main: Handler,
    private val launcher: TaskLauncher,
    /** Whether music is playing now, from any app. */
    private val sound: () -> Boolean = { musicOn(ctx) },
) {
    private var run = 0                 // bumped by a new song and by [cancel]: the older one's watch ends

    /**
     * Starts [query] in [pkg], and calls [back] once it plays. Without the right to come back by itself (UiStarts.fromBehind) Cockpit
     * stays behind until the driver opens it; the shell then offers that access, once.
     */
    fun play(query: String, pkg: String, back: () -> Unit): Handoff {
        cancel()
        val before = sound()
        val h = launcher.playFromSearch(query, pkg)
        if (h != Handoff.Done) return h
        if (UiStarts.fromBehind(ctx)) watch(SongWatch(before), SystemClock.uptimeMillis(), run, back) else UiStarts.blocked.value = true
        return h
    }

    /** The driver asked for something else on the screen: Cockpit does not come back over it. */
    fun cancel() { run++ }

    private fun watch(song: SongWatch, start: Long, mine: Int, back: () -> Unit) {
        main.postDelayed({
            if (mine == run) when (song.at(SystemClock.uptimeMillis() - start, sound())) {
                SongWatch.Step.Wait -> watch(song, start, mine, back)
                SongWatch.Step.ComeBack -> back()
                SongWatch.Step.GiveUp -> Unit
            }
        }, TICK_MS)
    }

    private companion object { const val TICK_MS = 250L }
}

/**
 * Some app is playing music. Asked of the players rather than AudioManager.isMusicActive, which also counts Meg's own voice and the
 * map's prompts.
 */
internal fun musicOn(ctx: Context): Boolean = runCatching {
    ctx.getSystemService(AudioManager::class.java).activePlaybackConfigurations.any {
        it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.usage == AudioAttributes.USAGE_UNKNOWN
    }
}.getOrDefault(false)
