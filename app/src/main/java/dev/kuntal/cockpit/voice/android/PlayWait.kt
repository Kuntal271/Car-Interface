package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.data.PlayWatch
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * "Play" (backlog 23, team media): her "Playing." waits until music is really heard, at most [PlayWatch.LIMIT_MS]. A play with no
 * session to see goes out as a media key that may wake nothing; she used to say "Playing." to silence. Heard: the turn's own reply.
 * Silent: YouTube Music opens (the driver's music is there), or she says nothing started. Main thread; one wait at a time, and a new
 * turn ends it ([turnNow]).
 */
class PlayWait(
    private val main: Handler,
    private val ctx: Context,
    private val turnNow: () -> Int,
    /** Music heard: the turn's reply as planned. */
    private val found: (MapWait.Pending) -> Unit,
    /** Silence: she says [says] instead, and the turn ends. */
    private val missed: (heard: String, says: String, lang: Lang) -> Unit,
    private val sound: () -> Boolean = { musicOn(ctx) },
    /** The player says it plays though nothing sounds yet: it is loading, and YouTube Music does not open over it. */
    private val loading: () -> Boolean = { false },
) {
    private val launcher by lazy { TaskLauncher(ctx) }
    private var run = 0

    fun await(p: MapWait.Pending) {
        val mine = ++run
        val start = SystemClock.uptimeMillis()
        check(p, mine, start, 0L)
    }

    fun cancel() { run++ }

    private fun check(p: MapWait.Pending, mine: Int, start: Long, delayMs: Long) {
        main.postDelayed({
            if (mine == run && p.t == turnNow()) when (PlayWatch.at(SystemClock.uptimeMillis() - start, sound(), loading())) {
                PlayWatch.Step.Heard -> found(p)
                PlayWatch.Step.Silent -> missed(p.heard, p.also.then(silent(p.lang)), p.lang)
                PlayWatch.Step.Wait -> check(p, mine, start, PlayWatch.TICK_MS)
            }
        }, delayMs)
    }

    /** Nothing started: YouTube Music opens when it is there (only now, so two players never start at once), and she says what she did. */
    private fun silent(lang: Lang): String {
        val opened = launcher.isInstalled(TaskSpecs.YOUTUBE_MUSIC) && launcher.showApp(TaskSpecs.YOUTUBE_MUSIC)
        val en = lang == Lang.En
        return when {
            opened && en -> "Nothing started, so I opened YouTube Music."
            opened -> "Kuch nahi chala, isliye YouTube Music khol diya."
            en -> "Nothing started playing."
            else -> "Koi gaana shuru nahi hua."
        }
    }
}
