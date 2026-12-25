package dev.kuntal.cockpit.data

import java.net.URLDecoder

/**
 * A place someone sent the driver ("Share > Cockpit", or a geo: link opened with Cockpit): plain coordinates only, read from the text
 * itself. Nothing is looked up and no link is followed: a short link (maps.app.goo.gl) needs the network to say where it goes, so it
 * is [Read.Short] ("Open it in Google Maps"). Any app can send anything here, so the text is cut at [MAX_TEXT], a name is cleaned to
 * [MAX_NAME] printable letters, and a place off the earth or at 0,0 is no place. Pure.
 */
object SharedPin {
    sealed interface Read {
        /** A place: where, and the name it was sent with, if any. */
        data class Pin(val at: LatLon, val name: String?) : Read
        /** A short link: only Google Maps, with the network, knows where it points. */
        data object Short : Read
        /** No coordinates in it, or nothing that could be trusted. */
        data object None : Read
    }

    fun parse(text: String?): Read {
        val t = text?.takeIf { it.isNotBlank() && it.length <= MAX_TEXT } ?: return Read.None
        if (SHORT.containsMatchIn(t)) return Read.Short
        val pin = if (t.trimStart().startsWith("geo:", ignoreCase = true)) geo(t.trim()) else inText(t)
        return pin ?: Read.None
    }

    /** geo:lat,lon[;u=..][?q=lat,lon(Name)]: the q's coordinates win (geo:0,0?q=... is how most apps send a named place). */
    private fun geo(t: String): Read.Pin? {
        val q = t.substringAfter("?", "").split('&').firstOrNull { it.startsWith("q=", true) }?.substring(2)?.let(::decode)
        q?.let { COORDS.find(it) }?.let { m -> place(m)?.let { return Read.Pin(it, clean(NAME.find(q)?.groupValues?.get(1))) } }
        return COORDS.find(t.drop(GEO).substringBefore('?').substringBefore(';'))?.let(::place)?.let { Read.Pin(it, null) }
    }

    /**
     * A Google Maps link (!3d..!4d.., q=, ll=, query=, daddr=, @lat,lon) or plain "12.97, 77.59" in a message. The "@" is only the middle of
     * the sender's map, so the place's own point (!3d, !4d) wins; in a directions link it is half-way and the first pair is the start, so
     * a link that does not say where it goes is no place.
     */
    private fun inText(t: String): Read.Pin? {
        val m = POINT.findAll(t).lastOrNull() ?: LINKED.find(t) ?: (if (DIRECTIONS in t) null else AT.find(t) ?: PLAIN.find(t)) ?: return null
        val at = place(m) ?: return null
        return Read.Pin(at, clean(PLACE.find(t)?.groupValues?.get(1)?.let(::decode)))
    }

    private fun place(m: MatchResult): LatLon? {
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        return LatLon(lat, lon).takeIf { it.valid && !(lat == 0.0 && lon == 0.0) }
    }

    /** %20 and + as spaces; a broken escape keeps the text as it is. */
    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s.replace('+', ' '))

    /** Printable letters only (no control or direction marks), spaces made one, at most [MAX_NAME]. */
    private fun clean(name: String?): String? = name
        ?.filter { !it.isISOControl() && Character.getType(it) != Character.FORMAT.toInt() }
        ?.replace(SPACES, " ")?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() }

    private const val GEO = 4                   // "geo:", in any case
    private const val NUM = """(-?\d{1,3}\.\d+)"""
    private val COORDS = Regex("""^\s*(-?\d{1,3}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)""")
    private val LINKED = Regex("""[?&](?:q|ll|query|daddr|destination|center)=$NUM(?:,|%2C)\s*$NUM""", RegexOption.IGNORE_CASE)
    private val POINT = Regex("""!3d$NUM!4d$NUM""")
    private const val DIRECTIONS = "/maps/dir/"
    private val AT = Regex("""@$NUM,$NUM""")
    private val PLAIN = Regex("""(?<![\d.])$NUM\s*,\s*$NUM(?![\d.])""")
    private val NAME = Regex("""\(([^)]*)\)""")
    private val PLACE = Regex("""/maps/place/([^/@?]+)""")
    private val SHORT = Regex("""\b(?:maps\.app\.goo\.gl|goo\.gl/maps)/""", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("""\s+""")
    const val MAX_TEXT = 2_000
    const val MAX_NAME = 60
}
