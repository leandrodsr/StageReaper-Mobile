package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.5.1 — auto-cura do mapa corrompido (142,85 com metades 146,2/146,1 do modo variável vazado), contagem de batidas
 * na escolha da grade (Palco e Estúdio), "Refazer grade da partitura" e título completo do relatório.
 */
class StageGridHealTest {

    private fun map(bpm: Double, first: Double, second: Double, manual: Boolean = false, action: String = "none"): BeatMapPayload {
        val o = JSONObject().apply {
            put("version", 5); put("sampleRate", 48000); put("primaryBpm", bpm); put("firstHalfBpm", first); put("secondHalfBpm", second)
            put("rhythmicConfidenceHigh", true); put("downbeatSample", 18240); put("isUserVerified", manual)
            put("source", if (manual) "manual" else "auto"); put("trackFrames", 13_718_725L)
            put("beatFrames", JSONArray().apply { for (k in 0 until 32) put(18240 + k * (48000.0 * 60.0 / bpm).toLong()) })
            put("manualEdit", JSONObject().apply { put("edited", manual); put("lastAction", action) })
        }
        return BeatMapPayload.parse(o.toString())!!
    }

    private val corrupted = map(142.85, 146.2, 146.1)

    @Test
    fun corruptedSignatureIsHalvesAgreeingButPrimaryOff() {
        assertTrue(StageGridHeal.isCorrupted(corrupted))
        assertFalse("detecção sã do NED", StageGridHeal.isCorrupted(map(145.94, 146.2, 146.1)))
        assertFalse("mudança real de andamento: metades discordam", StageGridHeal.isCorrupted(map(125.0, 120.0, 130.0)))
        assertFalse(StageGridHeal.isCorrupted(map(146.0, 0.0, 0.0)))
    }

    @Test
    fun inheritedRevisionHealsAloneIntentionalOneAsks() {
        assertEquals(StageGridHeal.Decision.AUTO_HEAL, StageGridHeal.decide(map(142.85, 142.85, 142.85, true, "fixedTempo"), corrupted))
        assertEquals(StageGridHeal.Decision.AUTO_HEAL, StageGridHeal.decide(map(142.9, 142.9, 142.9, true, "tempoCandidate"), corrupted))
        assertEquals(StageGridHeal.Decision.AUTO_HEAL, StageGridHeal.decide(map(142.85, 142.85, 142.85, true, "downbeat"), corrupted))
        assertEquals("BPM digitado = vontade do músico", StageGridHeal.Decision.ASK,
            StageGridHeal.decide(map(142.85, 142.85, 142.85, true, "typedBpm"), corrupted))
        assertEquals("outra oitava escolhida", StageGridHeal.Decision.ASK, StageGridHeal.decide(map(71.4, 71.4, 71.4, true, "tempoCandidate"), corrupted))
        assertEquals(StageGridHeal.Decision.ASK, StageGridHeal.decide(map(142.85, 142.85, 142.85, true, "meter"), corrupted))
        assertEquals(StageGridHeal.Decision.NONE, StageGridHeal.decide(map(146.0, 146.0, 146.0, true, "typedBpm"), map(145.94, 146.2, 146.1)))
        assertEquals("sem revisão: o automático corrompido é trocado", StageGridHeal.Decision.AUTO_HEAL, StageGridHeal.decide(null, corrupted))
    }

    @Test
    fun fixedTempoNeverReusesTheCorruptedBpm() {
        val base = map(142.85, 142.85, 142.85, true, "fixedTempo")
        assertNull(StageGridHeal.healthyFixedBpm(base, corrupted))
        assertNull(StageMapEdits.build(StageMapEdit.Fixed, base, corrupted, 13_718_725L))
        assertNull(StageMapEdits.build(StageMapEdit.Variable, base, corrupted, 13_718_725L))
        assertEquals(146.0, StageGridHeal.healthyFixedBpm(map(146.4, 146.4, 146.4, true, "downbeat"), map(146.0, 146.1, 146.0))!!, 0.01)
    }

    @Test
    fun beatCountDriftSeesBeatsTheFitErrorMisses() {
        val p = 60.0 / 146.0
        val ref = DoubleArray(690) { 0.38 + it * p }
        val hits = DoubleArray(689) { ref[it] + 0.004 }
        assertTrue(StudioBeatRefine.beatCountDrift(ref, ref.copyOf(), hits) < 0.05)
        // mapa forçado: certo até a batida 350 (c. ~88), depois anda a 2/3 do pulso (perde batidas)
        val lost = ArrayList<Double>()
        for (k in 0..350) lost.add(ref[k])
        var t = ref[350]
        while (t < ref[689]) { t += p * 1.5; lost.add(t) }
        val drift = StudioBeatRefine.beatCountDrift(ref, lost.toDoubleArray(), hits)
        assertTrue("perde dezenas de batidas: $drift", drift > 10.0)
        // mesmo com o encaixe "bom" (regra antiga), a contagem escolhe a grade neural
        assertFalse(StudioBeatRefine.useNeural(true, false, 0.092, 0.105))
        assertTrue(StudioBeatRefine.chooseNeural(true, false, 0.092, 0.105, drift))
        assertFalse("grade neural instável não ganha pela contagem", StudioBeatRefine.chooseNeural(false, false, 0.092, 0.105, drift))
        assertFalse("meia batida é o limite", StudioBeatRefine.chooseNeural(true, false, 0.092, 0.105, 0.3))
    }

    @Test
    fun regridRemapsChordsByTimeAndRefusesCorruptedMaps() {
        val old = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val chords = List(64) { if (it % 2 == 0) "C$it" else null }
        val same = TxRegrid.remapChords(old, old, chords)!!
        assertEquals(chords.take(32), same.take(32))
        val half = TxGrid.from(TxGrid.straightJson(60.0, 4, 4, 0.0))     // batida j da nova = batida 2j da antiga
        val r = TxRegrid.remapChords(old, half, chords)!!
        assertEquals("C0", r[0])
        assertEquals("C10", r[5])
        assertNotNull(TxRegrid.gridProblem(corrupted.rawJson))
        assertNotNull(TxRegrid.gridProblem(null))
        assertNull(TxRegrid.gridProblem(map(146.0, 146.1, 146.0).rawJson))
    }

    @Test
    fun reportUsesTheFullTrackTitle() {
        assertEquals("Nothing Ever Dies", TxTitle.full("nothing", "11 - Nothing Ever Dies"))
        assertEquals("Nothing Ever Dies", TxTitle.full("", "11_-_Nothing_Ever_Dies.mp3"))
        assertEquals("Spring Yard Zone", TxTitle.full("spring", "1-04. Spring Yard Zone"))
        assertEquals("Minha versão", TxTitle.full("Minha versão", "Outra coisa"))
        assertEquals("Kiss - Creatures Of The Night", TxTitle.full("creatures", "Kiss - Creatures Of The Night"))
    }
}
