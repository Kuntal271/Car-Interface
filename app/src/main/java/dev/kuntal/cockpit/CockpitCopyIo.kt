package dev.kuntal.cockpit

import android.app.Application
import android.content.Context
import dev.kuntal.cockpit.data.CopyCounts
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.FileServiceLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.TextFiles
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegKnows
import java.io.File

/**
 * Saving and bringing in a copy of everything (backlog 13), with the app's live stores, so the screens and Meg see what came in at
 * once. Each store's section is its own file's lines; reading a section back goes through that store's own parser (a store on a
 * scratch file), so the copy never needs a second format for a trip or a note. Nothing is sent anywhere: the driver chooses where the
 * file goes (Android's own file picker) and where it comes from.
 */
object CockpitCopyIo {
    private const val TRIPS = "trips.tsv"
    private const val FUEL = "fuel.tsv"
    private const val SERVICE = "service.tsv"
    private const val NOTES = "meg-notes.tsv"
    private const val NAVS = "meg-navigations.tsv"
    private const val PLACES_PREFS = "opennav"
    private const val RECENTS = "nav.recents"
    private const val MAX_RECENTS = 5               // what the map keeps (OpenNav's RECENTS): more would be said added and never shown
    /** How long "Added ..." waits for each of the two writer threads: a disk that hangs must not leave the row silent for good. */
    private const val WAIT_MS = 15_000L
    private val one = Any()
    /** Home and Work saved on the map (team maps' SavedBook keeps them in the same preferences, one encoded place each). */
    private val SAVED = listOf("home" to "nav.saved.home", "work" to "nav.saved.work")

    /**
     * The file's text: the settings, then each store's records in its own file's line format, read from the live stores (what the
     * screens show), not from the files: a record still waiting to be written (a slow disk, one that refuses writes) is in the copy.
     */
    fun make(app: Application): String {
        val core = CockpitCore.get(app)
        val meg = Meg.get(app)
        val sections = linkedMapOf(
            "settings" to SettingsStore.get(app).flow.value.toMap().map { (k, v) -> "$k\t$v" },
            "trips" to core.trips.all().filter { !it.demo }.map(FileTripStore::encode),
            "fuel" to core.fuel.all().filter { !it.demo }.map(FileFuelLog::encode),
            "service" to core.service.all().filter { !it.demo }.map(FileServiceLog::encode),
            "notes" to meg.memos.all().map { "${it.id}\t${it.atMs}\t${oneLine(it.text)}" },
            "navigations" to meg.navLog.all().map { "${it.atMs}\t${oneLine(it.destination)}\t${oneLine(it.label)}" },
            "places" to recents(app),
            "saved places" to SAVED.mapNotNull { (kind, key) -> placesPrefs(app).getString(key, null)?.takeIf { it.isNotBlank() }?.let { "$kind\t$it" } },
        )
        val from = runCatching { app.packageName + " " + app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrDefault(app.packageName)
        return CopyFormat.write(from, sections)
    }

    /** What a copy holds, read through each store's own parser. */
    fun counts(ctx: Context, ok: CopyFormat.Read.Ok): CopyCounts = withScratch(ctx, ok) { s ->
        CopyCounts(s.trips.all().count { !it.demo }, s.fuel.all().count { !it.demo }, s.service.all().count { !it.demo }, s.notes.all().size,
            s.navs.all().size, ok.sections["places"].orEmpty().size + ok.sections["saved places"].orEmpty().size)
    }

    /**
     * Brings [ok] into this app's live stores; returns what was added (nothing twice, nothing from a demo). It waits until the records are
     * in their files, at most [waitMs] for each writer ([CopyCounts.onDisk]): "Added" is what the driver switches the ignition off on.
     */
    fun bringIn(app: Application, ok: CopyFormat.Read.Ok, waitMs: Long = WAIT_MS): CopyCounts = add(app, ok).let { added ->
        val core = CockpitCore.get(app).flush(waitMs)
        added.copy(onDisk = TextFiles.settled(MegKnows.WRITER, waitMs) && core)
    }

    private fun add(app: Application, ok: CopyFormat.Read.Ok): CopyCounts = withScratch(app, ok) { s ->
        val core = CockpitCore.get(app)
        val meg = Meg.get(app)
        val trips = core.trips.addAll(s.trips.all())
        val fills = core.fuel.addAll(s.fuel.all())
        val service = core.service.bringIn(s.service.all())
        val notes = meg.memos.addAll(s.notes.all())
        val navs = meg.navLog.addAll(s.navs.all())
        val places = bringPlaces(app, ok.sections["places"].orEmpty()) + bringSaved(app, ok.sections["saved places"].orEmpty())
        val settings = SettingsStore.get(app)
        val incoming = ok.sections["settings"].orEmpty().mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        settings.update { CopyMerge.settings(it, incoming) }
        CopyCounts(trips, fills, service, notes, navs, places)
    }

    /** A note or a place as one cell: no tab or line break can split its line (the stores flatten them the same way). */
    private fun oneLine(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun placesPrefs(ctx: Context) = ctx.getSharedPreferences(PLACES_PREFS, Context.MODE_PRIVATE)

    private fun recents(ctx: Context): List<String> = placesPrefs(ctx).getString(RECENTS, null).orEmpty().lines().filter { it.isNotBlank() }

    /**
     * Home and Work from the copy, only where this app has none saved: the car's own Home is never overwritten by the phone's. The
     * map watches its preferences (team maps' NavStore.watch), so a place brought in shows there at once.
     */
    private fun bringSaved(ctx: Context, incoming: List<String>): Int {
        val prefs = placesPrefs(ctx)
        val add = incoming.mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 } }
            .mapNotNull { (kind, place) -> SAVED.firstOrNull { it.first == kind }?.second?.let { it to place } }
            .filter { (key, place) -> place.isNotBlank() && prefs.getString(key, null).isNullOrBlank() }
        if (add.isNotEmpty()) prefs.edit().apply { add.forEach { (k, v) -> putString(k, v) } }.apply()
        return add.size
    }

    private fun bringPlaces(ctx: Context, incoming: List<String>): Int {
        val have = recents(ctx)
        val next = CopyMerge.recents(have, incoming.filter { it.isNotBlank() }, MAX_RECENTS)
        ctx.getSharedPreferences(PLACES_PREFS, Context.MODE_PRIVATE).edit().putString(RECENTS, next.joinToString("\n")).apply()
        return next.count { it !in have }
    }

    /** The copy's sections as scratch files read by each store's own parser; deleted afterwards. */
    private class Scratch(private val dir: File, private val ok: CopyFormat.Read.Ok) {
        private fun file(name: String, section: String) =
            File(dir, name).apply { TextFiles.write(this, ok.sections[section].orEmpty().joinToString("") { "$it\n" }) }
        val trips = FileTripStore(file(TRIPS, "trips"), maxTrips = Int.MAX_VALUE)
        val fuel = FileFuelLog(file(FUEL, "fuel"))
        val service = FileServiceLog(file(SERVICE, "service"))
        val notes = FileMemoStore(file(NOTES, "notes"))
        val navs = FileNavLog(file(NAVS, "navigations"))
    }

    /** One at a time: they share the folder, and a second one (Add tapped twice, another copy opened) took the first one's files away. */
    private fun <T> withScratch(ctx: Context, ok: CopyFormat.Read.Ok, use: (Scratch) -> T): T = synchronized(one) {
        val dir = File(ctx.cacheDir, "copy-in").apply { deleteRecursively(); mkdirs() }
        try { use(Scratch(dir, ok)) } finally { dir.deleteRecursively() }
    }
}
