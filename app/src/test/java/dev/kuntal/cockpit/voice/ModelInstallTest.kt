package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.android.ModelInstall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The wake-word model unzip: cut short, hostile or complete. */
class ModelInstallTest {
    @get:Rule val tmp = TemporaryFolder()
    private val name = "model"
    private val marker = "am/final.mdl"

    private fun zip(vararg entries: Pair<String, ByteArray>): File = tmp.newFile().also { f ->
        ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }
    private val big = kotlin.random.Random(1).nextBytes(200_000)               // incompressible, so the cut below lands inside the zip

    @Test fun aCompleteModelIsInstalled() {
        val root = tmp.newFolder("vosk")
        ModelInstall.install(zip("$name/$marker" to big, "$name/graph/HCLr.fst" to big), root, name, marker)
        assertTrue(File(root, "$name/$marker").exists())
        assertTrue(File(root, "$name/graph/HCLr.fst").exists())
        assertEquals(listOf(name), root.list()!!.toList())                      // no staging folder left behind
    }

    @Test fun aTruncatedZipLeavesNoModelThatLooksReady() {
        val root = tmp.newFolder("vosk")
        val full = zip("$name/$marker" to big, "$name/graph/HCLr.fst" to big)
        val cut = tmp.newFile().apply { writeBytes(full.readBytes().copyOf(250_000)) }   // final.mdl whole, the graph cut off
        runCatching { ModelInstall.install(cut, root, name, marker) }
        assertFalse("half a model must not pass for a ready one", File(root, "$name/$marker").exists())
    }

    @Test fun aZipWithoutTheMarkerFails() {
        val root = tmp.newFolder("vosk")
        assertTrue(runCatching { ModelInstall.install(zip("$name/README" to big), root, name, marker) }.isFailure)
        assertFalse(File(root, name).exists())
    }

    @Test fun zipSlipEntriesAreSkipped() {
        val root = tmp.newFolder("vosk")
        ModelInstall.install(zip("$name/$marker" to big, "../evil.txt" to big, "$name/../../evil2.txt" to big, "/abs-evil" to big), root, name, marker)
        assertFalse(File(root.parentFile, "evil.txt").exists())
        assertFalse(File(root.parentFile, "evil2.txt").exists())
        assertTrue(File(root, "$name/$marker").exists())
    }

    @Test fun aReinstallReplacesAHalfModel() {
        val root = tmp.newFolder("vosk")
        File(root, "$name/am").mkdirs(); File(root, "$name/am/junk").writeText("x")
        File(root, "$name.partial/leftover").apply { parentFile.mkdirs(); writeText("x") }
        ModelInstall.install(zip("$name/$marker" to big), root, name, marker)
        assertFalse(File(root, "$name/am/junk").exists())
        assertFalse(File(root, "$name.partial").exists())
    }

    @Test fun garbageIsNotAModel() {
        val root = tmp.newFolder("vosk")
        val junk = tmp.newFile().apply { writeText("<html>503 Service Unavailable</html>") }
        assertTrue(runCatching { ModelInstall.install(junk, root, name, marker) }.isFailure)
        assertEquals(emptyList<String>(), root.list()!!.toList())
    }
}
