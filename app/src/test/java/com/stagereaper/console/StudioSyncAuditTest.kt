package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

/**
 * v7.4 — auditoria de sincronia de ponta a ponta (sintético; nenhum áudio protegido):
 * grade refinada do Beat This!, compasso composto por seção, andamento por compasso, sync points sem deriva no
 * início/meio/fim, tolerância da quantização, latência do MuScriptor, vigia da troca de pista e relatório.
 */
class StudioSyncAuditTest {

    private fun gridJson(beatsSec: DoubleArray): String = JSONObject().apply {
        put("version", BeatMapPayload.CURRENT_VERSION)
        put("sampleRate", 48000)
        put("source", "transcription")
        put("primaryBpm", 60.0 / (beatsSec[1] - beatsSec[0]))
        put("primaryTimeSigNumerator", 4)
        put("primaryTimeSigDenominator", 4)
        put("rhythmicConfidenceHigh", true)
        put("gridAnchorSample", (beatsSec[0] * 48000).toLong())
        put("downbeatSample", (beatsSec[0] * 48000).toLong())
        put("firstBeatSample", (beatsSec[0] * 48000).toLong())
        put("beatFrames", JSONArray().apply { for (b in beatsSec) put(Math.round(b * 48000.0).toDouble()) })
    }.toString()

    private fun n(s: Double, e: Double, k: Int) = TxNote(s, e, k, 90)

    /** ms do sync point de cada compasso (índice do MasterBar → ms). */
    private fun syncMs(built: TxScoreBuilder.Built, json: String): Map<Int, Double> {
        val bg = ScoreSync.BeatGrid.fromBeatMapJson(json)!!
        ScoreSync.applySyncPoints(built.score, bg, built.barOffset, 0, 0.0)
        val out = HashMap<Int, Double>()
        val mbs = built.score.masterBars
        for (i in 0 until mbs.length.toInt()) {
            val sp = mbs[i].syncPoints ?: continue
            if (sp.length > 0.0) out[i] = sp[0].syncPointValue!!.millisecondOffset
        }
        return out
    }

    // ------------------------------------------------------------------ grade do Beat This!

    @Test
    fun refineRebuildsALevelSwitchedSectionInTheDominantPulse() {
        val p = 60.0 / 146.0
        val truth = DoubleArray(700) { 0.5 + it * p }
        // rede: quantizada em 20 ms; entre as batidas 330 e 550 marca o pulso 3:2 (214 BPM)
        val raw = ArrayList<Double>()
        for (i in 0 until 330) raw.add(Math.round(truth[i] * 50) / 50.0)
        var t = truth[330]
        while (t < truth[550] - 1e-6) { raw.add(Math.round(t * 50) / 50.0); t += p * 2.0 / 3.0 }
        for (i in 550 until 700) raw.add(Math.round(truth[i] * 50) / 50.0)
        val r = StudioBeatRefine.refine(raw.toDoubleArray(), latencySec = 0.0)
        assertEquals(700, r.beats.size)
        assertEquals(146.0, 60.0 / r.period, 0.5)
        // início, meio (dentro da seção refeita) e fim: < 6 ms do clique real (a rede errava até 10 ms; na seção, o pulso todo)
        for (k in intArrayOf(0, 5, 200, 440, 600, 699)) assertEquals(truth[k], r.beats[k], 0.006)
    }

    @Test
    fun aRealTempoChangeKeepsItsOwnBeats() {
        val a = DoubleArray(100) { it * 0.5 }
        val b = DoubleArray(100) { 50.0 + 0.37 + it * 0.4 }           // 150 BPM com emenda fora de fase
        val r = StudioBeatRefine.refine(a + b, latencySec = 0.0)
        assertEquals(200, r.beats.size)
        assertEquals(50.37, r.beats[100], 0.003)
        assertEquals(50.37 + 99 * 0.4, r.beats[199], 0.003)
    }

    @Test
    fun latencyIsSubtracted() {
        val r = StudioBeatRefine.refine(DoubleArray(40) { 1.0 + it * 0.5 })
        assertEquals(1.0 - StudioBeatRefine.LATENCY_SEC, r.beats[0], 1e-6)
    }

    // ------------------------------------------------------------------ compasso composto + sync sem deriva

    /** Grade 120 BPM do Tempo 1 em 0 s; golpes retos, depois tercinas nos compassos 10–15, depois retos. */
    private fun compoundCase(): Triple<TxGrid, List<TxNote>, List<String>> {
        val grid = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val hits = ArrayList<TxNote>()
        for (bar in 0 until 26) for (beat in 0 until 4) {
            val q0 = bar * 4.0 + beat
            val subs = if (bar in 10..15) doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3) else doubleArrayOf(0.0, 0.25, 0.5, 0.75)
            for (s in subs) hits.add(n((q0 + s) * 0.5, (q0 + s) * 0.5 + 0.05, if (s == 0.0) 36 else 42))
        }
        val report = ArrayList<String>()
        return Triple(TxMeterSections.apply(grid, hits, report), hits, report)
    }

    @Test
    fun compoundBarsAreDetectedAndTheGridKeepsTheRealFrames() {
        val straight = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val (g, _, report) = compoundCase()
        assertEquals(listOf(Triple(0.0, 4, 4), Triple(40.0, 12, 8), Triple(76.0, 4, 4)), g.meters)
        assertTrue(report.single().startsWith("Compasso composto: 6 compasso(s) em 12/8"))
        for (k in intArrayOf(0, 40, 64, 300)) assertEquals(straight.frames[k], g.frames[k], 1e-6)
        assertEquals(76.0, g.quarterAt(32.0), 1e-6)                 // compasso 17 começa no frame real de 32 s
        // tempo 45 + ⅔ (tercina) no 12/8: tempo 44 começa na semínima 46 → 46 + ⅔ × 1,5 = 47 (colcheia reta)
        assertEquals(47.0, g.quarterAt(44.0 * 0.5 + 2.0 / 3 * 0.5), 1e-6)
    }

    @Test
    fun straightGroovesNeverBecomeCompound() {
        val grid = TxGrid.from(TxGrid.straightJson(121.4, 4, 4, 0.0))
        val hits = (0 until 400).map { n(it * 60.0 / 121.4 / 4, it * 60.0 / 121.4 / 4 + 0.05, 42) }
        assertTrue(TxMeterSections.detect(grid, hits.map { it.start }).isEmpty())
    }

    @Test
    fun everyBarStartIsSyncedToItsRealFrameAcrossTheCompoundSection() {
        val (g, hits, _) = compoundCase()
        val guitar = (0 until 104).map { k -> n(k * 0.5, k * 0.5 + 0.4, 52) } + n(2 * 11.0 + 1.0 / 3 * 0.5, 22.4, 55)
        val built = TxScoreBuilder.build("t", "a", g, listOf(Part.GUITAR to guitar, Part.DRUMS to hits), null)
        val mbs = built.score.masterBars
        assertEquals(4.0, mbs[9].timeSignatureNumerator, 0.0)
        assertEquals(12.0, mbs[10].timeSignatureNumerator, 0.0)
        assertEquals(8.0, mbs[10].timeSignatureDenominator, 0.0)
        assertEquals(4.0, mbs[16].timeSignatureNumerator, 0.0)
        // andamento por compasso: ♩ = 120 no 4/4 e 180 no 12/8 (6 semínimas em 2 s) — o mesmo pulso real
        assertEquals(120.0, mbs[0].tempoAutomations[0].value, 0.05)
        assertEquals(180.0, mbs[10].tempoAutomations[0].value, 0.05)
        assertEquals(120.0, mbs[16].tempoAutomations[0].value, 0.05)
        val ms = syncMs(built, g.json!!)
        for (bar in intArrayOf(0, 5, 10, 12, 16, 20, 25)) assertEquals("compasso ${bar + 1}", bar * 2000.0, ms.getValue(bar), 1.0)
    }

    @Test
    fun aVaryingTempoGridHasNoDriftAtStartMiddleOrEnd() {
        // 100 BPM por 64 tempos, depois 130 BPM (o .beatmap fixo antigo espalharia o erro pela música toda)
        val beats = DoubleArray(160) { k -> if (k <= 64) k * 0.6 else 64 * 0.6 + (k - 64) * 60.0 / 130.0 }
        val json = gridJson(beats)
        val g = TxGrid.from(json)
        val notes = (0 until 156).map { k -> n(beats[k], beats[k] + 0.2, 52) }
        val built = TxScoreBuilder.build("t", "a", g, listOf(Part.GUITAR to notes), null)
        val mbs = built.score.masterBars
        assertEquals(100.0, mbs[0].tempoAutomations[0].value, 0.1)
        assertEquals(130.0, mbs[16].tempoAutomations[0].value, 0.1)
        val ms = syncMs(built, json)
        for (bar in intArrayOf(0, 8, 16, 24, 38)) assertEquals("compasso ${bar + 1}", beats[bar * 4] * 1000.0, ms.getValue(bar), 1.0)
        // cada nota na sua semínima (sem deriva): a da batida 150 abre o 3º tempo do compasso 38
        val beat = built.score.tracks[0].staves[0].bars[37].voices[0].beats
        var q = 0.0
        var found = false
        for (i in 0 until beat.length.toInt()) {
            if (abs(q - 2.0) < 1e-6 && beat[i].notes.length > 0.0) found = true
            q += beat[i].playbackDuration / 960.0
        }
        assertTrue(found)
    }

    @Test
    fun anAttackSlightlyAheadOfTheDownbeatStaysOnTheDownbeat() {
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val built = TxScoreBuilder.build("t", "a", g, listOf(Part.GUITAR to listOf(n(0.0, 0.4, 52), n(1.96, 2.4, 55))), null)
        val bar1 = built.score.tracks[0].staves[0].bars[1].voices[0].beats[0]
        assertTrue("ataque 40 ms antes do Tempo 1 do compasso 2 fica no compasso 2", bar1.notes.length > 0.0)
        assertEquals(55.0, bar1.notes[0].realValue.toDouble(), 0.0)
    }

    // ------------------------------------------------------------------ latência do MuScriptor

    @Test
    fun muScriptorNotesAreCompensatedByItsMeasuredLatency() {
        val bass = 1135 + 33
        val toks = intArrayOf(1134, 3 + 100, bass, 1133, 1004 + 40, 3 + 150, bass, 1132, 1004 + 40)
        val raw = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 0.0), null, null,
            listOf(TxRaw.Slot(Part.BASS, true, emptyList())),
            TxRaw.Mu(listOf(TxRaw.Chunk(0.0, -1.0, toks)), false, emptySet(), false, emptyList(), emptyList()), null, null, null)
        val note = TxCalibPipeline.run(raw, TxCalibSettings.RAW).parts.single().second.single()
        assertEquals(1.0 - TxCalibPipeline.MU_LATENCY_SEC, note.start, 1e-9)
        assertEquals(1.5 - TxCalibPipeline.MU_LATENCY_SEC, note.end, 1e-9)
    }

    @Test
    fun othersFromBasicPitchAreOmittedOnlyWhenMuScriptorHasItsOwnKeys() {
        val strings = 1135 + 48
        val toks = ArrayList<Int>().apply { add(1134) }
        for (i in 0 until 45) { val t = 0.2 * i; toks.addAll(listOf(3 + Math.round(t * 100).toInt(), strings, 1133, 1004 + 60, 3 + Math.round((t + 0.18) * 100).toInt(), strings, 1132, 1004 + 60)) }
        val raw = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 0.0), null, null,
            listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.OTHER, false, listOf(n(1.0, 2.0, 70)))),
            TxRaw.Mu(listOf(TxRaw.Chunk(0.0, -1.0, toks.toIntArray())), false, emptySet(), false, emptyList(), emptyList()), null, null, null)
        val cal = TxCalibPipeline.run(raw, TxCalibSettings.CALIBRATED)
        assertEquals(listOf("Cordas"), cal.labels.map { it?.first })
        assertTrue(cal.notes.any { it.startsWith("Outros (Basic Pitch) omitido") })
        val noSuppress = TxCalibPipeline.run(raw, TxCalibSettings.CALIBRATED.copy(suppressOthers = false))
        assertTrue(noSuppress.parts.any { it.first == Part.OTHER && it.second.size == 1 })
    }

    @Test
    fun warmBandUsesTheFasterMeasuredThreadCount() {
        val m = mapOf(4 to 28.0, 6 to 32.0)
        assertEquals(4 to false, MuThreads.plan(MuThreads.Level.WARM, 8, 8, m))
        assertEquals(6 to false, MuThreads.plan(MuThreads.Level.WARM, 8, 8, mapOf(4 to 30.0, 6 to 25.0)))
        assertEquals(8 to true, MuThreads.plan(MuThreads.Level.FULL, 8, 8, m))
    }

    // ------------------------------------------------------------------ troca de pista e relatório

    @Test
    fun sequentialTrackSwitchesCheckOnlyTheLastOneAndRemountAtMostOnce() {
        val w = TrackSwitchWatch()
        assertFalse(w.onTracksRequested())            // 1ª carga da view
        assertNull(w.onRendered())
        assertTrue(w.onTracksRequested())             // troca 1
        assertEquals(1, w.onRendered())
        w.onTracksRequested(); w.onTracksRequested()  // trocas 2 e 3 em sequência
        val gen = w.onRendered()
        assertEquals(3, gen)
        assertFalse(w.shouldRemount(1, blank = true)) // conferência velha não recria
        assertTrue(w.shouldRemount(3, blank = true))
        assertFalse(w.shouldRemount(3, blank = true)) // no máximo 1 vez por troca
        w.onTracksRequested()
        assertFalse(w.shouldRemount(4, blank = false)) // desenhou: nada a fazer
    }

    @Test
    fun reportTextRoundTripsWithTitleDateProfileAndPostBlock() {
        val r = TxReport("Nothing Ever Dies", "Kamelot", 1_765_000_000_000L, "Calibrado (Recomendado)",
            listOf("Grade: .beatmap erro 0.157 × Beat This! 0.099", "  · ADTOF 6,0 s"), listOf("Pós-processamento em 30 ms"))
        val text = r.toText()
        assertTrue(text.contains("Música: Nothing Ever Dies — Kamelot"))
        assertTrue(text.contains("Perfil: Calibrado (Recomendado)"))
        val back = TxReport.parse(text)
        assertNotNull(back)
        assertEquals("Nothing Ever Dies", back!!.title)
        assertEquals("Kamelot", back.artist)
        assertEquals(r.lines.size, back.lines.size)
        assertEquals(listOf("Pós-processamento em 30 ms"), back.post)
        assertEquals(floor(r.atMs / 60000.0), floor(back.atMs / 60000.0), 0.0)
    }
}
