package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.4 — Spotify aberto no Setlist, Afinador sem cortes, MediaSession e telemetria do metrônomo. */
class StageV774Test {
    @Test
    fun setlistSpotifyCardOpensByDefaultScrollsWithTheListAndHasNoHideButton() {
        assertTrue(SetlistReference.OPEN_BY_DEFAULT)
        assertTrue(SetlistReference.expanded.value)
        assertTrue(SetlistReference.SCROLLS_WITH_LIST)
        assertFalse(SetlistReference.ACTIONS.contains("Ocultar"))
        assertEquals(listOf("Link", "Abrir no Spotify"), SetlistReference.ACTIONS)
    }
}
