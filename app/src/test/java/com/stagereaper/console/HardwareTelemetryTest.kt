package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v6.3: leitura de /proc/self/statm e /proc/self/stat do monitor de hardware (HUD). */
class HardwareTelemetryTest {
    @Test
    fun rssComesFromSecondStatmField() {
        assertEquals(409_600L * 4096, HardwareTelemetryMonitor.parseStatmRss("2097152 409600 30000 10 0 500000 0\n", 4096))
        assertNull(HardwareTelemetryMonitor.parseStatmRss("", 4096))
    }

    @Test
    fun cpuTicksSurviveSpacesAndParenthesesInTheProcessName() {
        val stat = "12345 (com.stagereaper (x) app) S 1 2 3 4 5 6 7 8 9 10 250 75 0 0 20 0 30 0 100 0 0"
        assertEquals(325L, HardwareTelemetryMonitor.parseStatCpuTicks(stat))
        assertNull(HardwareTelemetryMonitor.parseStatCpuTicks("lixo"))
    }

    @Test
    fun cpuPercentIsRelativeToAllCores() {
        // 150 ticks (100 Hz) em 1,5 s = 1 núcleo cheio; 8 núcleos → 12,5%
        assertEquals(12.5, HardwareTelemetryMonitor.cpuPercent(150, 100, 1500, 8), 1e-9)
        assertEquals(100.0, HardwareTelemetryMonitor.cpuPercent(10_000, 100, 1000, 2), 1e-9)
        assertEquals(0.0, HardwareTelemetryMonitor.cpuPercent(10, 100, 0, 8), 1e-9)
    }

    @Test
    fun alertAbove85Percent() {
        val gb = 1_073_741_824L
        val calm = HardwareTelemetryMonitor.Sample(gb * 16 / 10, gb * 109 / 10, gb * 5, 20.0, 35.0, 8)
        assertFalse(calm.alert)
        assertEquals("RAM 1.6/10.9 GB · CPU 20% · 35°C", HardwareTelemetryMonitor.compactLine(calm))
        assertTrue(calm.copy(cpuPct = 90.0).alert)
        assertTrue(calm.copy(availRamBytes = gb).alert)
    }
}
