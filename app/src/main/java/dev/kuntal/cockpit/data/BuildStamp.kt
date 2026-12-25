package dev.kuntal.cockpit.data

/**
 * The build number (night round S20): the minute of the commit the APK was built from, so it only ever goes up, also in a shallow
 * copy of the repository (a count of commits would be smaller there, and Android would refuse the update). Computed in
 * app/build.gradle.kts the same way; every APK before it, the owner's v46 included, was version 1. [line] is what About shows.
 */
object BuildStamp {
    const val FIRST = 1                       // every build before this one
    private const val S_PER_MIN = 60L
    private const val MS_PER_S = 1_000L

    fun code(commitSeconds: Long): Int = (commitSeconds / S_PER_MIN).toInt().coerceAtLeast(FIRST + 1)

    /** When the build in [stamp] was made, wall clock; null for a developer's debug build. */
    fun madeMs(stamp: String): Long? = stamp.substringBefore(' ').toLongOrNull()?.let { it * S_PER_MIN * MS_PER_S }

    /** "Build 29458123, f6803b7"; empty for a developer's debug build, which has no number of its own. */
    fun line(stamp: String): String {
        val (n, commit) = stamp.split(' ').let { it.getOrNull(0).orEmpty() to it.getOrNull(1).orEmpty() }
        return if (n.toIntOrNull() == null) "" else "Build $n" + if (commit.isNotEmpty()) ", $commit" else ""
    }
}
