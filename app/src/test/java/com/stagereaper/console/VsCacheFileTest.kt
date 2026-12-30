package com.stagereaper.console

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v7.8b-2 — VS com arquivo vazio ou ausente nunca pode deixar o VS da música anterior carregado no motor. */
class VsCacheFileTest {
    @Test fun missingEmptyOrTruncatedFilesAreNotPlayable() {
        val f = File.createTempFile("vs_cache", ".pcm").apply { deleteOnExit() }
        assertFalse("vazio", StageStudioExtensions.isUsableVsCache(f))
        f.writeBytes(ByteArray(3))
        assertFalse("menos de um quadro estéreo", StageStudioExtensions.isUsableVsCache(f))
        f.writeBytes(ByteArray(4))
        assertTrue(StageStudioExtensions.isUsableVsCache(f))
        assertTrue(f.delete())
        assertFalse("ausente", StageStudioExtensions.isUsableVsCache(f))
        assertFalse("pasta", StageStudioExtensions.isUsableVsCache(File(System.getProperty("java.io.tmpdir")!!)))
    }
}
