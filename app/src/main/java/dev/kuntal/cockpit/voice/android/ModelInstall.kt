package dev.kuntal.cockpit.voice.android

import java.io.File
import java.util.zip.ZipInputStream

/**
 * Unpacks the downloaded wake-word model. Plain JVM (no Android types), so a cut-off unzip and a hostile archive are JVM tests.
 * The model folder only appears once it is complete: an unzip cut short (ignition off, disk full, truncated download) used to leave
 * a half model whose `am/final.mdl` already existed, so it was never downloaded again and "Hey Meg" stayed dead.
 */
object ModelInstall {
    /** Unzips [zip] into [root] as `root/<name>`, which must contain [marker] afterwards. Entries outside [root] are skipped (zip slip). */
    fun install(zip: File, root: File, name: String, marker: String) {
        val staging = File(root, "$name.partial").apply { deleteRecursively(); mkdirs() }
        try { unpack(zip, staging, name, marker, File(root, name)) } finally { staging.deleteRecursively() }
    }

    private fun unpack(zip: File, staging: File, name: String, marker: String, dest: File) {
        val stagingPath = staging.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val out = File(staging, e.name)
                if (!out.canonicalPath.startsWith(stagingPath)) continue
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
            }
        }
        val built = File(staging, name)
        check(File(built, marker).exists()) { "model incomplete after unzip" }
        dest.deleteRecursively()
        check(built.renameTo(dest)) { "could not move the model into place" }
    }
}
