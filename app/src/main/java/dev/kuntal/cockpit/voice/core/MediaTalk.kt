package dev.kuntal.cockpit.voice.core

/** What the driver asked about the music: what plays, which app, how much is left, what comes next, who sings it. */
enum class MediaAsk { What, App, Left, Next, Artist }

/** Why there is no track to talk about, or that there is one. */
enum class PlayerStatus {
    /** A player shared its session: the fields of [PlayingFacts] are the real player's. */
    Known,
    /** The labelled demo player (Demo data on, no session source): she says it is the demo. */
    Demo,
    /** No player has shared a session: nothing plays, or the music app is closed. */
    NoPlayer,
    /** Android has not given the app notification access, so it cannot see the player. */
    NoAccess,
    /** This build cannot see other apps' players at all (the phone demo without the listener). */
    Unavailable,
}

/**
 * What is playing, as plain values for Meg (no Android types): built by the app from the player's own session
 * (data/MediaFacts.kt). [positionSec] and [durationSec] are 0 when unknown (a live stream has no length); [next] is the next row
 * of the player's queue, when it shares one.
 */
data class PlayingFacts(
    val status: PlayerStatus,
    val title: String = "",
    val artist: String = "",
    val app: String? = null,
    val playing: Boolean = false,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val next: String? = null,
    val nextArtist: String? = null,
    val ad: Boolean = false,
    val album: String = "",
    /** The player stopped on an error of its own ("No connection"). */
    val failed: Boolean = false,
) {
    val hasTrack: Boolean get() = (status == PlayerStatus.Known || status == PlayerStatus.Demo) && title.isNotBlank()
    /** Seconds left, or null for a stream without a length. */
    val leftSec: Int? get() = durationSec.takeIf { it > 0 }?.let { (it - positionSec).coerceAtLeast(0) }

    /**
     * The one line her chat model gets: "Kesariya by Arijit Singh on YouTube Music, 1:14 of 4:28, paused; next: Raabta by Arijit
     * Singh". Without a track: why not, so the model never guesses a song.
     */
    fun line(): String = when {
        hasTrack -> buildString {
            append(title)
            if (artist.isNotBlank()) append(" by ").append(artist)
            if (ad) append(" (an ad)")
            append(" on ").append(if (status == PlayerStatus.Demo) "the demo player" else app ?: "the music app")
            if (durationSec > 0) append(", ").append(clock(positionSec)).append(" of ").append(clock(durationSec)) else append(", live")
            if (!playing) append(", paused")
            next?.let { n -> append("; next: ").append(n); nextArtist?.takeIf { it.isNotBlank() }?.let { append(" by ").append(it) } }
        }
        status == PlayerStatus.NoAccess -> "unknown: the app has no notification access, so it cannot see the player"
        status == PlayerStatus.Unavailable -> "unknown: this build cannot see other apps' players"
        else -> "nothing: no player has a track"
    }

    companion object {
        fun clock(sec: Int) = dev.kuntal.cockpit.data.MediaFmt.clock(sec)
    }
}

/**
 * "What's playing", "which app is this", "how much of this song is left", "what's next", "who sings this", in English, Hinglish and
 * Devanagari as speech recognition hands them over (normalised: lower case, apostrophes as spaces, fillers gone). Answered offline,
 * from [PlayingFacts]; never a guess.
 */
object MediaPhrases {
    fun parse(s: String): MegCommand? {
        val t = s.removePrefix("meg ").trim()
        val ask = when (t) {
            in WHAT -> MediaAsk.What
            in APP -> MediaAsk.App
            in LEFT -> MediaAsk.Left
            in NEXT -> MediaAsk.Next
            in ARTIST -> MediaAsk.Artist
            else -> null
        }
        return ask?.let { MegCommand.MediaQuery(it) }
    }

    private val WHAT = setOf(
        "what s playing", "what is playing", "what s playing now", "what is playing now", "what song is this", "what song is playing",
        "which song is this", "which song is playing", "what s this song", "what is this song", "what s the song", "name of this song",
        "what am i listening to", "song name", "song kaunsa hai", "kaunsa gaana hai", "kaun sa gaana hai",
        "kaunsa gana hai", "kaun sa gana hai", "ye kaunsa gaana hai", "yeh kaunsa gaana hai", "ye kaun sa gaana hai", "gaana kaunsa hai",
        "kya chal raha hai", "kya baj raha hai", "kaunsa song hai", "ye kaunsa song hai", "gaane ka naam kya hai", "गाना कौन सा है",
        "ये कौन सा गाना है", "क्या बज रहा है",
    )
    private val APP = setOf(
        "which app is this", "which app is playing", "what app is this", "what app is playing", "which app is playing this",
        "where is this playing from", "where is the music coming from", "which player is this", "what s playing this",
        "kaunsa app hai", "kaun sa app hai", "ye kaunsa app hai", "kis app se chal raha hai", "kis app mein chal raha hai",
        "kis app pe chal raha hai", "gaana kis app se chal raha hai", "कौन सा ऐप है",
    )
    private val LEFT = setOf(
        "how much of this song is left", "how much of the song is left", "how long is this song",
        "how much time is left in this song", "how long till this song ends", "when does this song end",
        "how many minutes left in this song", "gaana kitna baaki hai",
        "gaane mein kitna baaki hai", "song kitna baaki hai", "gaana kab khatam hoga", "गाना कितना बाकी है",
    )
    private val NEXT = setOf(
        "what s next", "what is next", "what s the next song", "what is the next song", "which song is next", "what song is next",
        "what s playing next", "what is playing next", "what s coming up", "what comes next", "next song kaunsa hai", "agla gaana kaunsa hai",
        "agla gaana kya hai", "agla song kaunsa hai", "iske baad kaunsa gaana hai", "iske baad kya hai", "अगला गाना कौन सा है",
    )
    private val ARTIST = setOf(
        "who sings this", "who is singing", "who s singing", "who s the singer", "who is the singer", "who sang this",
        "which artist is this", "who is the artist", "who s the artist", "singer kaun hai", "ye kisne gaaya hai", "kisne gaaya hai",
        "kaun gaa raha hai", "gaana kisne gaaya", "singer ka naam", "ये किसने गाया है", "गायक कौन है",
    )
}

/** What she says about the music, in the turn's language. Without a track she says why, plainly, and never guesses one. */
class MediaReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun answer(ask: MediaAsk, f: PlayingFacts?): String {
        if (f == null || !f.hasTrack) return none(f?.status ?: PlayerStatus.NoPlayer)
        val src = if (f.status == PlayerStatus.Demo) t("the demo player", "demo player") else f.app ?: t("the music app", "music app")
        return when (ask) {
            MediaAsk.What -> what(f, src)
            MediaAsk.App -> t("It's playing on $src${paused(f)}.", "$src pe chal raha hai${paused(f)}.")
            MediaAsk.Artist -> artist(f, src)
            MediaAsk.Left -> f.leftSec?.let { t("${span(it)} left.", "${span(it)} baaki hai.") }
                ?: t("It's a live stream, so there's no end to it.", "Yeh live stream hai, iska koi end nahi.")
            MediaAsk.Next -> next(f, src)
        }
    }

    private fun artist(f: PlayingFacts, src: String) = f.artist.takeIf { it.isNotBlank() }?.let { t("That's $it.", "Yeh $it ka hai.") }
        ?: t("${src.cap()} doesn't say who sings it.", "$src singer ka naam nahi bata raha.")

    private fun paused(f: PlayingFacts) = if (f.playing) "" else t(", paused", ", ruka hua")

    private fun what(f: PlayingFacts, src: String): String {
        if (f.ad) return t("An ad, on $src.", "$src pe ad chal raha hai.")
        val by = f.artist.takeIf { it.isNotBlank() }
        return t("${f.title}${by?.let { " by $it" }.orEmpty()}, on $src${paused(f)}.", "${f.title}${by?.let { ", $it" }.orEmpty()}, $src pe${paused(f)}.")
    }

    private fun next(f: PlayingFacts, src: String): String {
        val n = f.next ?: return t("${src.cap()} doesn't share what's next.", "$src agla gaana nahi bata raha.")
        val nb = f.nextArtist?.takeIf { it.isNotBlank() }?.let { t(" by $it", ", $it") }.orEmpty()
        return t("Next is $n$nb.", "Agla gaana $n$nb hai.")
    }

    private fun none(s: PlayerStatus) = when (s) {
        PlayerStatus.NoAccess -> t(
            "I can't see the player yet: Cockpit needs notification access. The Media screen has the button.",
            "Player abhi dikh nahi raha: Cockpit ko notification access chahiye. Media screen pe button hai.",
        )
        PlayerStatus.Unavailable -> t(
            "This version of Cockpit can't see what other apps play.",
            "Cockpit ka yeh version doosre apps ka gaana nahi dekh sakta.",
        )
        else -> t("Nothing is playing right now.", "Abhi kuch nahi chal raha.")
    }

    /** "2 minutes 5 seconds", "45 seconds", "1 minute"; from an hour up "1 hour 31 minutes", without seconds. */
    private fun span(sec: Int): String {
        if (sec >= SEC_PER_HOUR) return hours(sec)
        val m = sec / SEC_PER_MIN; val s = sec % SEC_PER_MIN
        val min = if (m == 1) t("1 minute", "1 minute") else t("$m minutes", "$m minute")
        val secs = if (s == 1) t("1 second", "1 second") else t("$s seconds", "$s second")
        return when { m == 0 -> secs; s == 0 -> min; else -> "$min $secs" }
    }

    private fun hours(sec: Int): String {
        val h = sec / SEC_PER_HOUR; val m = sec % SEC_PER_HOUR / SEC_PER_MIN
        val hrs = if (h == 1) t("1 hour", "1 ghanta") else t("$h hours", "$h ghante")
        val min = if (m == 1) t("1 minute", "1 minute") else t("$m minutes", "$m minute")
        return if (m == 0) hrs else "$hrs $min"
    }

    private fun String.cap() = replaceFirstChar { it.uppercase() }

    private companion object { const val SEC_PER_MIN = 60; const val SEC_PER_HOUR = 3600 }
}
