package dev.kuntal.cockpit.source

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Bundle
import android.os.Process
import org.robolectric.Shadows.shadowOf
import java.lang.reflect.Proxy

/**
 * What real players put in their platform media session, as test fixtures. No personal data. Sources (docs/teams/media-daily.md):
 * a YouTube Music capture on Android 16 (github.com/Osasuwu/like-current-song/issues/93) [obs], a Spotify `dumpsys media_session`
 * [obs], media3's MediaSessionLegacyStub / LegacyConversions and the PlaybackState reference [doc]; the rest is marked [inf].
 */
object YtmFixtures {
    const val YTM = "com.google.android.apps.youtube.music"
    const val SPOTIFY = "com.spotify.music"

    /** [obs] YouTube Music's transport, plus seek / queue / search [inf] (its notification seeks; Assistant plays from search). */
    const val YTM_ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
        PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or PlaybackState.ACTION_SET_RATING or
        PlaybackState.ACTION_PLAY_FROM_SEARCH

    /** [obs] Spotify's dump: actions=2368383 (no rating, no search, no queue item), active item id -1. */
    const val SPOTIFY_ACTIONS = 2_368_383L

    /** [inf] An ad: play and pause only (no skip, no seek, no thumbs). */
    const val AD_ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE

    /** [obs] A song: title, artist, album, album artist, duration in ms, the cover as ALBUM_ART, the liked rating. No media id. */
    fun song(title: String = "Kesariya", artist: String = "Pritam, Arijit Singh", durationMs: Long = 268_608, art: Bitmap? = cover()) =
        MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Brahmastra").putString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST, "Pritam")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            .putLong("com.google.android.youtube.MEDIA_METADATA_VIDEO_WIDTH_PX", 1280)
            .apply { if (art != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art) }
            .build()

    /** [obs] A music video upload: no album and no duration. */
    fun video(title: String = "Tum Hi Ho (Official Video)") =
        MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "T-Series").build()

    /** [inf] An ad: a short "Advertisement" with the compat library's ad flag (also tested without it). */
    fun ad(flagged: Boolean = true) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, "Advertisement").putString(MediaMetadata.METADATA_KEY_ARTIST, "")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, 15_000)
        .apply { if (flagged) putLong("android.media.metadata.ADVERTISEMENT", 1) }
        .build()

    /** [doc] A live stream as media3 writes it: duration -1 (TIME_UNSET); no cover. */
    fun live(title: String = "Radio Mirchi 98.3") = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Live")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, -1).build()

    /** [obs] Spotify: a media id like spotify:track:<id>. */
    fun spotifySong(title: String = "Raabta") = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Arijit Singh")
        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "spotify:track:0000000000000000000000")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, 243_000).build()

    fun cover(): Bitmap = Bitmap.createBitmap(544, 544, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF7A3B2E.toInt()) }

    /** [obs] YouTube Music's thumbs as custom actions; the up one is a toggle whose label reads "Undo like" once liked. */
    fun thumbs(liked: Boolean = false) = listOf(
        PlaybackState.CustomAction.Builder("thumbs_up_action", if (liked) "Undo like" else "Like", android.R.drawable.star_on).build(),
        PlaybackState.CustomAction.Builder("thumbs_down_action", "Dislike", android.R.drawable.star_off).build(),
    )

    fun state(
        state: Int = PlaybackState.STATE_PLAYING, posMs: Long = 74_000, actions: Long = YTM_ACTIONS,
        custom: List<PlaybackState.CustomAction> = thumbs(), activeItem: Long = MediaSession.QueueItem.UNKNOWN_ID.toLong(),
        error: Pair<Int, String>? = null, speed: Float = if (state == PlaybackState.STATE_PLAYING) 1f else 0f,
    ): PlaybackState = PlaybackState.Builder().setState(state, posMs, speed).setActions(actions).setActiveQueueItemId(activeItem)
        .apply { custom.forEach { addCustomAction(it) } }
        .apply { error?.let { (_, msg) -> setErrorMessage(msg) } }      // the platform state carries the message; the code is compat-only
        .build()

    /** [obs] YouTube Music's queue: rows with a title and subtitle and no media id; the current one is named by its queue id. */
    fun ytmQueue() = listOf(
        "Tum Hi Ho" to "Arijit Singh", "Kesariya" to "Pritam, Arijit Singh", "Raabta" to "Arijit Singh", "Channa Mereya" to "Arijit Singh",
    ).mapIndexed { i, (t, a) -> MediaSession.QueueItem(android.media.MediaDescription.Builder().setTitle(t).setSubtitle(a).build(), i.toLong()) }

    /** Installs [pkg] with its launcher label, so the source can name the player app as the phone does. */
    fun install(ctx: Context, pkg: String, label: String) {
        val info = android.content.pm.PackageInfo().apply {
            packageName = pkg
            applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
        }
        shadowOf(ctx.packageManager).installPackage(info)
        // with its launcher entry, or no app counts it as installed (getLaunchIntentForPackage)
        val main = android.content.ComponentName(pkg, "$pkg.Main")
        shadowOf(ctx.packageManager).addActivityIfNotPresent(main)
        shadowOf(ctx.packageManager).addIntentFilterForActivity(
            main, android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply { addCategory(android.content.Intent.CATEGORY_LAUNCHER) },
        )
    }

    /** [doc] Signed out, as Android Automotive documents it: STATE_ERROR, ERROR_CODE_AUTHENTICATION_EXPIRED, a sign-in message. */
    fun signedOut() = state(PlaybackState.STATE_ERROR, 0, actions = 0, custom = emptyList(), error = 3 to "Sign in to YouTube Music")

    /** [doc] media3's live stream: PLAYING at speed 0, position unknown (-1), and no ACTION_SEEK_TO. */
    fun liveState() = state(posMs = PlaybackState.PLAYBACK_POSITION_UNKNOWN, speed = 0f, actions = YTM_ACTIONS and PlaybackState.ACTION_SEEK_TO.inv())
}

/**
 * A player's session: a real MediaController over a fake session binder that records the calls it receives and answers the
 * rating type a player declares (YouTube Music: thumbs, [obs]).
 */
class FakePlayer(val controller: MediaController, val calls: MutableList<Pair<String, List<Any?>>>) {
    fun sent(name: String) = calls.filter { it.first == name }
    val transport get() = calls.map { it.first }.filter { it in TRANSPORT }

    companion object {
        private val TRANSPORT = setOf("play", "pause", "next", "previous", "seekTo", "skipToQueueItem", "playFromSearch", "rate", "sendCustomAction")

        fun of(ctx: Context, pkg: String, meta: MediaMetadata?, state: PlaybackState?, ratingType: Int = Rating.RATING_THUMB_UP_DOWN): FakePlayer {
            val calls = mutableListOf<Pair<String, List<Any?>>>()
            val iface = Class.forName("android.media.session.ISessionController")
            val binder = Binder()
            val session = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { self, m, args ->
                when (m.name) {
                    "asBinder" -> binder
                    "equals" -> self === args?.get(0)
                    "hashCode" -> System.identityHashCode(self)
                    "toString" -> "FakeSession($pkg)"
                    "getRatingType" -> ratingType
                    else -> { calls += m.name to args.orEmpty().toList(); defaultOf(m.returnType) }
                }
            }
            val ctor = MediaSession.Token::class.java.declaredConstructors.first { c -> c.parameterTypes.any { it == iface } }
            ctor.isAccessible = true
            val token = ctor.newInstance(*ctor.parameterTypes.map { if (it == iface) session else Process.myUid() }.toTypedArray()) as MediaSession.Token
            val c = MediaController(ctx, token)
            shadowOf(c).setPackageName(pkg)
            shadowOf(c).setRatingType(ratingType)
            meta?.let { shadowOf(c).setMetadata(it) }
            state?.let { shadowOf(c).setPlaybackState(it) }
            return FakePlayer(c, calls)
        }

        private fun defaultOf(t: Class<*>): Any? = when (t) {
            java.lang.Boolean.TYPE -> false; Integer.TYPE -> 0; java.lang.Long.TYPE -> 0L; java.lang.Float.TYPE -> 0f; else -> null
        }
    }
}

/** The bundle a custom action was sent with (shuffle / repeat carry their mode in it). */
fun List<Any?>.bundle(): Bundle? = filterIsInstance<Bundle>().firstOrNull()
