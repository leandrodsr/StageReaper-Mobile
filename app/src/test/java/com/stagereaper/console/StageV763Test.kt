package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.6.3 (sintético): Kamelot abria em 85 na v7.6.2 porque o motor ficava com o mapa nativo de 85 (cache antigo com o
 * JSON nativo, análise sem resultado ou timeout) enquanto o painel mostrava o automático unificado de 169,994.
 */
class StageV763Test {

    private val fp = "pcm48k-crc32-v1:10631678:abc123"

    private fun map(bpm: Double, engine: String? = "beat_this+adtof/v7.6.1", verified: Boolean = false, trusted: Boolean = true): String {
        val p = 60.0 / bpm * 48000.0
        val frames = (0 until 16).joinToString(",") { Math.round(18000 + it * p).toString() }
        val eng = if (engine != null) "\"gridEngine\": \"$engine\"," else ""
        return "{\"version\": 5, \"sampleRate\": 48000, \"trackFrames\": 10631678, $eng \"primaryBpm\": $bpm, " +
            "\"rhythmicConfidenceHigh\": $trusted, \"isUserVerified\": $verified, \"firstBeatSample\": 18000, " +
            "\"beatFrames\": [$frames]}"
    }

    /** Cenário 1: o cache só aceita grade unificada; pastas antigas são caches e podem ser apagadas. */
    @Test
    fun cacheAcceptsOnlyUnifiedGrid() {
        assertTrue(StageGridCache.isUnified(map(169.994)))
        assertFalse("JSON do analisador nativo (85) é recusado", StageGridCache.isUnified(map(85.01, engine = null)))
        assertFalse("revisão manual nunca vem do cache", StageGridCache.isUnified(map(169.994, verified = true)))
        assertFalse(StageGridCache.isUnified(map(170.0, engine = "native")))
        assertFalse(StageGridCache.isUnified("{quebrado"))
        assertFalse(StageGridCache.isUnified(null))
        assertEquals("grid_unified_v763", StageGridCache.DIR)
        assertTrue(StageGridCache.isLegacyDir("grid_unified_v761"))
        assertTrue(StageGridCache.isLegacyDir("grid_unified_v75"))
        assertFalse(StageGridCache.isLegacyDir(StageGridCache.DIR))
        assertFalse("nada fora do prefixo (ex.: hot cues, workspace) é apagado", StageGridCache.isLegacyDir("loop_cues"))
    }

    /** Cenário 2: o nativeJson nunca vai para o cache; só o escolhido pela cadeia unificada. */
    @Test
    fun nativeJsonIsNeverCached() {
        assertNull("análise sem resultado: nada no cache", StageGridCache.cacheable(null))
        assertNull(StageGridCache.cacheable(map(85.01, engine = null)))
        val chosen = map(169.994)
        assertEquals(chosen, StageGridCache.cacheable(chosen))
    }

    /** Cenário 3: timeout / sem resultado → automático unificado salvo do MESMO áudio vira reserva. */
    @Test
    fun savedUnifiedAutoIsTheReserve() {
        val auto = map(169.994)
        assertEquals(auto, StageGridCache.fallback(auto, fp, fp))
        assertNull("outro áudio (fingerprint diferente)", StageGridCache.fallback(auto, "pcm48k-crc32-v1:1:ff", fp))
        assertNull("fingerprint desconhecido", StageGridCache.fallback(auto, "", ""))
        assertNull("automático salvo era o nativo de 85", StageGridCache.fallback(map(85.01, engine = null), fp, fp))
        assertNull(StageGridCache.fallback(null, fp, fp))
        assertNull("Recalcular grade não passa reserva", StageGridCache.fallback("", fp, fp))
    }

    /** Cenário 4: BPM inicial e Play durante a análise usam o mapa salvo, não o manualBpm legado (85). */
    @Test
    fun initialAndPlayBpmUseSavedMap() {
        val song = SetlistSong(title = "When the Lights Are Down", bpm = 85f)
        val band = BandProfile(name = "Banda", defaultBpm = 100f)
        val track = VsTrackItem(title = "Kamelot", filePath = "/x.pcm", audioFingerprint = fp, autoBeatMapPayload = map(169.994))
        assertEquals(169.994f, StageGridCache.initialBpm(song, band, track), 1e-3f)
        assertEquals("sem VS: BPM da música", 85f, StageGridCache.initialBpm(song, band, null), 0f)
        assertEquals(100f, StageGridCache.initialBpm(null, band, null), 0f)
        assertEquals(120f, StageGridCache.initialBpm(null, null, null), 0f)
        val nativeOnly = track.copy(autoBeatMapPayload = map(85.01, engine = null))
        assertEquals("automático nativo não substitui a música", 85f, StageGridCache.initialBpm(song, band, nativeOnly), 0f)
        val lowConf = track.copy(autoBeatMapPayload = map(169.994, trusted = false))
        assertEquals("grade sem confiança não vale", 85f, StageGridCache.initialBpm(song, band, lowConf), 0f)
        val revised = track.copy(manualBeatMapPayload = map(150.0, engine = null, verified = true), manualBeatMapFingerprint = fp)
        assertEquals("revisão manual válida é soberana", 150f, StageGridCache.initialBpm(song, band, revised), 1e-3f)
        val otherAudio = revised.copy(manualBeatMapFingerprint = "pcm48k-crc32-v1:1:ff")
        assertEquals(169.994f, StageGridCache.initialBpm(song, band, otherAudio), 1e-3f)

        assertEquals(169.994f, StageGridCache.playBpm(85.01f, 169.994f), 1e-3f)
        assertEquals("sem mapa salvo: mapa do motor", 85.01f, StageGridCache.playBpm(85.01f, null), 0f)
        assertEquals(85.01f, StageGridCache.playBpm(85.01f, 900f), 0f)
    }

    /** Sem laço: análise sem resultado não se repete a cada carga na sessão; "Recalcular grade" libera. */
    @Test
    fun noResultIsNotReanalyzedInLoop() {
        val s = StageGridCache.Session()
        assertFalse(s.skip("/a.pcm"))
        s.markNoResult("/a.pcm")
        assertTrue(s.skip("/a.pcm"))
        assertFalse(s.skip("/b.pcm"))
        s.forget("/a.pcm")
        assertFalse(s.skip("/a.pcm"))
    }
}
