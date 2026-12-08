package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** v7.1.9 (A3) — restauração atômica: ZIP truncado não toca na biblioteca atual. */
class BackupRestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun zip(name: String, entries: Map<String, ByteArray>): File {
        val f = tmp.newFile(name)
        ZipOutputStream(f.outputStream()).use { z ->
            for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
        return f
    }

    private val big = ByteArray(300_000) { (it * 31 % 256).toByte() }
    private fun good() = zip("good.zip", linkedMapOf(
        "workspace.json" to """{"songs":[]}""".toByteArray(),
        "mixer_prefs.json" to """{"a":1}""".toByteArray(),
        "vs_cache/musica.wav" to big,
        "recordings/StageRec_1.wav" to ByteArray(1000) { 3 }
    ))

    /** "Biblioteca atual" que não pode mudar se o backup estiver ruim. */
    private fun library(): File = tmp.newFolder("lib").also {
        File(it, "vs_cache").mkdirs(); File(it, "vs_cache/musica.wav").writeText("ORIGINAL")
    }

    private fun restore(zip: File, lib: File, free: Long = Long.MAX_VALUE): Int {
        val staged = BackupRestore.stage(zip, File(tmp.root, "staging"), { free })
        return BackupRestore.commit(staged) { name, f -> BackupRestore.place(f, File(lib, name)) }
    }

    @Test
    fun truncatedZipFailsBeforeTouchingAnything() {
        val g = good()
        val bytes = g.readBytes()
        val cut = tmp.newFile("cut.zip").apply { writeBytes(bytes.copyOf(bytes.size * 2 / 3)) }   // cópia interrompida
        val lib = library()
        try {
            restore(cut, lib); fail("ZIP truncado deveria falhar")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Nada foi alterado"))
        }
        assertEquals("ORIGINAL", File(lib, "vs_cache/musica.wav").readText())
        assertFalse(File(lib, "recordings").exists())
        assertFalse(File(tmp.root, "staging").exists())          // pasta temporária limpa
    }

    @Test
    fun missingWorkspaceOrNoSpaceAlsoAbort() {
        val lib = library()
        val noWs = zip("nows.zip", mapOf("vs_cache/musica.wav" to big))
        runCatching { restore(noWs, lib) }.let { assertTrue(it.exceptionOrNull() is IllegalStateException) }
        val badJson = zip("bad.zip", mapOf("workspace.json" to "{ não é json".toByteArray(), "vs_cache/musica.wav" to big))
        runCatching { restore(badJson, lib) }.let { assertTrue(it.exceptionOrNull() is IllegalStateException) }
        runCatching { restore(good(), lib, free = 1000) }.let {
            assertTrue(it.exceptionOrNull()?.message.orEmpty().contains("Espaço insuficiente"))
        }
        assertEquals("ORIGINAL", File(lib, "vs_cache/musica.wav").readText())
    }

    @Test
    fun goodZipIsCommittedAndUnsafeNamesIgnored() {
        val lib = library()
        val z = zip("ok.zip", linkedMapOf(
            "workspace.json" to "{}".toByteArray(),
            "vs_cache/musica.wav" to big,
            "../fora.txt" to "x".toByteArray(),
            "/abs.txt" to "x".toByteArray()
        ))
        assertEquals(1, restore(z, lib))
        assertTrue(big.contentEquals(File(lib, "vs_cache/musica.wav").readBytes()))
        assertFalse(File(tmp.root, "fora.txt").exists())
        assertFalse(File(tmp.root, "staging").exists())
        val staged = BackupRestore.stage(good(), File(tmp.root, "s2"), { Long.MAX_VALUE })
        assertEquals("""{"a":1}""", staged.mixerJson)
        assertEquals(listOf("vs_cache/musica.wav", "recordings/StageRec_1.wav"), staged.media.map { it.first })
    }

    @Test
    fun safeNames() {
        assertTrue(BackupRestore.safeEntryName("recordings/a b.wav"))
        assertFalse(BackupRestore.safeEntryName("../x"))
        assertFalse(BackupRestore.safeEntryName("a/../../x"))
        assertFalse(BackupRestore.safeEntryName("/etc/x"))
        assertFalse(BackupRestore.safeEntryName("a\\b"))
        assertFalse(BackupRestore.safeEntryName(""))
    }
}
