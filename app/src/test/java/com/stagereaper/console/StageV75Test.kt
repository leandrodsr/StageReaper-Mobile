package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer

/**
 * V7.5 (sintético): cadastro universal (StageRegistry), medidor de pico com Peak Hold/CLIP, filtro de pratos do ADTOF
 * (crash duplo rápido × cauda contínua) e estados das sub-abas / Cockpit do Palco.
 */
class StageV75Test {

    // ------------------------------------------------------------------ cadastro universal

    private val momix = GearSetup(deviceNickname = "Samsung S25", usbInterfaceNickname = "Joyo Momix", mainOutput = "Behringer XR12")

    @Test
    fun registeredNamesWinOverDetectedAndGenericOnes() {
        assertEquals("Samsung S25", StageRegistry.deviceName(momix, "SM-S931B"))
        assertEquals("SM-S931B", StageRegistry.deviceName(GearSetup(), "SM-S931B"))
        assertEquals(GearLabels.DEVICE, StageRegistry.deviceName(GearSetup(), null))
        assertEquals("Joyo Momix", StageRegistry.usbName(momix, "USB Audio CODEC", "SM-S931B"))
        assertEquals("USB Audio CODEC", StageRegistry.usbName(GearSetup(), "USB Audio CODEC", "SM-S931B"))
        assertEquals("rota USB devolvendo o modelo do celular", GearLabels.USB_INTERFACE,
            StageRegistry.usbName(GearSetup(), "SM-S931B", "SM-S931B"))
    }

    @Test
    fun inputChipNamesTheDeviceOrTheInterfaceNeverAGenericMic() {
        assertEquals("IN: Samsung S25", StageRegistry.inChip(StageRegistry.inputSource(momix, false, null, "SM-S931B"), true, true))
        assertEquals("IN: Joyo Momix", StageRegistry.inChip(StageRegistry.inputSource(momix, true, "USB Audio", "SM-S931B"), true, true))
        assertEquals("IN: OFF", StageRegistry.inChip("Samsung S25", false, false))
        assertTrue(StageRegistry.inChip("Samsung S25", true, false).startsWith("IN: Samsung S25"))
        val before = GearLabels.setup
        try {
            GearLabels.setup = momix
            assertEquals("Samsung S25", GearLabels.inputLabel(false, "USB Audio", "SM-S931B"))
            assertEquals("Joyo Momix", GearLabels.inputLabel(true, "USB Audio", "SM-S931B"))
        } finally {
            GearLabels.setup = before
        }
    }

    @Test
    fun outputChipShowsDestinationAndChannelsTogether() {
        val lr = NativeAudioBridge.ROUTE_LR
        val l = NativeAudioBridge.ROUTE_L
        val r = NativeAudioBridge.ROUTE_R
        val phone = StageRegistry.outputDestination(momix, usbOut = false, wired = false, productName = null, model = "SM-S931B")
        assertEquals("OUT: Samsung S25 • LR", StageRegistry.outChip(phone, lr, lr, enabled = true, active = true))
        val usb = StageRegistry.outputDestination(momix, usbOut = true, wired = false, productName = "USB Audio", model = "SM-S931B")
        assertEquals("OUT: Joyo Momix • L=VS / R=Click", StageRegistry.outChip(usb, l, r, enabled = true, active = true))
        assertEquals("L=Click / R=VS", StageRegistry.channelLabel(r, l))
        assertEquals("VS LR / R=Click", StageRegistry.channelLabel(lr, r))
        assertEquals("VS mudo / Click LR", StageRegistry.channelLabel(NativeAudioBridge.ROUTE_MUTE, lr))
        assertEquals("OUT: MUDO", StageRegistry.outChip(usb, lr, lr, enabled = false, active = false))
        assertEquals("Samsung S25 (P2)", StageRegistry.outputDestination(momix, usbOut = false, wired = true, productName = null, model = null))
    }

    @Test
    fun bandAndProfileKeepTheSameIdentityFormatEverywhere() {
        assertEquals("TH • Thriller", StageRegistry.bandChip("Thriller"))
        assertEquals("LR • Leandro", StageRegistry.profileChip("Leandro Rodrigues"))
        assertEquals("LR", StageRegistry.initials("Leandro Rodrigues"))
        assertEquals("AC", StageRegistry.initials("AC/DC"))
        assertEquals("SR", StageRegistry.initials("   "))
        assertEquals(StageRegistry.NO_BAND, StageRegistry.bandChip(null))
        assertEquals(StageRegistry.NO_PROFILE, StageRegistry.profileChip(""))
    }

    @Test
    fun reportsCarryTheRegisteredEquipment() {
        assertEquals(" · aparelho Samsung S25 · interface Joyo Momix · mesa Behringer XR12",
            StageRegistry.equipmentSuffix(momix, "SM-S931B", "USB Audio", usbConnected = true))
        assertEquals(" · aparelho SM-S931B", StageRegistry.equipmentSuffix(GearSetup(), "SM-S931B"))
        val before = GearLabels.setup
        val model = StageRegistry.model
        try {
            GearLabels.setup = GearSetup()
            StageRegistry.model = null
            assertEquals("JVM sem modelo e sem apelido: relatório inalterado", "", StageRegistry.reportEquipment())
            GearLabels.setup = momix
            assertTrue(StageRegistry.reportEquipment().contains("aparelho Samsung S25"))
        } finally {
            GearLabels.setup = before
            StageRegistry.model = model
        }
    }

    @Test
    fun routingIsPublishedForTheHeaderSheet() {
        var vs = -1
        var click = -1
        StageRegistry.publishRouting(NativeAudioBridge.ROUTE_L, NativeAudioBridge.ROUTE_R, { vs = it }, { click = it })
        assertEquals(NativeAudioBridge.ROUTE_L, StageRegistry.vsRoute.intValue)
        assertEquals(NativeAudioBridge.ROUTE_R, StageRegistry.clickRoute.intValue)
        StageRegistry.onVsRoute(NativeAudioBridge.ROUTE_LR)
        StageRegistry.onClickRoute(NativeAudioBridge.ROUTE_LR)
        assertEquals(NativeAudioBridge.ROUTE_LR, vs)
        assertEquals(NativeAudioBridge.ROUTE_LR, click)
        StageRegistry.publishRouting(NativeAudioBridge.ROUTE_LR, NativeAudioBridge.ROUTE_LR, {}, {})
    }

    // ------------------------------------------------------------------ medidor de pico

    @Test
    fun peakHoldStaysOneAndAHalfSecondsThenFallsSmoothly() {
        val m = PeakMeterModel()
        m.update(-10f, 1000)
        assertEquals(-10f, m.levelDb, 0f)
        assertEquals(-10f, m.peakDb, 0f)
        m.update(-40f, 1100)
        assertEquals("retorno suave (26 dB/s)", -12.6f, m.levelDb, 0.01f)
        m.update(-40f, 2400)
        assertEquals("1,4 s depois: pico ainda segurado", -10f, m.peakDb, 0f)
        m.update(-40f, 2600)
        assertTrue("passou de 1,5 s: o pico desce devagar (${m.peakDb})", m.peakDb < -10f && m.peakDb > -40f)
        repeat(60) { m.update(-40f, 2600L + (it + 1) * 100L) }
        assertEquals("pico assenta no nível", -40f, m.peakDb, 0.01f)
        m.update(-6f, 9000)
        assertEquals("ataque instantâneo", -6f, m.levelDb, 0f)
    }

    @Test
    fun clipLedLatchesFourSecondsAndClearsOnTap() {
        val m = PeakMeterModel()
        m.update(-1f, 1000)
        assertFalse("-1 dBFS ainda não é CLIP", m.clipActive(1000))
        m.update(-0.3f, 5000)
        assertTrue(m.clipActive(5000))
        m.update(-30f, 6000)
        assertTrue("retido mesmo com o sinal baixo", m.clipActive(8999))
        assertFalse(m.clipActive(9000))
        m.update(0f, 10_000)
        assertTrue(m.clipActive(10_001))
        m.clearClip()
        assertFalse("toque apaga na hora", m.clipActive(10_002))
        m.update(Float.NaN, 10_100)
        assertFalse(m.clipActive(10_100))
    }

    @Test
    fun meterZonesScaleAndReadout() {
        assertEquals(0, PeakMeterModel.zone(-20f))
        assertEquals(1, PeakMeterModel.zone(-12f))
        assertEquals(1, PeakMeterModel.zone(-5f))
        assertEquals(2, PeakMeterModel.zone(-3f))
        assertEquals(2, PeakMeterModel.zone(0f))
        assertEquals(0f, PeakMeterModel.fraction(-60f), 0f)
        assertEquals(0.75f, PeakMeterModel.fraction(-12f), 1e-6f)
        assertEquals(1f, PeakMeterModel.fraction(3f), 0f)
        assertEquals("-14 dB", PeakMeterModel.readout(-14.2f, false))
        assertEquals("-3 dB", PeakMeterModel.readout(-3f, false))
        assertEquals("CLIP!", PeakMeterModel.readout(-0.2f, true))
        assertEquals("-∞ dB", PeakMeterModel.readout(-48f, false))
        assertEquals(0, tempColorLevel(null))
        assertEquals(0, tempColorLevel(34.0))
        assertEquals(1, tempColorLevel(42.0))
        assertEquals(2, tempColorLevel(46.0))
    }

    // ------------------------------------------------------------------ pratos do ADTOF

    private fun curve(frames: Int, vararg points: Pair<Int, Float>): FloatArray =
        FloatArray(frames).also { c -> for ((i, v) in points) c[i] = v }

    @Test
    fun aFastDoubleCrashSurvivesTheRefractoryPeriod() {
        // 0,9 → vale 0,3 → 0,85 a 100 ms: re-ataque real (proeminência 0,55 ≥ 0,25)
        val c = curve(300, 99 to 0.5f, 100 to 0.9f, 101 to 0.6f, 105 to 0.3f, 109 to 0.6f, 110 to 0.85f, 111 to 0.4f)
        for (i in 102..104) c[i] = 0.45f
        for (i in 106..108) c[i] = 0.4f
        val p = CymbalCalib.pick(c, DoubleArray(0))
        assertEquals(listOf(1.0, 1.1), p.map { Math.round(it.sec * 100) / 100.0 })
        assertEquals(listOf(CymbalCalib.CRASH, CymbalCalib.CRASH_2), CymbalCalib.classify(p).toList())
    }

    @Test
    fun aContinuousWashWiggleInsideTheRefractoryIsNotANewHit() {
        val c = FloatArray(300)
        c[150] = 0.9f
        for (i in 151..157) c[i] = 0.7f - (i - 151) * 0.003f      // cauda descendo devagar até ~0,68
        c[158] = 0.75f                                              // ondulação 80 ms depois, 0,07 acima do vale
        for (i in 159..170) c[i] = 0.7f
        val p = CymbalCalib.pick(c, DoubleArray(0))
        assertEquals(listOf(1.5), p.map { it.sec })
    }

    @Test
    fun thresholdOpensNextToKickOrSnareAndTightensElsewhere() {
        val c = curve(400, 200 to 0.5f, 300 to 0.5f)
        val p = CymbalCalib.pick(c, doubleArrayOf(2.02))
        assertEquals("0,5 a 20 ms do bumbo passa (≥ 0,42); longe dele não (< 0,58)", listOf(2.0), p.map { it.sec })
        assertTrue(CymbalCalib.nearAnchor(doubleArrayOf(1.0, 2.0), 2.034))
        assertFalse(CymbalCalib.nearAnchor(doubleArrayOf(1.0, 2.0), 2.04))
        assertFalse(CymbalCalib.nearAnchor(DoubleArray(0), 2.0))
    }

    private fun noise(n: Int, amp: Float, seed: Long): FloatArray {
        var s = seed
        return FloatArray(n) {
            s = s * 6364136223846793005L + 1442695040888963407L
            ((s ushr 40).toInt() / 16777216f * 2f - 1f) * amp
        }
    }

    @Test
    fun highBandTransientSeparatesAnAttackFromTheWash() {
        val sr = 44100
        val wash = noise(sr, 0.05f, 7)
        assertTrue("cauda contínua: razão ~1 (${CymbalCalib.transientRatio(FloatBuffer.wrap(wash), sr, 0.5)})",
            CymbalCalib.transientRatio(FloatBuffer.wrap(wash), sr, 0.5) < CymbalCalib.TRANSIENT_RATIO)
        val hit = wash.copyOf()
        val burst = noise((0.05 * sr).toInt(), 0.6f, 11)
        for (i in burst.indices) hit[sr / 2 + i] += burst[i] * (1f - i.toFloat() / burst.size)
        assertTrue("ataque novo: razão alta", CymbalCalib.transientRatio(FloatBuffer.wrap(hit), sr, 0.5) >= CymbalCalib.TRANSIENT_RATIO)
    }

    @Test
    fun regularRideConductionVersusAccentedCrashes() {
        val ride = (0 until 6).map { CymbalCalib.Pick(10.0 + it * 0.3, 0.6f, 0.2f) }
        val keys = CymbalCalib.classify(ride)
        assertEquals(CymbalCalib.CRASH, keys.first())
        assertTrue((1..4).all { keys[it] == CymbalCalib.RIDE })
        // V7.5 (S25): condução forte e regular (metal) é ride; o acento que se destaca dos vizinhos é crash
        val loudRide = (0 until 8).map { CymbalCalib.Pick(1.0 + it * 0.176, 0.9f, 0.8f) }
        assertTrue("condução forte regular vira ride", (1..6).all { CymbalCalib.classify(loudRide)[it] == CymbalCalib.RIDE })
        val accent = loudRide.toMutableList().also { it[4] = CymbalCalib.Pick(it[4].sec, 1f, 1f) }
        assertEquals("acento que sobressai é crash", CymbalCalib.CRASH, CymbalCalib.classify(accent)[4])
        val irregular = listOf(CymbalCalib.Pick(1.0, 0.9f, 0.8f), CymbalCalib.Pick(1.3, 0.9f, 0.8f), CymbalCalib.Pick(2.4, 0.9f, 0.8f))
        assertTrue("sem condução regular não há ride", CymbalCalib.classify(irregular).none { it == CymbalCalib.RIDE })
        assertEquals(55, CymbalCalib.velocity(0.2f))
        assertEquals(55, CymbalCalib.velocity(0.42f))
        assertEquals(91, CymbalCalib.velocity(0.71f))
        assertEquals(127, CymbalCalib.velocity(1f))
        assertTrue(CymbalCalib.isCymbal(51) && CymbalCalib.isCymbal(57) && !CymbalCalib.isCymbal(42))
    }

    @Test
    fun refineReplacesOnlyTheCymbalsOfTheCppPicker() {
        val frames = 300
        val act = FloatArray(frames * StudioDrumNet.CLASSES)
        act[100 * StudioDrumNet.CLASSES + CymbalCalib.CYMBAL_CLASS] = 0.5f      // crash junto do bumbo (limiar aberto)
        val raw = floatArrayOf(1.0f, 36f, 0.8f, 2.0f, 49f, 0.31f, 2.5f, 42f, 0.4f)
        val r = CymbalCalib.refine(raw, act, frames, null, 44100)
        val keys = (0 until r.triples.size / 3).map { r.triples[it * 3 + 1].toInt() }
        val times = (0 until r.triples.size / 3).map { r.triples[it * 3] }
        assertEquals(listOf(36, 49, 42), keys)
        assertEquals(listOf(1.0f, 1.0f, 2.5f), times)
        assertEquals(1, r.crashes)
        assertEquals(0, r.washDropped)
        assertTrue(CymbalCalib.report(r).contains("1 crash"))
    }

    // ------------------------------------------------------------------ sub-abas e Cockpit

    @Test
    fun palcoHasFiveFixedSubTabsOnTheReusableSubNav() {
        assertEquals(listOf("Cockpit", "Letra", "Loops", "Mapa", "VS"), PalcoSubTab.entries.map { it.label })
        assertEquals(PalcoSubTab.COCKPIT, PalcoTabsState.DEFAULT)
        assertEquals(PalcoSubTab.COCKPIT, PalcoTabsState.fromIndex(9))
        assertEquals(PalcoSubTab.MAP, PalcoTabsState.fromIndex(3))
        var picked: PalcoSubTab? = null
        val items = PalcoTabsState.navItems(PalcoSubTab.LYRICS, null) { picked = it }
        assertEquals(listOf("cockpit", "letra", "loops", "mapa", "vs"), items.map { it.id })
        assertEquals(listOf(false, true, false, false, false), items.map { it.selected })
        assertTrue(items.all { it.label.length <= 7 && it.icon.isNotEmpty() })
        items[4].onClick()
        assertEquals(PalcoSubTab.VS, picked)
        assertFalse(PalcoTabsState.badge(PalcoSubTab.MAP, null))
        assertFalse(PalcoTabsState.showsMiniTransport(PalcoSubTab.COCKPIT))
        assertTrue(listOf(PalcoSubTab.LYRICS, PalcoSubTab.LOOPS, PalcoSubTab.MAP, PalcoSubTab.VS).all { PalcoTabsState.showsMiniTransport(it) })
        assertEquals(CalibMenu.SUB, CalibMenu.toggle(CalibMenu.NONE, CalibMenu.SUB))
        assertEquals(CalibMenu.NONE, CalibMenu.toggle(CalibMenu.SUB, CalibMenu.SUB))
        assertEquals(CalibMenu.OUT, CalibMenu.toggle(CalibMenu.SUB, CalibMenu.OUT))
    }

    @Test
    fun cockpitShowsTheCurrentBarAndTheDrawerSummary() {
        val grid = BeatgridOps.Grid(DoubleArray(8) { it * 0.5 }, IntArray(8) { it % 4 + 1 }, IntArray(8) { it / 4 + 1 }, BooleanArray(8))
        assertEquals(2 to 2, barProgress(grid, 2.6f))
        assertEquals(1 to 2, barProgress(grid, 0.1f))
        assertNull(barProgress(null, 1f))
        assertEquals("L+R • 1.0x", vsOptionsLabel(NativeAudioBridge.ROUTE_LR, 1.0f))
        assertEquals("L • 0.85x", vsOptionsLabel(NativeAudioBridge.ROUTE_L, 0.85f))
        val m = MetronomeUi(false, 0f, 0, false, 120f, 4, 4, true, 0, 1f, NativeAudioBridge.ROUTE_LR, 2, 0, false)
        val v = PalcoVsUi(null, null, false, emptyList(), false, 0f, 0f, 1f, NativeAudioBridge.ROUTE_LR, 1f, true, 0, false, 0f, 0f,
            true, null)
        assertEquals("Sub 2x • Acento ON • Count-In • Link Click", calibrationSummary(m, v))
        assertTrue(bpmIsWhole(120.02f))
        assertFalse(bpmIsWhole(120.5f))
    }

    // ------------------------------------------------------------------ rolagem (ajuste do teste no S25)

    /** Janelas úteis do S25: em pé ~640 dp abaixo do cabeçalho; deitado ~300 dp. */
    private val portraitDp = 640f
    private val landscapeDp = 300f

    @Test
    fun portraitCockpitFitsAboveTheSubNavAndScrollsWithTheDrawerOpen() {
        assertTrue(PalcoLayout.PORTRAIT_COLUMN_SCROLLS)
        val viewport = portraitDp - StageSubNavSpec.BAR_HEIGHT_DP
        val closed = PalcoLayout.cockpitContentDp(false, false)
        assertTrue("Cockpit em pé cabe sem rolar acima da sub-barra ($closed ≤ $viewport)", closed <= viewport)
        val open = PalcoLayout.cockpitContentDp(false, true)
        assertTrue("com Ajustes aberto ele rola", open > viewport && PalcoLayout.allReachable(open, viewport, true))
        assertFalse("sem rolagem a gaveta cortaria", PalcoLayout.allReachable(open, viewport, false))
    }

    @Test
    fun landscapeCockpitShowsTwoCardsWithTheFadersFullyVisible() {
        // S25 deitado: ~700 dp à direita do trilho global; ~360 dp − barra de status 24 − cabeçalho de 2 linhas ~80
        // − sub-barra densa 40 − margens 2×4 = ~208 dp para os cards
        val width = PalcoSpace.contentWidthDp(700f)
        assertEquals("a barra é horizontal: largura inteira", 700f, width, 0f)
        val ringCard = (width - 8f - 6f) * PalcoSpace.RING_CARD_WEIGHT
        val ring = PalcoSpace.ringDiameterDp(ringCard)
        assertTrue("anel ($ring dp) com folga para \"4/4 • c. 0/155\" (≥ 120 dp)", ring >= 120f)
        assertTrue("anel cabe na altura do card", ring <= 208f - 20f)
        val available = 360f - 24f - 80f - StageSubNavSpec.DENSE_BAR_HEIGHT_DP - 2 * PalcoSpace.LANDSCAPE_OUTER_PAD_DP
        assertTrue("título + VS + TAP/CLICK/VS + Vol. Click + Vol. VS sem corte (${PalcoSpace.transportCardDp()} ≤ $available)",
            PalcoSpace.transportCardDp() <= available)
        assertTrue("≥ 16 dp de folga abaixo das bolinhas dos faders (print do S25 cortava 4–6 dp)",
            available - PalcoSpace.transportCardDp() >= 16f)
        assertTrue("disparos mais baixos que o padrão de 56 dp", PalcoSpace.TRIO_LANDSCAPE_DP < StageUi.MAIN_ACTION_MIN_DP)
        assertTrue(PalcoSpace.cockpitTwoZones(700f))
        assertFalse(PalcoSpace.cockpitTwoZones(360f))
        assertEquals(0.54f, 1f - PalcoSpace.RING_CARD_WEIGHT, 1e-6f)
        assertEquals("Ajustes ▾", PalcoSpace.ajustesLabel(false, 1))
        assertEquals("Ajustes ▴", PalcoSpace.ajustesLabel(true, 1))
        assertEquals("Ajustes 2x ▾", PalcoSpace.ajustesLabel(false, 2))
    }

    @Test
    fun bpmStepsShowTheirDigitsInLandscape() {
        // coluna do Cockpit deitado ~300 dp: 4 passos peso 1 + BPM peso 1,4 + 4 espaços de 6 dp
        val step = (300f - 2 * 10f - 4 * 6f) / (4 + 1.4f)
        for (label in listOf("÷2", "-1", "+1", "×2")) {
            assertTrue("$label cabe inteiro em ${step}dp", PalcoLayout.bpmLabelFits(label, step))
        }
        assertEquals("mínimo garantido mesmo em coluna estreita", 48, PalcoLayout.BPM_STEP_MIN_DP)
        assertEquals(76, PalcoLayout.METER_MIN_DP)
    }

    @Test
    fun ioRoutingSheetScrollsInPortraitAndLandscape() {
        assertTrue(PalcoLayout.IO_SHEET_SCROLLS)
        assertTrue("abre inteiro, sem meia altura", PalcoLayout.IO_SHEET_SKIP_PARTIAL)
        val content = PalcoLayout.ioSheetContentDp()
        val landscapeSheet = 360f - 48f            // altura deitado menos a barra de arrastar do sheet
        assertTrue("deitado os 4 botões de baixo passam da tela ($content dp)", content > landscapeSheet)
        assertTrue(PalcoLayout.allReachable(content, landscapeSheet, PalcoLayout.IO_SHEET_SCROLLS))
        assertTrue("em pé cabe sem rolar", PalcoLayout.allReachable(content, 700f, false))
    }

    @Test
    fun cymbalFilterOffReportsTheModelPeaks() {
        val raw = floatArrayOf(1.0f, 36f, 0.8f, 2.0f, 49f, 0.31f, 2.4f, 49f, 0.5f)
        assertEquals("Pratos (ADTOF padrão): 2 picos de prato do modelo (filtro de 4 etapas desligado).", CymbalCalib.standardReport(raw))
        assertEquals("Filtro Pratos: ON", CymbalFilterPrefs.label(true))
        assertEquals("Filtro Pratos: OFF", CymbalFilterPrefs.label(false))
    }

    // ------------------------------------------------------------------ Palco adaptativo (Modos A / B / C)

    @Test
    fun subNavIsOnTopStandingAndADenseBottomBarLyingDown() {
        assertEquals("S25 em pé: topo da área do Palco", PalcoNavMode.BAR_TOP, PalcoSpace.navMode(360f))
        assertEquals(PalcoNavMode.BAR_TOP, PalcoSpace.navMode(599f))
        assertEquals("S25 deitado: base, 40 dp, ao lado do trilho global", PalcoNavMode.BAR_BOTTOM_DENSE, PalcoSpace.navMode(700f))
        assertEquals("tablet", PalcoNavMode.BAR_BOTTOM_DENSE, PalcoSpace.navMode(900f))
        assertEquals(40, StageSubNavSpec.DENSE_BAR_HEIGHT_DP)
        assertEquals(360f, PalcoSpace.contentWidthDp(360f), 0f)
        assertEquals(586f, PalcoSpace.contentHeightDp(360f, 640f), 0f)
        assertEquals(260f, PalcoSpace.contentHeightDp(700f, 300f), 0f)
        // 5 sub-abas inteiras na barra densa: rótulo + ícone cabem em 1/5 da largura
        val cell = 700f / 5f
        assertTrue(PalcoSubTab.entries.all { PalcoLayout.labelWidthDp(it.label, 12f) + 15f + 5f + 8f <= cell })
    }

    @Test
    fun portraitCockpitShowsBothFadersWithoutScrolling() {
        // S25 em pé, medido no print (1080 × 2340 px, 3 px/dp = 780 dp): status 34 · cabeçalho de 2 linhas ~84 ·
        // sub-barra 66 · barra global 72 · gestos 48
        val available = 780f - 34f - 84f - 66f - 72f - 48f
        assertTrue("anel + VS + disparos + Vol. Click + Vol. VS inteiros (${PalcoSpace.portraitCockpitDp()} ≤ $available)",
            PalcoSpace.portraitCockpitDp() <= available)
        assertTrue(PalcoSpace.PORTRAIT_RING_MAX_DP < PalcoLayout.RING_MAX_DP)
        assertEquals(6f, PalcoSpace.CARD_PAD_V_DP, 0f)
        assertEquals(4f, PalcoSpace.CARD_GAP_DP, 0f)
    }

    @Test
    fun headerHasTwoLinesAndTheProfileMenuHoldsSkinsAndBackup() {
        assertEquals("Tela ON", HeaderMenus.screenLabel(true))
        assertEquals("Tela OFF", HeaderMenus.screenLabel(false))
        assertTrue(HeaderMenus.PROFILE_BACKUP.contains("Exportar / Importar JSON"))
        assertTrue(HeaderMenus.SKINS.contains("🎨"))
        // régua de áudio em 360 dp: IN + OUT nos tetos deixam o medidor (barra + dB + CLIP) com largura útil
        val meter = 360f - 2 * 8f - HeaderMenus.IN_MAX_DP - HeaderMenus.OUT_MAX_DP - 2 * 6f
        assertTrue("medidor com $meter dp", meter >= 120f)
        assertEquals("OUT: S25", StageRegistry.outShortChip("Samsung S25", enabled = true, active = true))
    }

    @Test
    fun bpmStepsNeverLoseTheirDigits() {
        for (label in listOf("÷2", "×2", "-1", "+1")) assertTrue(label, PalcoLayout.bpmLabelFits(label, 56f))
        assertEquals(85f, bpmAfterStep("÷2", 170f), 0f)
        assertEquals(300f, bpmAfterStep("×2", 170f), 0f)
        assertEquals(169f, bpmAfterStep("-1", 170f), 0f)
        assertEquals(171f, bpmAfterStep("+1", 170f), 0f)
        assertEquals(30f, bpmAfterStep("-1", 30f), 0f)
    }

    @Test
    fun outChipShowsOnlyTheShortDeviceName() {
        assertEquals("S25", StageRegistry.shortName("Samsung S25"))
        assertEquals("Momix", StageRegistry.shortName("Joyo Momix"))
        assertEquals("XR12", StageRegistry.shortName("Behringer XR12"))
        assertEquals("S25 (P2)", StageRegistry.shortName("Samsung S25 (P2)"))
        assertEquals("SM-S931B", StageRegistry.shortName("SM-S931B"))
        assertEquals("OUT: S25", StageRegistry.outShortChip("Samsung S25", enabled = true, active = true))
        assertFalse("sem os canais no rótulo", StageRegistry.outShortChip("Samsung S25", true, true).contains("LR"))
        assertEquals("OUT: MUDO", StageRegistry.outShortChip("Samsung S25", enabled = false, active = false))
        assertEquals("OUT: Momix ⚠", StageRegistry.outShortChip("Joyo Momix", enabled = true, active = false))
    }

    @Test
    fun miniTransportBarShowsTempoAndBar() {
        assertEquals("170 BPM • c. 49/155", miniTransportLabel(170f, 49 to 155, null))
        assertEquals("só o Click: compasso do motor", "120 BPM • c. 12", miniTransportLabel(120f, null, 12))
        assertEquals("98.5 BPM", miniTransportLabel(98.5f, null, null))
        assertEquals(46, PalcoLayout.MINI_TRANSPORT_DP)
        assertEquals(254f, PalcoLayout.paneHeightDp(300f, true), 0f)
        assertEquals(300f, PalcoLayout.paneHeightDp(300f, false), 0f)
    }

    // ------------------------------------------------------------------ letra: verso ativo e rolagem automática

    @Test
    fun activeVerseFollowsTheVsOrTheClickAlone() {
        val times = listOf(0f, 10f, 20f, 30f)
        assertEquals(1, LyricsFollow.activeSynced(times, 12f))
        assertEquals(-1, LyricsFollow.activeSynced(times, null))
        // só o Click a 120 BPM em 4/4: compasso 6, tempo 1 → 20 tempos → 10 s
        val click = LyricsFollow.clickPositionSec(6, 1, 4, 120f)
        assertEquals(10f, click!!, 1e-4f)
        assertEquals(10.5f, LyricsFollow.clickPositionSec(6, 2, 4, 120f)!!, 1e-4f)
        assertNull(LyricsFollow.clickPositionSec(0, 1, 4, 120f))
        assertEquals("VS tocando manda", 33f, LyricsFollow.songPositionSec(true, true, 33f, true, click)!!, 0f)
        assertEquals("sem VS, o Click", 10f, LyricsFollow.songPositionSec(false, false, 0f, true, click)!!, 0f)
        assertNull("nada tocando", LyricsFollow.songPositionSec(false, false, 0f, false, null))
        assertEquals(1, LyricsFollow.activeSynced(times, LyricsFollow.songPositionSec(false, false, 0f, true, click)))
        assertEquals(5, LyricsFollow.activePlain(10, 55f, 100f))
        assertEquals(-1, LyricsFollow.activePlain(10, null, 100f))
        assertEquals("centraliza: 4 linhas acima do verso", 6, LyricsFollow.centerTarget(10, 8))
        assertEquals(0, LyricsFollow.centerTarget(2, 8))
    }

    @Test
    fun manualDragPausesAutoScrollForThreeSecondsWithoutTurningItOff() {
        val g = AutoScrollGate()
        assertTrue(g.canAutoScroll(1_000, enabled = true))
        assertFalse("OFF desliga", g.canAutoScroll(1_000, enabled = false))
        g.dragStart()
        assertFalse("arrastando", g.canAutoScroll(1_500, true))
        g.dragEnd(2_000)
        assertFalse("2,9 s depois de soltar", g.canAutoScroll(4_900, true))
        assertTrue("3 s depois volta sozinho", g.canAutoScroll(5_000, true))
        assertEquals(3000L, LyricsFollow.PAUSE_MS)
        val store = MemStore()
        assertTrue("Rolagem Auto vem ON", LyricsFollowPrefs.read(store))
        LyricsFollowPrefs.write(store, false)
        assertFalse(LyricsFollowPrefs.read(store))
        assertEquals("Rolagem Auto: ON", LyricsFollowPrefs.label(true))
        assertEquals("Rolagem Auto: OFF", LyricsFollowPrefs.label(false))
    }

    @Test
    fun ringHasOneSegmentPerPulse() {
        assertEquals(4, PulseRingModel.segments(4, 4, false))
        assertEquals(7, PulseRingModel.segments(7, 8, false))
        assertEquals(6, PulseRingModel.segments(6, 8, false))
        assertEquals("12/8 sentido em 4 tempos pontuados", 4, PulseRingModel.segments(12, 8, true))
        assertEquals(PulseRingModel.sweep(4) + PulseRingModel.GAP_DEG, 90f, 1e-4f)
        assertEquals(-90f + PulseRingModel.GAP_DEG / 2f, PulseRingModel.startAngle(0, 4), 1e-4f)
        assertEquals("4/4 • c. 49/155", PulseRingModel.meterLine(4, 4, 49 to 155))
        assertEquals("7/8", PulseRingModel.meterLine(7, 8, null))
    }

    @Test
    fun ringFlashesOnBeatOneLightsProgressivelyAndClosesTheBar() {
        val start = 1_000_000_000L
        assertEquals(0.5f, PulseRingModel.progress(start + 250_000_000L, start, 120f), 1e-4f)
        assertEquals(1f, PulseRingModel.progress(start + 2_000_000_000L, start, 120f), 0f)
        assertEquals("parado", 0f, PulseRingModel.progress(start, 0L, 120f), 0f)
        assertEquals(1f, PulseRingModel.flash(1, 0f), 0f)
        assertEquals("decaimento suave", 0.25f, PulseRingModel.flash(1, 0.5f), 1e-6f)
        assertEquals(0f, PulseRingModel.flash(2, 0f), 0f)
        assertEquals(3, PulseRingModel.lit(3, 4))
        assertEquals(4, PulseRingModel.lit(9, 4))
        assertEquals(0, PulseRingModel.lit(0, 4))
        assertEquals(0.5f, PulseRingModel.closingWave(4, 4, 0.8f), 1e-5f)
        assertEquals(0f, PulseRingModel.closingWave(4, 4, 0.5f), 0f)
        assertEquals(0f, PulseRingModel.closingWave(3, 4, 0.9f), 0f)
    }

    @Test
    fun amberPreTurnLightsOnlyInTheBarBeforeAMeterOrSectionChange() {
        // compassos de 4, 4, 3 (7/8), 4 tempos — 0,5 s por tempo
        val inBar = intArrayOf(1, 2, 3, 4, 1, 2, 3, 4, 1, 2, 3, 1, 2, 3, 4, 1)
        val barNo = intArrayOf(1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 4, 4, 4, 4, 5)
        val g = BeatgridOps.Grid(DoubleArray(16) { it * 0.5 }, inBar, barNo, BooleanArray(16))
        assertFalse("c. 1 → c. 2: 4 → 4", PulseRingModel.preTurn(g, 0.6))
        assertTrue("c. 2 → c. 3: 4 → 3 (pré-virada)", PulseRingModel.preTurn(g, 2.6))
        assertTrue("c. 3 → c. 4: 3 → 4", PulseRingModel.preTurn(g, 4.2))
        assertFalse("sem compasso seguinte conhecido", PulseRingModel.preTurn(g, 7.6))
        assertFalse(PulseRingModel.preTurn(null, 1.0))
        val sections = BeatgridOps.Grid(DoubleArray(12) { it * 0.5 }, IntArray(12) { it % 4 + 1 }, IntArray(12) { it / 4 + 1 },
            BooleanArray(12) { it >= 8 })
        assertTrue("troca de seção simples → composto", PulseRingModel.preTurn(sections, 2.2))
        assertFalse(PulseRingModel.preTurn(sections, 0.2))
    }

    // ------------------------------------------------------------------ modal Calibrar transcrição

    private class MemStore : CymbalFilterPrefs.Store {
        val map = HashMap<String, Boolean>()
        override fun get(key: String, default: Boolean): Boolean = map[key] ?: default
        override fun put(key: String, value: Boolean) { map[key] = value }
    }

    @Test
    fun adtofCymbalSwitchPersistsAndDrivesTheReport() {
        val store = MemStore()
        assertTrue("ligada por padrão", CymbalFilterPrefs.read(store))
        CymbalFilterPrefs.write(store, false)
        assertFalse(CymbalFilterPrefs.read(store))
        assertEquals(false, store.map[CymbalFilterPrefs.KEY])
        CymbalFilterPrefs.write(store, true)
        assertTrue(CymbalFilterPrefs.read(store))
        assertEquals("Pratos (ADTOF calibrado)", CymbalFilterPrefs.reportTag(true))
        assertEquals("Pratos (ADTOF padrão)", CymbalFilterPrefs.reportTag(false))
        assertTrue(CymbalCalib.standardReport(FloatArray(0)).startsWith(CymbalFilterPrefs.reportTag(false)))
        assertTrue(CymbalFilterPrefs.CARD_SUBTITLE.contains("35 ms"))
        assertEquals("o cartão entra acima do disparo duplo", 1, CALIB_TOGGLES.count { it.adtofAbove })
        assertTrue(CALIB_TOGGLES.first { it.adtofAbove }.title.startsWith("Bateria: disparo duplo"))
    }

    @Test
    fun profileButtonsNeverBreakAWordInHalf() {
        assertEquals("Calibrado" to "Recomendado", profileTitles(TxCalibSettings.Profile.CALIBRATED))
        assertEquals("Cru" to "IA Pura", profileTitles(TxCalibSettings.Profile.RAW))
        for (p in TxCalibSettings.Profile.entries) {
            val (t, sub) = profileTitles(p)
            assertTrue("$t / $sub: no máximo 13 letras por linha", t.length <= 13 && sub.length <= 13)
        }
    }

    // ---------- Etapa 1 do refinamento visual (cápsulas, onda, Mini Player, cabeçalho) ----------

    @Test
    fun capsulesShowTheStopActionOnlyWhenPlayingAndTapShowsTheBpm() {
        assertEquals("CLICK", CapsuleSpec.clickLabel(false))
        assertEquals("■ PARAR", CapsuleSpec.clickLabel(true))
        assertEquals("▶ VS", CapsuleSpec.vsLabel(false, short = true))
        assertEquals("▶ TOCAR VS", CapsuleSpec.vsLabel(false, short = false))
        assertEquals("❚❚ PAUSAR", CapsuleSpec.vsLabel(true, short = true))
        assertEquals("TAP", CapsuleSpec.tapLabel(null))
        assertEquals("TAP 165", CapsuleSpec.tapLabel(164.95f))
        assertTrue("área de toque do fader 44–48 dp", CapsuleSpec.TOUCH_DP in 44f..48f)
        assertTrue(CapsuleSpec.KNOB_DP < CapsuleSpec.TOUCH_DP && CapsuleSpec.TRACK_DP < CapsuleSpec.KNOB_DP)
    }

    @Test
    fun capsuleFaderMapsTheFingerInsideTheKnobRadius() {
        assertEquals(0f, CapsuleSpec.faderValue(5f, 200f, 10f), 0f)
        assertEquals(0.5f, CapsuleSpec.faderValue(100f, 200f, 10f), 1e-6f)
        assertEquals(1f, CapsuleSpec.faderValue(400f, 200f, 10f), 0f)
        assertEquals(0f, CapsuleSpec.faderValue(10f, 10f, 10f), 0f)
    }

    @Test
    fun waveformUsesFewerBarsOnNarrowScreensAndRealPeaks() {
        assertEquals("V7.7: S25 em pé (~340 dp): 52 barras finas", 52, WaveSeek.barCount(340f))
        assertEquals(60, WaveSeek.barCount(900f))
        assertEquals(24, WaveSeek.barCount(60f))
        val w = WaveBands(1.0, byteArrayOf(0, -1, 0, 0), byteArrayOf(0, 0, 0, 127), byteArrayOf(0, 0, 0, 0))
        val p = WaveSeek.peaks(w, 4f, 4)
        assertEquals(0f, p[0], 0f)
        // V7.7.1: média das 3 bandas (o máximo saturava todas as fatias em 1,0)
        assertEquals(1f / 3f, p[1], 1e-6f)
        assertEquals(127f / (3f * 255f), p[3], 1e-6f)
        assertEquals("silêncio continua visível (4 dp)", WaveSeek.MIN_BAR_DP, WaveSeek.barDp(0f, 44f), 1e-6f)
        assertEquals("02:36 • c. 107", WaveSeek.previewLabel(156f, 107))
        assertEquals("00:05", WaveSeek.previewLabel(5f, null))
        assertEquals(0.25f, WaveSeek.fraction(50f, 200f), 1e-6f)
    }

    @Test
    fun meterRulerPulsesOnlyTheCurrentBeat() {
        assertTrue(WaveSeek.rulerAlpha(1, 2, 0f) > WaveSeek.rulerAlpha(0, 2, 0f))
        assertTrue("decai até o próximo tempo", WaveSeek.rulerAlpha(1, 2, 0.9f) < WaveSeek.rulerAlpha(1, 2, 0.1f))
        assertEquals("parado: tudo apagado", WaveSeek.rulerAlpha(0, 0, 0f), WaveSeek.rulerAlpha(3, 0, 0f), 0f)
    }

    @Test
    fun miniPlayerIsCompactAndPrefersTheVsTitle() {
        assertTrue(MiniPlayerSpec.heightDp(false) in 60..68)
        assertTrue(MiniPlayerSpec.heightDp(true) in 48..52)
        assertEquals("04 - Soul Society", MiniPlayerSpec.title("04 - Soul Society", "soul society"))
        assertEquals("soul society", MiniPlayerSpec.title(null, "soul society"))
        assertEquals("Sem VS", MiniPlayerSpec.title(" ", null))
        assertTrue("recuo da micro-onda ≥ raio útil dos cantos", WaveSeekSpec.MICRO_INSET_DP >= MiniPlayerSpec.CORNER_DP - 4)
    }

    @Test
    fun headerExitNeedsTwoTapsAndOutShowsTheArrow() {
        assertEquals("Sair", HeaderMenus.exitLabel(false))
        assertEquals("Sair?", HeaderMenus.exitLabel(true))
        assertFalse("1º toque só arma", HeaderMenus.exitConfirmed(0L, 1000L))
        assertTrue(HeaderMenus.exitConfirmed(1000L, 3500L))
        assertFalse("depois de 3 s volta ao normal", HeaderMenus.exitConfirmed(1000L, 4500L))
        assertEquals("OUT: S25 ▾", HeaderMenus.outLabel(StageRegistry.outShortChip("Samsung S25", true, true)))
        assertEquals("Tela AUTO", HeaderMenus.screenLabel(false, auto = true))
        assertEquals("manual vence", "Tela ON", HeaderMenus.screenLabel(true, auto = true))
    }

    @Test
    fun segmentedMeterKeepsTheZones() {
        assertEquals(0, PeakMeterModel.zoneAt(0.5f))
        assertEquals(1, PeakMeterModel.zoneAt(PeakMeterModel.fraction(-6f)))
        assertEquals(2, PeakMeterModel.zoneAt(PeakMeterModel.fraction(-1f)))
        assertEquals(40, PeakMeterModel.ledCount(180f, 4.5f))
        assertEquals(0, PeakMeterModel.ledCount(180f, 0f))
    }

    // ---------- Ajustes finais da Etapa 1 + Etapa 2 (Letra, Loops, Mapa, VS) ----------

    @Test
    fun wavePulseAttacksFastFallsSlowAndStaysInTheWindow() {
        assertEquals(0.55f, WaveSeek.follow(0f, 1f), 1e-6f)
        assertEquals("queda suave", 0.9f, WaveSeek.follow(1f, 0f), 1e-6f)
        // V7.7.1: 9 barras (±4) pulsam, até 1,5×; parado (energia 0) = escala 1
        assertEquals(1.5f, WaveSeek.pulseScale(0, 1f), 1e-6f)
        assertTrue(WaveSeek.pulseScale(4, 1f) in 1.0001f..1.2f)
        assertEquals(1f, WaveSeek.pulseScale(WaveSeek.NEAR + 1, 1f), 0f)
        assertEquals("parado: zero", 1f, WaveSeek.pulseScale(0, 0f), 0f)
    }

    @Test
    fun loopsLabelsAreShortCapsules() {
        assertEquals("A+", LoopsSpec.cueLabel(0, null))
        assertEquals("D c.12", LoopsSpec.cueLabel(3, 12))
        assertEquals("~ c. 121 12/8", LoopsSpec.jumpLabel("c. 121 12/8"))
        assertEquals("A-B ON", LoopsSpec.abLabel(true))
        assertEquals(44, LoopsSpec.PILL_DP)
    }

    @Test
    fun meterStripSplitsTheSongBySimpleAndCompoundSections() {
        // 2 compassos 4/4, 2 compassos compostos (4 pulsos = 12/8), 1 compasso 4/4 — 0,5 s por tempo
        val n = 20
        val secs = DoubleArray(n) { it * 0.5 }
        val inBar = IntArray(n) { it % 4 + 1 }
        val barNo = IntArray(n) { it / 4 + 1 }
        val compound = BooleanArray(n) { it / 4 in 2..3 }
        val segs = MeterStrip.segments(BeatgridOps.Grid(secs, inBar, barNo, compound))
        assertEquals(3, segs.size)
        assertEquals("c. 1–2 4/4", segs[0].label)
        assertEquals("c. 3–4 12/8", segs[1].label)
        assertEquals("c. 5–5 4/4", segs[2].label)
        assertEquals(8.0, segs[1].endSec, 1e-9)
        assertTrue(MeterStrip.segments(null).isEmpty())
    }

    @Test
    fun mapTempoShowsTheRingValueOnlyWhenItDiffers() {
        assertEquals("165", ringBpmText(165f))
        assertEquals("anel e Mapa batem", "164.95 BPM", MeterStrip.tempoLine("164.95", 164.95f))
        assertEquals("164.95 BPM (anel: 165)", MeterStrip.tempoLine("164.95", 165f))
        assertEquals("170 BPM", MeterStrip.tempoLine("170", 170f))
        assertEquals("98.5 BPM", MeterStrip.tempoLine("98.5", 98.5f))
        assertEquals("170 BPM", MeterStrip.tempoLine("170", null))
    }

    @Test
    fun vsLibraryAlwaysShowsTheCount() {
        assertEquals("BIBLIOTECA DE VS (6)", vsLibraryTitle(false, 6))
        assertEquals("GRAVAÇÃO VINCULADA NO PALCO", vsLibraryTitle(true, 0))
        assertTrue(VS_LINK_HINT.startsWith("Vincular"))
        assertTrue(HeaderMenus.PROFILE_NAME_MAX_DP in 80..140)
    }

    // ---------- Ajustes em sheet, biblioteca de VS e topo por aba ----------

    @Test
    fun ajustesWarnsOnlyWhenTheShowSetupDiffers() {
        val lr = NativeAudioBridge.ROUTE_LR
        assertTrue(AjustesSpec.warnings(1.0f, lr, lr).isEmpty())
        assertEquals(listOf("0.90x tom cai"), AjustesSpec.warnings(0.9f, lr, lr))
        assertEquals(listOf("VS: Mudo"), AjustesSpec.warnings(1.0f, NativeAudioBridge.ROUTE_MUTE, lr))
        assertEquals(listOf("Click: L"), AjustesSpec.warnings(1.0f, lr, NativeAudioBridge.ROUTE_L))
        assertEquals(3, AjustesSpec.warnings(0.85f, NativeAudioBridge.ROUTE_R, NativeAudioBridge.ROUTE_L).size)
        assertEquals("1.0x", AjustesSpec.rateLabel(1.0f))
        assertEquals(4, AjustesSpec.VS_ROUTES.size)
        assertFalse("Click não tem Mudo", NativeAudioBridge.ROUTE_MUTE in AjustesSpec.CLICK_ROUTES)
    }

    @Test
    fun vsLibraryMapLineComesFromTheCachedMapOnly() {
        assertEquals("170 BPM • 155 c. • 4/4", vsMapLine(170.0, 155, listOf("4/4")))
        assertEquals("164.95 BPM • 177 c. • 4/4 + 12/8", vsMapLine(164.95, 177, listOf("4/4", "12/8", "4/4")))
        assertEquals("98.5 BPM • 10 c. • 4/4", vsMapLine(98.5, 10, emptyList()))
        assertEquals(VS_NO_MAP, vsMapLine(null, 0, emptyList()))
        assertEquals("Sem mapa", vsMapLineOf(VsTrackItem(title = "x", filePath = "/x.pcm")))
    }

    @Test
    fun recordAndVideoTabsHideTheGlobalHeader() {
        assertFalse(shouldShowGlobalHeader(FocusTabs.GRAVAR))
        assertFalse(shouldShowGlobalHeader(FocusTabs.VIDEO))
        assertTrue(shouldShowGlobalHeader(null))
        assertEquals("IN: OFF", gravarInLabel("Mic interno", false))
        assertTrue(gravarInLabel("Samsung S25", true).startsWith("IN: "))
    }

    // ---------- Auditoria, Lote 1 ----------

    @Test
    fun ringBpmTextKeepsTwoDecimalsWithoutTrailingZeros() {
        assertEquals("164.95", ringBpmText(164.95f))
        assertEquals("98.5", ringBpmText(98.5f))
        assertEquals("165", ringBpmText(165.00002f))
        assertEquals("165", ringBpmText(164.996f))
        assertEquals("120.1", ringBpmText(120.1f))
        assertEquals("72", ringBpmText(72f))
    }

    @Test
    fun meterStripLabelsOddSimpleAndCompoundMeters() {
        assertEquals("3/4", MeterStrip.meterLabel(false, 3))
        assertEquals("5/4", MeterStrip.meterLabel(false, 5))
        assertEquals("6/8", MeterStrip.meterLabel(true, 2))
        assertEquals("9/8", MeterStrip.meterLabel(true, 3))
        assertEquals("12/8", MeterStrip.meterLabel(true, 4))
        // 2 compassos 3/4 + 1 de 4/4 + 1 composto de 3 pulsos (9/8) — 0,5 s por tempo
        val bars = listOf(3 to false, 3 to false, 4 to false, 3 to true)
        val n = bars.sumOf { it.first }
        val secs = DoubleArray(n) { it * 0.5 }
        val inBar = IntArray(n); val barNo = IntArray(n); val compound = BooleanArray(n)
        var i = 0
        bars.forEachIndexed { b, (p, c) -> repeat(p) { inBar[i] = it + 1; barNo[i] = b + 1; compound[i] = c; i++ } }
        val segs = MeterStrip.segments(BeatgridOps.Grid(secs, inBar, barNo, compound))
        assertEquals(listOf("c. 1–2 3/4", "c. 3–3 4/4", "c. 4–4 9/8"), segs.map { it.label })
    }

    @Test
    fun orphanCueAndPitchDropWarnings() {
        assertEquals("A ?", LoopsSpec.storedCueLabel(0, null))
        assertEquals("B c.7", LoopsSpec.storedCueLabel(1, 7))
        for (r in floatArrayOf(0.85f, 0.90f, 0.95f)) assertTrue(AjustesSpec.rateChip(r).endsWith("tom cai"))
        assertEquals("1.0x", AjustesSpec.rateChip(1.0f))
    }

    // ---------- Auditoria, Lote 2 ----------

    @Test
    fun videoStopsCleanlyBelow300MbAndNeverOnUnknownSpace() {
        val mb = 1024L * 1024L
        assertTrue(VideoDiskGuard.shouldStop(299 * mb))
        assertFalse(VideoDiskGuard.shouldStop(300 * mb))
        assertFalse("leitura falhou: não para por dúvida", VideoDiskGuard.shouldStop(-1L))
        assertTrue(VideoDiskGuard.lowSpaceMessage(120 * mb).contains("120 MB"))
        assertTrue(VideoDiskGuard.writeFailedMessage(null).contains("disco cheio"))
    }

    // ---------- Auditoria, Lote 3 ----------

    @Test
    fun screenStaysOnWhileAnyOwnerHoldsIt() {
        StageRegistry.acquireScreen(ScreenOwners.PALCO)
        StageRegistry.acquireScreen(ScreenOwners.VIDEO)
        assertFalse("Vídeo ainda segura a tela", StageRegistry.releaseScreen(ScreenOwners.PALCO))
        assertTrue(StageRegistry.autoScreen.value)
        assertTrue(StageRegistry.releaseScreen(ScreenOwners.VIDEO))
        assertFalse(StageRegistry.autoScreen.value)
        assertTrue("soltar 2× não quebra", StageRegistry.releaseScreen(ScreenOwners.VIDEO))
    }

    @Test
    fun cuesAreKeyedByVsIdFromTheCacheFileName() {
        assertEquals("cues:id:3f2a-77", StageLoopCues.key("/data/user/0/app/files/vs_cache/3f2a-77.pcm"))
        assertEquals("pasta mudou, mesma chave", StageLoopCues.key("/outra/pasta/3f2a-77.pcm"),
            StageLoopCues.key("/data/x/vs_cache/3f2a-77.pcm"))
        StageRegistry.studioExpand = {}
        StageRegistry.clearCallbacks()
        assertNull(StageRegistry.studioExpand)
    }

    // ---------- Auditoria, Etapa 3 ----------

    @Test
    fun systemThermalStatusPullsTheGovernorEarlier() {
        val severe = android.os.PowerManager.THERMAL_STATUS_SEVERE
        val moderate = android.os.PowerManager.THERMAL_STATUS_MODERATE
        assertEquals(MuThreads.HOT_C, StageThermal.effectiveTempC(38.0, severe)!!, 0.0)
        assertEquals(MuThreads.WARM_C, StageThermal.effectiveTempC(38.0, moderate)!!, 0.0)
        assertEquals("bateria mais quente que o status vence", 47.0, StageThermal.effectiveTempC(47.0, moderate)!!, 0.0)
        assertEquals(39.0, StageThermal.effectiveTempC(39.0, StageThermal.STATUS_UNKNOWN)!!, 0.0)
        assertNull(StageThermal.effectiveTempC(null, StageThermal.STATUS_UNKNOWN))
        assertEquals(StageThermal.HOT_PAUSE_MS, StageThermal.pauseMs(46.5))
        assertEquals(StageThermal.WARM_PAUSE_MS, StageThermal.pauseMs(44.0))
        assertEquals(0L, StageThermal.pauseMs(40.0))
        assertEquals(0L, StageThermal.pauseMs(null))
    }

    @Test
    fun workspaceIsWrittenAtomicallyAndOverwritesCleanly() {
        val dir = java.nio.file.Files.createTempDirectory("ws").toFile()
        val f = java.io.File(dir, WorkspaceStore.FILE_NAME)
        assertTrue(WorkspaceStore.atomicWrite(f, "{\"a\":1}"))
        assertTrue(WorkspaceStore.atomicWrite(f, "{\"a\":2}"))
        assertEquals("{\"a\":2}", f.readText())
        assertFalse("sem temporário sobrando", java.io.File(dir, WorkspaceStore.FILE_NAME + ".tmp").exists())
        dir.deleteRecursively()
    }

    // ---------- Rodada S25 (Lote 1) ----------

    @Test
    fun vsMapLineCacheKeyFollowsTheSavedMap() {
        val a = VsTrackItem(title = "x", filePath = "/x.pcm")
        val b = a.copy(beatMapPayload = "{\"bpm\":170}")
        assertNotEquals(VsMapLineCache.key(a), VsMapLineCache.key(b))
        VsMapLineCache.put(VsMapLineCache.key(b), "170 BPM • 155 c. • 4/4")
        assertEquals("170 BPM • 155 c. • 4/4", VsMapLineCache.get(VsMapLineCache.key(b)))
        assertNull(VsMapLineCache.get(VsMapLineCache.key(a)))
    }

    @Test
    fun miniBarAndRingShareTheBpmText() {
        assertEquals("135.05 BPM", miniTransportLabel(135.05f, null, null))
        assertEquals("V7.7", "135 BPM", miniTransportLabel(135.01f, null, null))
        assertEquals("float32 de 169.995 não trunca para 169.99", "170", ringBpmText(169.995f))
        assertEquals("164.95", ringBpmText(164.95f))
        assertEquals("V7.7: ±0,02 mostra o inteiro", "135", ringBpmText(135.01f))
        assertEquals("135.03", ringBpmText(135.03f))
    }

    // ---------- Rodada S25 (Lote 2) ----------

    @Test
    fun demucsHdUsesHalfOverlapAndUltraRunsTwoPassesWithLrSwap() {
        val hd = StudioModelStore.Pack.HD
        assertTrue(DemucsPlan.overlapHalf(hd))
        assertEquals(1, DemucsPlan.passes(hd, ultra = false))
        assertEquals(2, DemucsPlan.passes(hd, ultra = true))
        assertFalse(DemucsPlan.swapLR(0))
        assertTrue(DemucsPlan.swapLR(1))
        assertFalse("1ª de 2 passadas não fecha o arquivo", DemucsPlan.finalPass(0, 2))
        assertTrue(DemucsPlan.finalPass(1, 2))
        assertEquals(171990, StudioTranscribeNative.DEMUCS_STRIDE_HALF)
        assertEquals("overlap 50% + L/R (2 passadas)", DemucsPlan.overlapLabel(hd, true))
        for (p in StudioModelStore.Pack.entries.filter { it != hd }) {
            assertFalse(DemucsPlan.overlapHalf(p))
            assertEquals(1, DemucsPlan.passes(p, ultra = true))
        }
    }

    @Test
    fun cymbalTransientCanComeFromTheFullMixWhenTheStemIsMuffled() {
        val sr = 44100
        val frames = 300
        val act = FloatArray(frames * StudioDrumNet.CLASSES)
        act[100 * StudioDrumNet.CLASSES + CymbalCalib.CYMBAL_CLASS] = 0.9f
        val raw = floatArrayOf(1.0f, 49f, 0.9f)
        val flat = FloatBuffer.wrap(noise(sr * 3, 0.05f, 3))                  // stem "abafado": só cauda contínua
        val hit = noise(sr * 3, 0.05f, 5).also { h ->                          // VS completo: ataque real no 1,0 s
            val burst = noise((0.05 * sr).toInt(), 0.6f, 9)
            for (i in burst.indices) h[sr + i] += burst[i] * (1f - i.toFloat() / burst.size)
        }
        assertEquals("só o stem abafado derruba o prato", 1, CymbalCalib.refine(raw, act, frames, flat, sr).washDropped)
        assertEquals("com o VS completo o prato fica", 0, CymbalCalib.refine(raw, act, frames, flat, sr, FloatBuffer.wrap(hit)).washDropped)
    }

    @Test
    fun studioHdPresetsRouteVoiceToRmvpeAndKeysToTranskun() {
        val v = StudioTranscriber.Part.VOCALS
        val k = StudioTranscriber.Part.KEYS
        assertEquals(TxEngine.PESTO, StudioEngines.hdPreset(v, PerfTier.ESTUDIO_HD, rmvpeInstalled = true, transkunInstalled = false))
        assertNull("sem RMVPE segue o preset de sempre", StudioEngines.hdPreset(v, PerfTier.ESTUDIO_HD, false, false))
        assertEquals(TxEngine.TRANSKUN, StudioEngines.hdPreset(k, PerfTier.ESTUDIO_HD, false, transkunInstalled = true))
        // V7.5 (S25 F3): fora do HD a Voz também vai ao RMVPE (separador de 4 stems tem voz); o Transkun segue só no HD
        assertEquals(TxEngine.PESTO, StudioEngines.hdPreset(v, PerfTier.EQUILIBRADO, true, true))
        assertNull(StudioEngines.hdPreset(v, PerfTier.LEVE, true, true))
        assertNull(StudioEngines.hdPreset(k, PerfTier.EQUILIBRADO, true, true))
        assertTrue(TxEngine.PESTO.label.startsWith("RMVPE"))
        // o usuário pode continuar escolhendo o MuScriptor na Voz
        assertTrue(TxEngine.MUSCRIPTOR in StudioEngines.options(v) && TxEngine.PESTO in StudioEngines.options(v))
        assertTrue(TxEngine.TRANSKUN in StudioEngines.options(k))
        assertNull(StudioEngines.hdPreset(StudioTranscriber.Part.GUITAR, PerfTier.ESTUDIO_HD, true, true))
    }

    private fun tones(sec: Double, vararg hzAmp: Pair<Double, Double>): java.nio.FloatBuffer {
        val n = (sec * MuRelabel.SAMPLE_RATE).toInt()
        val a = FloatArray(n) { i ->
            hzAmp.sumOf { (hz, amp) -> amp * kotlin.math.sin(2 * Math.PI * hz * i / MuRelabel.SAMPLE_RATE) }.toFloat()
        }
        return java.nio.FloatBuffer.wrap(a)
    }

    @Test
    fun bassDoublingTheRiffAnOctaveBelowDoesNotStealGuitarNotes() {
        val e3 = 52
        val e2Hz = MuRelabel.midiHz(40)
        val e3Hz = MuRelabel.midiHz(e3)
        val bass = tones(1.0, e2Hz to 0.6, e3Hz to 0.35)       // baixo em E2 com 2º harmônico forte em E3
        val guitar = tones(1.0, e3Hz to 0.2)                    // guitarra em E3, mais baixa no stem
        val eBass = MuRelabel.energy(bass, e3, 0.1, 0.4)
        val eGuitar = MuRelabel.energy(guitar, e3, 0.1, 0.4)
        assertTrue("regra antiga mandaria para o baixo", eBass >= MuRelabel.DOMINANCE * eGuitar)
        val atPitch = MuRelabel.bandEnergy(bass, e3Hz, 0.1, 0.4)
        val below = MuRelabel.bandEnergy(bass, e3Hz / 2, 0.1, 0.4)
        assertTrue("E3 no stem do baixo é harmônico do E2", MuRelabel.isHarmonicOfLower(atPitch, below))
        val realBass = tones(1.0, e3Hz to 0.6)                  // o baixo tocando o próprio E3 (sem E2): pode levar
        assertFalse(MuRelabel.isHarmonicOfLower(MuRelabel.bandEnergy(realBass, e3Hz, 0.1, 0.4),
            MuRelabel.bandEnergy(realBass, e3Hz / 2, 0.1, 0.4)))
    }

    // V7.5 (S25 L2.6): 169.995 BPM, Tempo 1 em 0,379 s, 155 c. — grade do When The Lights Are Down
    @Test
    fun bpm169995RoundsTo170AndStudioFooterUsesTheGridBarNumber() {
        assertEquals(170.0, StageMapEditText.roundBpm2(169.995), 0.0)
        assertEquals("170 BPM • 155 c. • 4/4", vsMapLine(169.995, 155, listOf("4/4")))
        assertEquals(169.995.let { StageMapEditText.roundBpm2(it) }, StageMapEdit.parseBpm("169,995")!!, 0.0)
        // 1:27 → c. 62 da grade: (87 − 0,379) / (4 × 60 / 169,995) = 61,35 → 62º compasso
        val barSec = 4 * 60.0 / 169.995
        val gridBar = Math.floor((87.0 - 0.379) / barSec).toInt() + 1
        assertEquals(62, gridBar)
        // a partitura abre 1 c. antes (anacruse, barOffset −1): o compasso 63 da partitura é o c. 62 da grade
        assertEquals(62, StudioCategories.gridBarNumber(63, -1))
        assertEquals("c. 62", StudioCategories.currentBarLabel(StudioCategories.gridBarNumber(63, -1)))
        assertEquals("c. 1", StudioCategories.currentBarLabel(StudioCategories.gridBarNumber(1, -1)))   // anacruse
        assertEquals("", TxScoreBuilder.barsNote(0))
        assertTrue(TxScoreBuilder.barsNote(-1).contains("1 c. de anacruse"))
    }
}
