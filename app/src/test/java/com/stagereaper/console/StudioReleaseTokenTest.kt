package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Test

/** v6.2: Token manual do Perfil vence; campo vazio cai para o Token embutido no build (BuildConfig). */
class StudioReleaseTokenTest {
    @Test
    fun manualTokenWins() {
        assertEquals("ghp_manual", StudioReleaseToken.resolve("ghp_manual", "ghp_embutido"))
        assertEquals("ghp_manual", StudioReleaseToken.resolve("  ghp_manual \n", "ghp_embutido"))
    }

    @Test
    fun emptyManualFallsBackToEmbedded() {
        assertEquals("ghp_embutido", StudioReleaseToken.resolve("", "ghp_embutido"))
        assertEquals("ghp_embutido", StudioReleaseToken.resolve("   ", " ghp_embutido "))
        assertEquals("ghp_embutido", StudioReleaseToken.resolve(null, "ghp_embutido"))
    }

    @Test
    fun nothingConfiguredMeansNoToken() {
        assertEquals("", StudioReleaseToken.resolve(null, null))
        assertEquals("", StudioReleaseToken.resolve("", ""))
    }

    @Test
    fun buildConfigTokenIsTheFallback() {
        // No CI o campo vem do segredo RELEASE_READ_TOKEN; localmente fica vazio. Em ambos os casos é o fallback.
        assertEquals(BuildConfig.GITHUB_RELEASE_TOKEN.trim(), StudioReleaseToken.resolve("", BuildConfig.GITHUB_RELEASE_TOKEN))
        assertEquals("ghp_manual", StudioReleaseToken.resolve("ghp_manual", BuildConfig.GITHUB_RELEASE_TOKEN))
    }
}
