package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageS25DeviceTiersTest {
    @Test
    fun s25IsTopWithNMinus1ThreadsAndHeadroomThresholds() {
        val p = DeviceTiers.policy(11.0, 8, 35)          // S25: 12 GB nominais ≈ 11 GB informados, 8 núcleos, Android 15
        assertEquals(DeviceTiers.Tier.TOPO, p.tier)
        assertEquals(PerfTier.ESTUDIO_HD, p.perf)
        assertEquals(7, p.threads)
        assertEquals(StudioThermalMode.SUSTENTADO, p.mode)
        assertEquals(DeviceTiers.Thermal.HEADROOM_LIMIARES, p.thermal)
        assertTrue(DeviceTiers.line(p).contains("faixa Topo"))
    }

    @Test
    fun tiersFollowRealRamCoresAndSdk() {
        assertEquals(DeviceTiers.Tier.INTERMEDIARIO, DeviceTiers.tier(7.4, 8))
        assertEquals(DeviceTiers.Tier.ENTRADA, DeviceTiers.tier(3.6, 8))
        assertEquals(DeviceTiers.Tier.ENTRADA, DeviceTiers.tier(11.0, 4))    // RAM de topo, mas 4 núcleos
        assertEquals(DeviceTiers.Thermal.BATERIA, DeviceTiers.thermal(29))
        assertEquals(DeviceTiers.Thermal.HEADROOM, DeviceTiers.thermal(33))
        val e = DeviceTiers.policy(3.6, 8, 29)
        assertEquals(StudioThermalMode.FRIO, e.mode)
        assertEquals(2, e.threads)
        // orçamento pela RAM livre real: (avail − limite) × fração
        val gb = 1_073_741_824L
        assertEquals((1.5 * gb * 0.6).toLong(), DeviceTiers.ramBudgetBytes(DeviceTiers.policy(11.0, 8, 35), 2 * gb, gb / 2))
        assertEquals(0L, DeviceTiers.ramBudgetBytes(e, gb / 4, gb / 2))
    }

    // V7.5 (S25 F9): 6 GB físicos com 8 núcleos não caem em Entrada; medium cabe com a RAM que o S25 tinha
    @Test
    fun sixGbPhonesAreIntermediateAndMediumFitsWithTheMeasuredWeights() {
        for (visible in listOf(5.1, 5.4)) {
            assertEquals(DeviceTiers.Tier.INTERMEDIARIO, DeviceTiers.tier(visible, 8))
            assertEquals(4, DeviceTiers.policy(visible, 8, 34).threads)
            assertEquals(PerfTier.EQUILIBRADO, DevicePerformanceProfile.recommended(DevicePerformanceProfile.Hardware(visible, 8, "", "")))
        }
        assertEquals(PerfTier.LEVE, DevicePerformanceProfile.recommended(DevicePerformanceProfile.Hardware(3.6, 8, "", "")))
        val gb = 1_073_741_824.0
        val medium = StudioMuScriptorStore.Variant.MEDIUM
        // Dragon Ring: 308 MB de pesos nativos + 211 MB de KV (Kamelot 316 MB) cabem com folga na estimativa
        assertTrue(MuBudget.estimateBytes(medium) >= (308 + 316) * 1_048_576L)
        assertTrue("1,49 GB livres não derrubam mais para o small", MuBudget.fits(medium, MuBudget.Mem((1.49 * gb).toLong(), 0L, (11.2 * gb).toLong())))
        assertTrue(MuBudget.describe(medium, MuBudget.Mem((1.49 * gb).toLong(), 0L, (11.2 * gb).toLong()), 1).contains("pesos ×1.25"))
    }

    // V7.5 (S25 G1): o aviso do sistema só derruba a variante com a RAM livre REAL abaixo do piso
    @Test
    fun aMemoryWarningOnlyAbortsWhenRealFreeRamIsBelowTheFloor() {
        val gb = 1_073_741_824L
        assertTrue(StudioMemoryPressure.isCritical(80) && StudioMemoryPressure.isCritical(15))
        assertTrue(!StudioMemoryPressure.isCritical(20) && !StudioMemoryPressure.isCritical(40))
        val floorMedium = StudioMemoryPressure.floorBytes(MuBudget.kvPeakBytes(StudioMuScriptorStore.Variant.MEDIUM))
        assertEquals(StudioMemoryPressure.MIN_FLOOR_BYTES, floorMedium)            // KV do medium (0,38 GB) < 0,70 GB
        assertTrue(StudioMemoryPressure.floorBytes(MuBudget.kvPeakBytes(StudioMuScriptorStore.Variant.LARGE)) > floorMedium)
        StudioMemoryPressure.events.clear()
        // 21/12: onTrimMemory 80 com 1,65 GB livres → segue (antes derrubava o medium direto para o Basic Pitch)
        StudioMemoryPressure.onTrim(80)
        assertEquals(null, StudioMemoryPressure.check((1.65 * gb).toLong(), floorMedium))
        assertTrue(StudioMemoryPressure.events.single(), StudioMemoryPressure.events.single().contains("onTrimMemory 80 · RAM livre 1.65 GB ≥ piso 0.68 GB → segue"))
        assertEquals(null, StudioMemoryPressure.pending)
        // RAM curta de verdade: desce
        StudioMemoryPressure.onTrim(80, "onLowMemory")
        val abort = StudioMemoryPressure.check((0.40 * gb).toLong(), floorMedium)
        assertTrue(abort!!, abort.contains("onLowMemory 80") && abort.contains("desce de variante"))
        // leitura ilegível nunca derruba; aviso não crítico nem fica pendente
        StudioMemoryPressure.onTrim(15)
        assertEquals(null, StudioMemoryPressure.check(null, floorMedium))
        StudioMemoryPressure.onTrim(20)
        assertEquals(null, StudioMemoryPressure.pending)
        // o runChain desce para o small, registra o tempo da tentativa e avisa quando não há small
        val log = ArrayList<String>()
        val used = kotlinx.coroutines.runBlocking {
            MuBudget.runChain(listOf(StudioMuScriptorStore.Variant.MEDIUM, StudioMuScriptorStore.Variant.SMALL),
                mem = { MuBudget.Mem(8L shl 30, 0L, 12L shl 30) }, log = { log.add(it) }, pause = {}) { v ->
                if (v == StudioMuScriptorStore.Variant.MEDIUM) throw MuMemoryPressure("Memória: teste")
            }
        }
        assertEquals(StudioMuScriptorStore.Variant.SMALL, used)
        assertTrue(log.toString(), log.any { Regex("falhou após \\d+\\.\\d s \\(Memória: teste\\) — tentando MuScriptor small").containsMatchIn(it) })
        assertTrue(MuBudget.missingSmallWarning(StudioMuScriptorStore.Variant.MEDIUM, setOf(StudioMuScriptorStore.Variant.MEDIUM))!!.contains("cai direto no Basic Pitch"))
        assertEquals(null, MuBudget.missingSmallWarning(StudioMuScriptorStore.Variant.MEDIUM, StudioMuScriptorStore.Variant.entries))
        assertEquals(null, MuBudget.missingSmallWarning(StudioMuScriptorStore.Variant.SMALL, emptySet()))
    }
}
