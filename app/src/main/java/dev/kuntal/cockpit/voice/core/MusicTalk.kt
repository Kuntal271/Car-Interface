package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.PlaceQuery

/*
 * Music asked for by what plays now, or by the word that says it is music at all (night M16, M18, M42, M43): "play more like this",
 * "isi singer ke gaane bajao", "shuffle my liked songs", "next episode", and "search for old hindi songs", which was a place on the map.
 */

/** A music command that needs more than a search for the driver's words. */
sealed interface MusicAsk : MegCommand

enum class Like { Similar, Artist, Album }

/** "Play more like this", "play this album": worked out from what the player plays now, never a search for those words. */
data class PlayLike(val what: Like) : MusicAsk

/** "Shuffle my liked songs", "play Rockstar on repeat": [query] played, with [ctl] set on the player. */
data class PlayWith(val query: String, val ctl: MediaCtl) : MusicAsk

object MusicPhrases {
    private const val VERB = "(?:lagao|chalao|bajao|sunao|play karo|laga do|chala do|baja do|suna do)"
    private const val SONGS = "(?:songs|song|music|tracks|gaane|gaana|gane|gana)"
    private const val THIS = "(?:this|this song|this one|the song|this track)"

    private val SIMILAR = listOf(
        Regex("^(?:play |find )?(?:me )?(?:some )?more (?:$SONGS )?like $THIS$"),
        Regex("^play (?:me )?(?:some )?(?:something|anything|$SONGS) (?:like|similar to) $THIS$"),
        Regex("^play (?:me )?(?:some )?(?:something similar|similar $SONGS|more of (?:this|the same))$"),
        Regex("^(?:start|play|make) (?:a |the )?(?:song )?radio (?:from|of|for|based on|with) $THIS$|^(?:start|play) (?:a |the )?song radio$"),
        Regex("^(?:kuch |aur |koi )*(?:aise|aisa|aisi|is jaise|iske jaise|isi tarah ke|isi type ke|isi jaise)(?: hi| aur)* $SONGS $VERB$"),
        Regex("^(?:kuch |aur |koi )+(?:aisa|aise) hi $VERB$"),
    )
    private val ARTIST = listOf(
        Regex("^play (?:some |me )?(?:more |other )?(?:$SONGS )?(?:by|from|of) (?:this|the same) (?:singer|artist|band)$"),
        Regex("^play (?:more of )?this (?:singer|artist|band)(?: s $SONGS)?$"),
        Regex("^(?:isi|issi|is|inhi|usi|same) (?:singer|artist|gayak|band) (?:ka |ke |ki )?(?:aur |koi |kuch )*$SONGS $VERB$"),
        Regex("^(?:inke|inka) (?:aur |baaki )+$SONGS $VERB$"),
    )
    private val ALBUM = listOf(
        Regex("^play (?:the )?(?:whole |full |entire |rest of (?:the |this )?)?(?:this )?album$"),
        Regex("^play (?:this|the) (?:whole |full |entire )?album(?: of this song)?$"),
        Regex("^(?:ye|yeh|is|isi|isi gaane ki) (?:poori |puri |pura |poora )?album (?:ke $SONGS )?$VERB$"),
    )
    private val REPEAT = listOf(
        Regex("^play $THIS (?:on repeat|on loop|again and again)$"),
        Regex("^(?:ye|yeh|isi|is|isko|ise)(?: gaane| gaana| song)?(?: ko)? (?:repeat|loop) (?:pe|par) $VERB$"),
        Regex("^(?:ye|yeh|isi|is|isko|ise)(?: gaane| gaana| song)?(?: ko)? baar baar $VERB$"),
    )

    private val SHUFFLED = listOf(
        Regex("^shuffle (?:play )?(?:the )?(.+)$"),
        Regex("^play (?:the )?(.+?) (?:on shuffle|shuffled|in shuffle)$"),
        Regex("^(.+?) (?:ko )?shuffle (?:pe |par |mein |karke )?(?:karo|kar do|$VERB)$"),
    )
    private val LOOPED = listOf(
        Regex("^play (?:the )?(.+?) on (?:repeat|loop)$"),
        Regex("^(.+?) (?:ko )?(?:repeat|loop) (?:pe|par) $VERB$"),
    )
    /** What is only "whatever plays": the player's own control, with nothing to look for. */
    private val PLAYING_NOW = WordRule.words(
        "this it that song songs music track tracks playlist queue all everything gaana gaane sab ye yeh my the these play ko",
    )

    /** [player]: the music rules, tried again with "podcast" and "episode" said as "song". */
    fun parse(s: String, player: (String) -> MegCommand?): MegCommand? = like(s) ?: with(s) ?: episode(s, player)

    private fun like(s: String): MegCommand? {
        fun any(l: List<Regex>) = l.any { it.matches(s) }
        return when {
            any(SIMILAR) -> PlayLike(Like.Similar)
            any(ARTIST) -> PlayLike(Like.Artist)
            any(ALBUM) -> PlayLike(Like.Album)
            any(REPEAT) -> MegCommand.Control(MediaCtl.Repeat(Loop.One))
            else -> null
        }
    }

    private fun with(s: String): MegCommand? {
        fun first(l: List<Regex>) = l.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1)?.trim() }
        val (what, ctl) = first(SHUFFLED)?.let { it to MediaCtl.Shuffle(true) } ?: first(LOOPED)?.let { it to MediaCtl.Repeat(Loop.All) } ?: return null
        val w = what.split(' ')
        return when {
            w.any { it in SETTING } -> null
            w.all { it in PLAYING_NOW } -> MegCommand.Control(ctl)
            else -> PlayWith(what, ctl)
        }
    }

    /** "Turn shuffle on", "shuffle band karo" are the player's switches, not songs. */
    private val SETTING = WordRule.words("on off band turn stop no mode")

    private val EPISODE = Regex("\\b(?:(?:the|my|this|mera|meri|mere|ye|yeh|a|an|some) )?(?:podcasts?|episodes?|audiobooks?|audio books?)\\b")

    /** "Next episode", "stop the podcast", "podcast band karo": what is said of a song. A podcast's own name is a search as before. */
    private fun episode(s: String, player: (String) -> MegCommand?): MegCommand? {
        if (!EPISODE.containsMatchIn(s)) return null
        return EPISODE_AS.firstNotNullOfOrNull { player(s.replace(EPISODE, it)) }
    }

    private val EPISODE_AS = listOf("song", "the song", "this song", "music", "gaana")
}

/** Music looked for with a word of searching rather than playing. */
object MusicSearch {
    private val MUSIC = WordRule.words("song songs gaana gaane gana gane album albums playlist playlists singer")
    private val NEAR = Regex("\\b(?:near|nearby|nearest|closest|around here|close by|paas|aaspaas)\\b")
    /** Places people look for that the map has no kind of its own for ([PlaceQuery]). */
    private val PLACE = WordRule.words(
        "shop shops store stores dukaan mall restaurant restaurants hotel hotels cafe coffee chai tea food khana dhaba bar pub club studio theatre school " +
            "bank temple mandir church mosque masjid station airport metro bus park garage mechanic puncture road street house home office market clinic " +
            "doctor gym salon place hall institute class classes teacher",
    )

    /** "Search for old hindi songs", "kesariya song dhundo": music by its own words, and no place. */
    fun music(query: String, said: String): Boolean = query.split(' ').any { it in MUSIC } && notAPlace(query, said)

    /** "The album Rockstar" as [q]: without the word the search finds the song, or the film. */
    fun album(q: String, said: String): String = if (said.startsWith("play the album ") && !q.endsWith("album")) "$q album" else q

    /** On the Media screen "search for Kesariya" is a song, unless it is said of a place. Everywhere else [p] stays as it is. */
    fun onMedia(p: Parsed, said: String, media: Boolean): Parsed {
        val q = (p.command as? MegCommand.FindNearby)?.query ?: return p
        return if (media && notAPlace(q, LocalGrammar.normalize(said))) p.copy(command = MegCommand.PlayMusic(q)) else p
    }

    private fun notAPlace(query: String, said: String): Boolean =
        !NEAR.containsMatchIn(said) && !PlaceQuery.of(query).kind && query.split(' ').none { it in PLACE || PlaceQuery.of(it).kind }
}

/** What a [MusicAsk] sends to the player. */
object MusicPlan {
    fun plan(c: MusicAsk, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        fun search(q: String) = Effect.PlayFromSearch(q, ctx.musicApp)
        val f = ctx.playing()
        return when (c) {
            is PlayLike -> {
                if (f == null || !real(f)) return Outcome.Say(MusicReplies(ctx.lang).nothingToGoBy(f))
                val q = query(c.what, f) ?: return Outcome.Say(MusicReplies(ctx.lang).unknown(c.what, f))
                Outcome.Done(listOf(search(q)), r.findingSong(if (c.what == Like.Similar) MusicReplies(ctx.lang).like(f.title) else q))
            }
            is PlayWith -> {
                val q = Planner.titleCase(c.query)
                // the player keeps shuffle and repeat from song to song, but only a player that is there can be told
                if (f?.status == PlayerStatus.Known) Outcome.Done(listOf(Effect.Control(c.ctl), search(c.query)), MusicReplies(ctx.lang).with(q, c.ctl))
                else Outcome.Done(listOf(search(c.query)), MusicReplies(ctx.lang).withLater(q, c.ctl))
            }
        }
    }

    /** A song in a real player: not the demo's, and not an ad between two songs. */
    private fun real(f: PlayingFacts) = f.status == PlayerStatus.Known && f.hasTrack && !f.ad

    private fun query(what: Like, f: PlayingFacts): String? = when (what) {
        Like.Similar -> "${f.title} ${f.artist}".trim() + " radio"
        Like.Artist -> f.artist.takeIf { it.isNotBlank() }
        Like.Album -> f.album.takeIf { it.isNotBlank() }?.let { a -> if (a.contains("album", ignoreCase = true)) a else "$a album" }
    }
}

private class MusicReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun like(title: String) = t("songs like $title", "$title jaise gaane")

    fun nothingToGoBy(f: PlayingFacts?): String = when {
        f?.ad == true -> t("That's an ad. Ask again once the song is back.", "Abhi ad chal raha hai. Gaana aane pe phir boliye.")
        f?.status == PlayerStatus.Demo -> t("This is the demo player. Play a real song first, then ask me.", 
            "Yeh demo player hai. Pehle asli gaana chalaiye, phir boliye.")
        else -> MediaReplies(lang).answer(MediaAsk.What, f)
    }

    fun unknown(what: Like, f: PlayingFacts) =
        if (what == Like.Artist) MediaReplies(lang).answer(MediaAsk.Artist, f)
        else t("The music app doesn't say which album this is from.", "Music app nahi bata raha yeh kaunsi album hai.")

    fun with(q: String, c: MediaCtl) =
        if (c is MediaCtl.Shuffle) t("Shuffling $q on YouTube Music.", "$q, shuffle pe.") else t("$q, on repeat.", "$q, repeat pe.")

    /** Nothing plays yet, so nothing took the shuffle: she says how to get it. */
    fun withLater(q: String, c: MediaCtl) = if (c is MediaCtl.Shuffle)
            t("Playing $q. Say shuffle once it starts.", "$q laga rahi hoon. Shuru hone pe shuffle boliye.")
        else t("Playing $q. Say repeat once it starts.", "$q laga rahi hoon. Shuru hone pe repeat boliye.")
}
