package com.stagereaper.console

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25 G5): cache de stems com data e integridade, "Zerar deslocamentos" e relatório exportado limpo. */
class StageS25StateTest {
    @Test
    fun stemCacheStampChecksDateAndFiles() {
        val sha = "abc"
        val stamp = JSONObject().apply { put("vs", "a_vila.pcm"); put("bytes", 1000L); put("mtime", 42L); put("sha", sha) }
        val six = List(6) { 4096L }
        assertTrue(StemCache.valid(stamp, "a_vila.pcm", 1000L, 42L, sha, six, 8192L))
        assertFalse("VS trocado com mesmo nome e tamanho", StemCache.valid(stamp, "a_vila.pcm", 1000L, 43L, sha, six, 8192L))
        assertFalse("stem truncado", StemCache.valid(stamp, "a_vila.pcm", 1000L, 42L, sha, six.mapIndexed { i, v -> if (i == 2) 100L else v }, 8192L))
        assertFalse("sem drums_44k", StemCache.valid(stamp, "a_vila.pcm", 1000L, 42L, sha, six, 0L))
        assertFalse("outro pacote", StemCache.valid(stamp, "a_vila.pcm", 1000L, 42L, "outro", six, 8192L))
        // carimbo antigo (sem data) continua valendo e ganha a data na 1ª conferência
        val legacy = JSONObject().apply { put("vs", "a_vila.pcm"); put("bytes", 1000L); put("sha", sha) }
        assertTrue(StemCache.valid(legacy, "a_vila.pcm", 1000L, 99L, sha, six, 8192L))
        assertTrue(StemCache.needsMtime(legacy))
        assertEquals("neural_hd", StemCache.dirName(StudioModelStore.Pack.HD))
    }

    @Test
    fun resetOffsetsRestoresTheTranscriptionPickupInsteadOfZero() {
        val m = StudioScoreMeta("s", "edited.gp", barOffset = 3, fineOffsetMs = 120, originalBarOffset = -1)
        val r = m.withOffsetsReset()
        assertEquals(-1, r.barOffset)
        assertEquals(0, r.fineOffsetMs)
        // persiste no JSON; projeto antigo (sem o campo) volta para 0 como antes
        assertEquals(-1, StudioScoreMeta.fromJson(m.toJson())!!.originalBarOffset)
        assertEquals(0, StudioScoreMeta("s", "edited.gp", barOffset = 2).withOffsetsReset().barOffset)
        // com o barOffset de nascença, 0:28 a 169,995 BPM é o c. 20 do mapa (mesma conta do teste da cadeia)
        assertEquals(20, StudioCategories.gridBarNumber(21, r.barOffset))
    }

    @Test
    fun exportedReportHasNoInternalAlertMarkers() {
        val red = StudioTranscriber.TxAlert.tag(MuBudget.Alert.RED, "MuScriptor medium falhou — Basic Pitch usado.")
        val amber = StudioTranscriber.TxAlert.tag(MuBudget.Alert.AMBER, "Desceu para o small.")
        val r = TxReport("A Vila", "", 0L, "Calibrado", listOf(red, amber, "Linha normal"), listOf(amber))
        val text = r.toText()
        assertFalse(text, text.contains('\u0001'))
        assertTrue(text.contains("• Atenção: MuScriptor medium falhou"))
        assertTrue(text.contains("• Aviso: Desceu para o small."))
        assertTrue(text.contains("• Linha normal"))
    }
}
