package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25 G3): escolhas do painel sobrevivem a fechar/abrir; XNNPACK sem disputa de threads com o ORT. */
class StageS25PanelTest {
    @Test
    fun manualEnginesAndAccelerationSurviveReopeningThePanel() {
        val chosen = mapOf(StudioTranscriber.Part.VOCALS to TxEngine.MUSCRIPTOR, StudioTranscriber.Part.BASS to TxEngine.BASIC_PITCH)
        val raw = StudioPanelPrefs.encodeEngines(chosen)
        assertEquals(chosen, StudioPanelPrefs.decodeEngines(raw))
        assertEquals(emptyMap<StudioTranscriber.Part, TxEngine>(), StudioPanelPrefs.decodeEngines("lixo;VOCALS=NAO_EXISTE"))
        // ao abrir: o salvo vale se ainda disponível; senão a sugestão do perfil
        assertEquals(TxEngine.MUSCRIPTOR, StudioPanelPrefs.resolve(TxEngine.MUSCRIPTOR, { true }) { TxEngine.PESTO })
        assertEquals(TxEngine.PESTO, StudioPanelPrefs.resolve(TxEngine.MUSCRIPTOR, { false }) { TxEngine.PESTO })
        assertEquals(TxEngine.PESTO, StudioPanelPrefs.resolve<TxEngine>(null, { true }) { TxEngine.PESTO })
        assertEquals(StudioAccel.CPU, StudioPanelPrefs.parseAccel("CPU"))
        assertEquals(StudioAccel.AUTO, StudioPanelPrefs.parseAccel(null))
    }

    @Test
    fun xnnpackKeepsOrtAtOneThreadWithoutSpinAndTheReportShowsRequestedVsReal() {
        assertEquals(1, XnnPolicy.ortThreads(6, 1))
        assertEquals(3, XnnPolicy.demucsOrtThreads(6))
        assertEquals(6, XnnPolicy.ortThreads(6, 99))
        assertEquals("pedido Auto → XNNPACK 6 threads + ORT 1 sem spin", XnnPolicy.label(StudioAccel.AUTO, StudioAccel.AUTO, true, 6, 1, true))
        assertEquals("pedido CPU → CPU 6 threads", XnnPolicy.label(StudioAccel.CPU, StudioAccel.CPU, false, 6, 6, false))
        // MuScriptor: Auto pedido, CPU fp32 real (com spin)
        assertEquals("pedido Auto → CPU 7 threads · spin", XnnPolicy.label(StudioAccel.AUTO, StudioAccel.CPU, false, 7, 7, true))
        assertTrue(XnnPolicy.label(StudioAccel.NNAPI, StudioAccel.AUTO, true, 6, 3, false).startsWith("pedido NNAPI → XNNPACK"))
    }
}
