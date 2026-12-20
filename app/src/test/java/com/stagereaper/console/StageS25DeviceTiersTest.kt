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
}
