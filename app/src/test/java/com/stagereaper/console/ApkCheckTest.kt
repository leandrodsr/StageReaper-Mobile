package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.1 (Frente 2) — o APK baixado só vai para o instalador se for o mesmo app, mais novo, com a mesma chave e SHA certo. */
class ApkCheckTest {
    private val key = "a".repeat(64)
    private val installed = ApkCheck.Facts("com.stagereaper.console", 701, setOf(key))
    private val sha = "b".repeat(64)

    private fun refused(v: ApkCheck.Verdict): String = (v as? ApkCheck.Verdict.Refused)?.reason ?: error("esperava recusa")

    @Test
    fun acceptsSameAppNewerSameKey() {
        val apk = ApkCheck.Facts("com.stagereaper.console", 702, setOf(key))
        assertTrue(ApkCheck.decide(apk, installed, sha, sha) is ApkCheck.Verdict.Ok)
        // Release antiga sem .sha256: assinatura/pacote/versão continuam conferidos
        assertTrue(ApkCheck.decide(apk, installed, sha, null) is ApkCheck.Verdict.Ok)
    }

    @Test
    fun refusesCorruptedWrongShaOtherAppOlderOrOtherKey() {
        val ok = ApkCheck.Facts("com.stagereaper.console", 702, setOf(key))
        assertTrue(refused(ApkCheck.decide(ok, installed, sha, "c".repeat(64))).contains("SHA-256"))
        assertTrue(refused(ApkCheck.decide(null, installed, sha, null)).contains("não é um APK válido"))
        assertTrue(refused(ApkCheck.decide(ApkCheck.Facts("com.outro.app", 900, setOf(key)), installed, sha, null)).contains("outro app"))
        assertTrue(refused(ApkCheck.decide(ApkCheck.Facts("com.stagereaper.console", 701, setOf(key)), installed, sha, null)).contains("mais novo"))
        // V7.0 (chave temporária) → V7.1 (chave fixa): recusado com o caminho manual explicado
        val otherKey = ApkCheck.Facts("com.stagereaper.console", 702, setOf("d".repeat(64)))
        assertTrue(refused(ApkCheck.decide(otherKey, installed, sha, null)).contains("Backup .ZIP"))
        assertTrue(refused(ApkCheck.decide(ApkCheck.Facts("com.stagereaper.console", 702, emptySet()), installed, sha, null)).contains("assinatura"))
    }

    @Test
    fun parsesSha256sumFormat() {
        assertEquals(sha, ApkCheck.parseSha256File("$sha  app-debug.apk\n"))
        assertEquals(sha, ApkCheck.parseSha256File(sha.uppercase()))
        assertNull(ApkCheck.parseSha256File("<html>404</html>"))
        assertNull(ApkCheck.parseSha256File(""))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", ApkCheck.sha256(ByteArray(0)))
    }
}
