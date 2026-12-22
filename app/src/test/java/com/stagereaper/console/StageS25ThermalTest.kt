package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25 L3.1/L3.2): governador por headroom (ADPF) com degraus 7→6→5→4 e modos Frio / Sustentado / Máximo. */
class StageS25ThermalTest {
    private fun read(h: Float?, batt: Double? = 44.2, status: Int = -1, bg: Boolean = false) = MuThreads.Reading(batt, bg, h, status)

    @Test
    fun batteryAt44AfterDemucsNoLongerPinsTheWholeSongAt6Threads() {
        // relatório do S25: bateria 44,2 °C desde o 1º bloco → "blocos por threads — 6: 44" (governador só pela bateria)
        val old = MuThreads.Governor()
        assertTrue((0 until 44).all { old.update(MuThreads.Reading(44.2, false)) == MuThreads.Level.WARM })
        // com headroom folgado o chip não está quente: fica no topo (calibra 6/7) e o spin vale
        val ladder = ThermalLadder.rungs(7)
        assertEquals(listOf(7, 6, 5, 4), ladder)
        val g = ThermalLadder.Governor(StudioThermalMode.SUSTENTADO, ladder.size, ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO))
        assertTrue((0 until 44).all { g.update(read(0.45f)) == 0 })
        assertEquals("headroom", g.source)
        assertTrue(ThermalLadder.spin(StudioThermalMode.SUSTENTADO, 0))
    }

    @Test
    fun ladderStepsDown7654AndClimbsOneRungAtATimeWithHysteresis() {
        val t = ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO)   // 0.70 / 0.80 / 0.90
        val g = ThermalLadder.Governor(StudioThermalMode.SUSTENTADO, 4, t)
        assertEquals(0, g.update(read(0.60f)))
        assertEquals(1, g.update(read(0.72f)))
        assertEquals(2, g.update(read(0.81f)))
        assertEquals(3, g.update(read(0.95f)))
        assertEquals(3, g.update(read(0.86f)))     // abaixo de 0,90 mas dentro da histerese: segura no 4
        assertEquals(2, g.update(read(0.80f)))     // < 0,90 − 0,08: sobe UM degrau
        assertEquals(1, g.update(read(0.50f)))     // mesmo muito frio, sobe um de cada vez
        assertEquals(0, g.update(read(0.50f)))
        val measured = mapOf(6 to 30.0, 7 to 27.0)
        assertEquals(7, ThermalLadder.threadsFor(0, listOf(7, 6, 5, 4), 7, measured))
        assertEquals(6, ThermalLadder.threadsFor(1, listOf(7, 6, 5, 4), 7, measured))
        assertEquals(5, ThermalLadder.threadsFor(2, listOf(7, 6, 5, 4), 7, measured))
        assertEquals(4, ThermalLadder.threadsFor(3, listOf(7, 6, 5, 4), 7, measured))
    }

    @Test
    fun statusCrossChecksAndBatteryIsTheFallback() {
        val g = ThermalLadder.Governor(StudioThermalMode.MAXIMO, 4, ThermalLadder.thresholds(StudioThermalMode.MAXIMO))
        assertEquals(1, g.update(read(0.30f, status = android.os.PowerManager.THERMAL_STATUS_MODERATE)))   // MODERATE: no máximo o 2º degrau mesmo com headroom folgado
        assertEquals(3, g.update(read(0.30f, status = android.os.PowerManager.THERMAL_STATUS_SEVERE)))   // SEVERE: piso
        val f = ThermalLadder.Governor(StudioThermalMode.SUSTENTADO, 4, ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO))
        assertEquals(0, f.update(read(null, batt = 38.0)))
        assertEquals(1, f.update(read(null, batt = 44.0)))
        assertEquals(3, f.update(read(null, batt = 47.0)))
        assertEquals("bateria", f.source)
        assertEquals(1, f.update(read(Float.NaN, batt = 44.0)))   // NaN da API (consulta frequente) = sem headroom
        assertTrue(f.summary().contains("Sustentado"))
    }

    @Test
    fun deviceThresholdsAnchorTheCutsAndModesDifferInOrder() {
        val sus = ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO, 0.85f, 1.0f)
        assertEquals(0.75f, sus[0], 1e-6f); assertEquals(0.85f, sus[1], 1e-6f); assertEquals(0.925f, sus[2], 1e-6f)
        for (m in listOf(null to null, 0.85f to 1.0f)) {
            val fr = ThermalLadder.thresholds(StudioThermalMode.FRIO, m.first, m.second)
            val su = ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO, m.first, m.second)
            val mx = ThermalLadder.thresholds(StudioThermalMode.MAXIMO, m.first, m.second)
            for (i in 0..2) assertTrue(fr[i] < su[i] && su[i] < mx[i])
            for (a in listOf(fr, su, mx)) assertTrue(a[0] < a[1] && a[1] < a[2])
        }
        // limiar ilegível do aparelho → valores fixos
        assertEquals(0.70f, ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO, Float.NaN, 1f)[0], 1e-6f)
    }

    @Test
    fun threadCandidatesAndOnnxCapFollowTheMode() {
        assertEquals(listOf(6, 7), ThermalLadder.candidates(8, PerfTier.ESTUDIO_HD, StudioThermalMode.SUSTENTADO))
        assertEquals(listOf(6, 7, 8), ThermalLadder.candidates(8, PerfTier.ESTUDIO_HD, StudioThermalMode.MAXIMO))
        assertEquals(listOf(4, 6), ThermalLadder.candidates(8, PerfTier.ESTUDIO_HD, StudioThermalMode.FRIO))
        assertEquals(listOf(5, 6), ThermalLadder.candidates(6, PerfTier.ESTUDIO_HD, StudioThermalMode.MAXIMO))
        assertEquals(MuThreads.candidates(8, PerfTier.EQUILIBRADO), ThermalLadder.candidates(8, PerfTier.EQUILIBRADO, StudioThermalMode.MAXIMO))
        assertTrue(!ThermalLadder.spin(StudioThermalMode.FRIO, 0))
        assertTrue(!ThermalLadder.spin(StudioThermalMode.MAXIMO, 1))
        assertEquals(6, StudioThermalMode.onnxCap(PerfTier.ESTUDIO_HD, 8, StudioThermalMode.SUSTENTADO))
        assertEquals(8, StudioThermalMode.onnxCap(PerfTier.ESTUDIO_HD, 8, StudioThermalMode.MAXIMO))
        assertEquals(4, StudioThermalMode.onnxCap(PerfTier.ESTUDIO_HD, 8, StudioThermalMode.FRIO))
        assertEquals(PerfTier.EQUILIBRADO.maxThreads, StudioThermalMode.onnxCap(PerfTier.EQUILIBRADO, 8, StudioThermalMode.MAXIMO))
        assertEquals(StudioThermalMode.SUSTENTADO, StudioThermalMode.parse(null))
        assertEquals(StudioThermalMode.MAXIMO, StudioThermalMode.parse("MAXIMO"))
    }

    // V7.5 (S25 L3.3): o relatório do MuScriptor diz onde foi o tempo (medium 1127 s)
    @Test
    fun muTimingLineSplitsMelCondPrefillDecodeAndReopens() {
        val t = MuTiming()
        t.melMs = 12_000; t.condMs = 30_000; t.prefillMs = 95_000; t.decodeMs = 980_000; t.tokens = 35_000
        t.reopens = 2; t.reopenMs = 9_000
        val line = t.line(612L * 1_048_576)
        assertTrue(line, line.contains("mel 12.0 s") && line.contains("prefill 95.0 s") && line.contains("decode 980.0 s"))
        assertTrue(line, line.contains("28.0 ms/token") && line.contains("reaberturas do lm 2 em 9.0 s"))
        assertTrue(line, line.contains("pesos na RAM nativa 612 MB (medido)"))
        t.reset()
        assertTrue(t.line(0).contains("n/d") && !t.line(0).contains("pesos"))
    }

    // V7.5 (S25 F8): serviço em primeiro plano não é segundo plano; só o modo Frio corta por estar fora da tela
    @Test
    fun foregroundServiceIsNotBackgroundAndOnlyColdModeCutsForBackground() {
        val fg = 100; val fgs = 125; val cached = 400
        for (m in StudioThermalMode.entries) {
            assertTrue(!ThermalLadder.isBackground(fg, m))
            assertTrue("serviço em primeiro plano em ${m.label}", !ThermalLadder.isBackground(fgs, m))
        }
        assertTrue(ThermalLadder.isBackground(cached, StudioThermalMode.FRIO))
        assertTrue(!ThermalLadder.isBackground(cached, StudioThermalMode.SUSTENTADO))
        // e o governador com headroom folgado e "fora da tela" segue no topo
        val g = ThermalLadder.Governor(StudioThermalMode.SUSTENTADO, 4, ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO))
        assertEquals(0, g.update(MuThreads.Reading(38.0, ThermalLadder.isBackground(fgs, StudioThermalMode.SUSTENTADO), 0.3f, 0)))
    }

    // Dragon Ring: 916 s − (mel 4,2 + cond 0,6 + prefill 72,1 + decode 771,6 + reaberturas 3,8) = 63,7 s fora das fases
    @Test
    fun outsideLineClosesTheMuScriptorTotal() {
        val t = MuTiming()
        t.melMs = 4_200; t.condMs = 600; t.prefillMs = 72_100; t.decodeMs = 771_600; t.reopenMs = 3_800
        t.openMs = 21_000; t.relabelMs = 38_000
        val line = t.outsideLine(916_000)
        assertTrue(line, line.contains("abertura das sessões 21.0 s") && line.contains("rótulo pelo stem 38.0 s") && line.contains("resto 4.7 s"))
        assertEquals(916_000L - 4_700L, t.measuredMs())
        // janela de Hann reaproveitada: valores idênticos aos da fórmula
        val h = MuRelabel.hannOf(1024)
        assertTrue(h === MuRelabel.hannOf(1024))
        assertEquals(0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * 300 / 1023), h[300], 0.0)
    }

    // V7.6: relatório com os limiares MODERATE/SEVERE da API 35 e o tempo gasto em cada degrau de threads
    @Test
    fun thermalReportShowsDeviceThresholdsAndTimePerRung() {
        val line = ThermalLadder.configLine(linkedMapOf("6+spin" to 25, "4" to 37), mapOf("6+spin" to 310_000L, "4" to 504_000L), 3)
        assertTrue(line, line.contains("6 com spin: 25 (310 s)") && line.contains("4: 37 (504 s)") && line.contains("trocas de degrau térmico: 3"))
        val t = ThermalLadder.thresholdsLine(0.85f, 1.0f, StudioThermalMode.SUSTENTADO)
        assertTrue(t, t.contains("moderado 0.85 · severo 1.00") && t.contains("Sustentado"))
        val nd = ThermalLadder.thresholdsLine(null, null, StudioThermalMode.SUSTENTADO)
        assertTrue(nd, nd.contains("moderado n/d · severo n/d"))
        assertEquals(ThermalLadder.thresholds(StudioThermalMode.SUSTENTADO, 0.85f, 1.0f).size, t.substringAfter("headroom ").split(" / ").size)
    }
}
