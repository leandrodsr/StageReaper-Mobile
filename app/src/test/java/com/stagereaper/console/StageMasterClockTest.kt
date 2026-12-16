package com.stagereaper.console

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * v7.5 — auditoria do Metrônomo / MAPA DO VS / relógio mestre (sintético; nenhum áudio protegido).
 *  (a) 146,0 BPM + seção 12/8 sem falso "mapa variável" numa faixa com polirritmia 3:2;
 *  (b) VS, clique, gravação, vídeo e partitura no mesmo relógio, sem deriva em sessões > 10 min;
 *  (c) -1 / +1 / TAP / BPM digitado sempre desligam o Auto-Sync e travam o andamento.
 */
class StageMasterClockTest {

    private val p146 = 60.0 / 146.0

    /**
     * Réplica sintética do Nothing Ever Dies: clique constante de 146,0 BPM; o Beat This! cru quantiza em 20 ms e
     * marca o pulso 3:2 (214 BPM) entre ~135 e 225 s; a bateria toca semicolcheias e, nos c. 80–100, tercinas.
     */
    private fun nedLike(): Triple<DoubleArray, DoubleArray, Int> {
        val n = 700
        val truth = DoubleArray(n) { 0.38 + it * p146 }
        val raw = ArrayList<Double>()
        for (i in 0 until 330) raw.add(Math.round(truth[i] * 50) / 50.0)
        var t = truth[330]
        while (t < truth[550] - 1e-6) { raw.add(Math.round(t * 50) / 50.0); t += p146 * 2.0 / 3.0 }
        for (i in 550 until n) raw.add(Math.round(truth[i] * 50) / 50.0)
        val hits = ArrayList<Double>()
        for (b in 0 until n - 1) {
            val bar = b / 4
            val subs = if (bar in 80..100) doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3) else doubleArrayOf(0.0, 0.25, 0.5, 0.75)
            for (s in subs) hits.add(truth[b] + s * p146 - 0.008)
        }
        return Triple(raw.toDoubleArray(), hits.toDoubleArray(), n)
    }

    private fun unifiedNed(): UnifiedGrid.Result {
        val (raw, hits, _) = nedLike()
        val refined = StudioBeatRefine.refine(raw)
        assertTrue("grade refinada estável", UnifiedGrid.intervalCv(refined.beats) < 0.02)
        val beats = UnifiedGrid.fromDownbeat(refined.beats, 0, 4)
        return UnifiedGrid.build(beats, 4, hits, trackFrames = (290.0 * 48000).toLong(), firstAudibleSample = 0L)!!
    }

    // ------------------------------------------------------------------ (a) 146 + 12/8 sem falso mapa variável

    @Test
    fun polyrhythmSectionIsCompoundMeterNotTempoChange() {
        val r = unifiedNed()
        assertEquals(146.0, r.bpm, 0.05)
        assertEquals("pulso constante: nenhuma mudança de andamento", 0, r.tempoChanges)
        assertEquals(1, r.compound.size)
        val sec = r.compound.single()
        assertTrue("12/8 cobre os c. 81–100: $sec", sec.first in 79..82 && sec.last in 98..101)
        val map = BeatMapPayload.parse(r.json)!!
        assertEquals(146.0f, map.bpm, 0.05f)
        // v7.5.2: a grade unificada abre em Mapa Variável, sem nenhuma "mudança de andamento" falsa
        assertEquals(NativeAudioBridge.MAP_MODE_VARIABLE_MAP, map.lockMode)
        assertEquals(0, map.tempoChangeCount)
        assertEquals(2, map.meterChangeCount)
        assertTrue(map.hasMeterChanges)
        assertTrue(map.rhythmicConfidenceHigh)
        // arrays por batida completos (o motor nativo usa sem reconstruir) e compasso composto no lugar certo
        val o = JSONObject(r.json)
        val n = o.getJSONArray("beatFrames").length()
        for (k in listOf("localBpms", "barNumbers", "beatInBars", "timeSigNumerators", "timeSigDenominators", "localSubdivisions")) {
            assertEquals(k, n, o.getJSONArray(k).length())
        }
        val firstCompoundBeat = (sec.first) * 4
        assertEquals(12, o.getJSONArray("timeSigNumerators").getInt(firstCompoundBeat))
        assertEquals(8, o.getJSONArray("timeSigDenominators").getInt(firstCompoundBeat))
        assertEquals(3, o.getJSONArray("localSubdivisions").getInt(firstCompoundBeat))
        assertEquals(4, o.getJSONArray("timeSigNumerators").getInt(firstCompoundBeat - 4))
        assertEquals(1, o.getJSONArray("beatInBars").getInt(firstCompoundBeat))
        assertEquals(sec.first + 1, o.getJSONArray("barNumbers").getInt(firstCompoundBeat))
    }

    @Test
    fun reviewShowsMeterInfoInsteadOfTempoWarningAndOneConfidence() {
        val r = unifiedNed()
        val track = VsTrackItem(title = "t", filePath = "/x.pcm", autoBeatMapPayload = r.json)
        val review = buildBeatMapReviewUiState(track, "")
        assertNull("sem o falso '3 mudanças de andamento'", review.safetyWarning)
        assertNotNull(review.meterInfo)
        assertTrue(review.meterLabel.startsWith("4/4 + 12/8"))
        assertTrue(review.unified)
        val selected = review.candidates.single { it.selected }
        assertEquals("topo = card do candidato escolhido", selected.confidencePct, review.trust.confidencePct, 0.001f)
        assertFalse(review.lowConfidence)
    }

    @Test
    fun legacyNativeMapStillWarnsAndConfidenceIsUnified() {
        // Mapa do analisador antigo: 142,9 com 3 "mudanças", topo 54% × card 76%, 1,5× empatado (o caso do S25)
        val legacy = JSONObject().apply {
            put("version", 5); put("sampleRate", 48000); put("primaryBpm", 142.9); put("confidencePct", 54.0)
            put("tempoChangeCount", 3); put("rhythmicConfidenceHigh", true); put("downbeatSample", 18240)
            put("beatFrames", org.json.JSONArray().apply { for (k in 0 until 16) put(18240 + k * 20154) })
            put("tempoCandidates", org.json.JSONArray().apply {
                put(BeatMapTempoCandidate(142.9f, 1f, 99f, 100f, 76f, 26f, selected = true).toJson())
                put(BeatMapTempoCandidate(214.3f, 1.5f, 99f, 100f, 74f, 26f).toJson())
            })
        }.toString()
        val review = buildBeatMapReviewUiState(VsTrackItem(title = "t", filePath = "/x.pcm", autoBeatMapPayload = legacy), "")
        assertNotNull(review.safetyWarning)
        assertEquals(76f, review.trust.confidencePct, 0.001f)
        assertEquals(214.3f, review.trust.rival!!.bpm, 0.01f)
        assertTrue("empate 1×/1,5× pede conferência", review.lowConfidence)
    }

    @Test
    fun realTempoChangeIsStillDetectedAndKeepsTheVariableMap() {
        val beats = DoubleArray(260) { k -> if (k <= 128) k * 0.6 else 128 * 0.6 + (k - 128) * 60.0 / 130.0 }
        val hits = DoubleArray(259) { beats[it] + 0.003 }
        val r = UnifiedGrid.build(beats, 4, hits, 0L, -1L)!!
        assertEquals(1, r.tempoChanges)
        assertEquals(NativeAudioBridge.MAP_MODE_VARIABLE_MAP, BeatMapPayload.parse(r.json)!!.lockMode)
        assertTrue(r.compound.isEmpty())
    }

    @Test
    fun straightSongNeverGetsCompoundSectionsFromMixHits() {
        val beats = DoubleArray(400) { 0.5 + it * 60.0 / 121.4 }
        val hits = ArrayList<Double>()
        for (b in 0 until 399) for (s in doubleArrayOf(0.0, 0.5)) hits.add(beats[b] + s * 60.0 / 121.4)
        // 1 compasso isolado com tercinas (fill) não vira 12/8 no Palco (mínimo de 4 compassos)
        for (s in doubleArrayOf(1.0 / 3, 2.0 / 3)) for (b in 200 until 208) hits.add(beats[b] + s * 60.0 / 121.4)
        val r = UnifiedGrid.build(beats, 4, hits.sorted().toDoubleArray(), 0L, -1L)!!
        assertTrue(r.compound.isEmpty())
        assertEquals(0, r.tempoChanges)
    }

    // ------------------------------------------------------------------ (b) relógio mestre sem deriva

    @Test
    fun twentyMinuteGridHasNoAccumulatedRoundingAndTheScoreFollowsTheSameFrames() {
        val period = 60.0 / 146.0
        val beats = DoubleArray(2922) { 0.25 + it * period }            // ~20 min
        val r = UnifiedGrid.build(beats, 4, DoubleArray(2921) { beats[it] + 0.001 }, 0L, -1L)!!
        val frames = BeatMapJson.frames(r.json)!!
        for (k in intArrayOf(0, 1461, 2921)) assertEquals("batida $k", beats[k] * 48000.0, frames[k], 0.5)
        // partitura (cursor/sync points) lê a MESMA grade: compasso m no frame da batida 4m (início, meio, fim)
        val g = ScoreSync.BeatGrid.fromBeatMapJson(r.json)!!
        for (m in intArrayOf(0, 365, 729)) assertEquals("compasso ${m + 1}", frames[4 * m], g.frameAtQuarter(4.0 * m), 1e-6)
    }

    @Test
    fun scoreCursorSmootherRemovesCallbackStepsWithoutDrift() {
        val s = PlayheadSmoother()
        val block = 10.0
        val frame = 1000.0 / 120.0
        var t = 0.0
        val rnd = java.util.Random(7)
        val errRaw = ArrayList<Double>()
        val errEst = ArrayList<Double>()
        while (t < 20 * 60_000.0) {
            val now = t + rnd.nextDouble() * 1.5
            val raw = Math.floor(now / block) * block
            val est = s.update(raw, (now * 1_000_000).toLong(), true, 1.0)
            errRaw.add(raw - now)
            errEst.add(est - now)
            t += frame
        }
        fun std(v: List<Double>): Double { val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }
        assertTrue("tremor ${std(errEst)} < ${std(errRaw)}", std(errEst) < 0.5 * std(errRaw))
        val head = errEst.subList(1000, 3000).average()
        val tail = errEst.subList(errEst.size - 2000, errEst.size).average()
        assertEquals("sem deriva em 20 min", head, tail, 0.3)
        assertTrue("nunca atrás do bloco já tocado", errEst.drop(10).all { it > -block - 1.0 })
    }

    @Test
    fun videoAudioFollowsAUsbInterfaceClockForTwentyMinutes() {
        val sr = 48000
        val c = AvDriftCorrector(sr)
        var net = 0
        val rnd = java.util.Random(11)
        var worst = 0.0
        for (k in 0..12000) {                                           // a cada 100 ms, 20 min, 120 ppm + jitter
            val ideal = k * 0.1 * sr * 120e-6 + rnd.nextGaussian() * 24.0
            net += c.update(ideal - net)
            if (k > 600) worst = maxOf(worst, abs(k * 0.1 * sr * 120e-6 - net))
        }
        assertTrue("A/V do MP4 dentro de 5 ms após 20 min: ${worst / sr * 1000} ms", worst < 0.005 * sr)
    }

    @Test
    fun typedFixedTempoGridIsExactAtStartMiddleAndEnd() {
        val r = unifiedNed()
        val base = BeatMapPayload.parse(r.json)!!
        val json = StageMapEdits.build(StageMapEdit.TypedBpm(146.0), base, base, (290.0 * 48000).toLong())!!
        val map = BeatMapPayload.parse(json)!!
        assertTrue(map.isManual)
        assertEquals(146.0f, map.bpm, 0.001f)
        assertEquals(NativeAudioBridge.MAP_MODE_LOCKED_GRID, map.lockMode)
        val f = BeatMapJson.frames(json)!!
        val d = f.indices.minByOrNull { abs(f[it] - map.downbeatSample) }!!
        val period = 48000.0 * 60.0 / 146.0
        for (k in intArrayOf(d, d + 300, f.size - 1)) assertEquals(map.downbeatSample + (k - d) * period, f[k], 0.6)
        // o 12/8 da seção continua no mesmo compasso com o andamento fixo
        assertEquals(r.compound.single().toSet(), BeatMapJson.compoundBars(json, map.downbeatSample))
    }

    // ------------------------------------------------------------------ (c) controle manual soberano

    @Test
    fun manualTempoAlwaysTurnsAutoSyncOff() {
        for (requested in floatArrayOf(145f, 147f, 73f, 292f, 146f)) {
            val d = ManualTempoRule.decide(requested, autoSyncWasOn = true)
            assertFalse(d.autoSync)
            assertTrue(d.announce)
            assertEquals(requested, d.bpm, 0f)
        }
        assertFalse(ManualTempoRule.decide(400f, false).announce)
        assertEquals(300f, ManualTempoRule.decide(400f, false).bpm, 0f)
        assertEquals(30f, ManualTempoRule.decide(-5f, true).bpm, 0f)
    }

    @Test
    fun tapLocksOnFirstTouchAndAveragesTheLastFour() {
        var step = TapTempo.tap(emptyList(), 10_000)
        assertNull("1º toque só trava (sem BPM ainda)", step.bpm)
        for (k in 1..5) step = TapTempo.tap(step.taps, 10_000L + k * 411L)
        assertEquals(4, step.taps.size)
        assertEquals(60000f / 411f, step.bpm!!, 0.01f)
        assertNull("pausa > 2,5 s recomeça", TapTempo.tap(step.taps, 20_000L).bpm)
    }

    @Test
    fun typedBpmAcceptsCommaAndRejectsOutOfRange() {
        assertEquals(146.0, StageMapEdit.parseBpm("146,0")!!, 0.0)
        assertEquals(146.05, StageMapEdit.parseBpm(" 146.05 ")!!, 1e-9)
        assertNull(StageMapEdit.parseBpm("12"))
        assertNull(StageMapEdit.parseBpm("abc"))
    }

    @Test
    fun autoSyncSourceListensToTheMicOnlyWithoutVs() {
        assertEquals(NativeAudioBridge.AUTO_SYNC_SOURCE_VS, AutoSyncSourcePolicy.sourceFor(autoSync = true, vsPlaying = true))
        assertEquals(NativeAudioBridge.AUTO_SYNC_SOURCE_INPUT, AutoSyncSourcePolicy.sourceFor(autoSync = true, vsPlaying = false))
        assertEquals(NativeAudioBridge.AUTO_SYNC_SOURCE_VS, AutoSyncSourcePolicy.sourceFor(autoSync = false, vsPlaying = false))
        assertTrue(AutoSyncSourcePolicy.toggleMessage(true, vsPlaying = true, inputActive = true).contains("microfone desligado"))
    }

    @Test
    fun meterSelectorChangesAccentButNotTempo() {
        val base = BeatMapPayload.parse(unifiedNed().json)!!
        val f0 = BeatMapJson.frames(base.rawJson)!!
        val json = StageMapEdits.build(StageMapEdit.Meter(12, 8), base, base, (290.0 * 48000).toLong())!!
        val m = BeatMapPayload.parse(json)!!
        assertEquals(12, m.timeSigNumerator)
        assertEquals(8, m.timeSigDenominator)
        assertEquals(NativeAudioBridge.SIX_EIGHT_TWO_DOTTED, m.compoundSixEightFeel)
        assertEquals("BPM em semínimas: ♩. 146 = ♩ 219", 219.0, StageMapEdits.pulseBpm(m) * 1.5, 0.1)
        assertEquals(146.0, StageMapEdits.pulseBpm(m), 0.1)
        val f1 = BeatMapJson.frames(json)!!
        assertEquals("mesmas batidas", f0[40], f1[40], 0.0)
        val leds = MeterLayout.leds(12, 8, dottedFeel = true)
        assertEquals(4, leds.pulses)
        assertTrue(leds.ternary)
        assertEquals(listOf(true, false, false, true), MeterLayout.leds(6, 8, dottedFeel = false).strong.take(4))
    }
}
