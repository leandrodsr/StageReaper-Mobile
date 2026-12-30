package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

/** Submenus da gaveta (um aberto por vez). */
internal object CalibMenu {
    const val NONE = 0
    const val BAND = 1
    const val METER = 2
    const val SUB = 3
    const val OUT = 4

    fun toggle(current: Int, menu: Int): Int = if (current == menu) NONE else menu
}

/** V7.5 — Ajustes do Cockpit (Kotlin puro, testado na JVM): opções e a blindagem contra config esquecida do ensaio. */
internal object AjustesSpec {
    val RATES = floatArrayOf(0.85f, 0.90f, 0.95f, 1.0f)
    val CLICK_ROUTES = intArrayOf(NativeAudioBridge.ROUTE_L, NativeAudioBridge.ROUTE_R, NativeAudioBridge.ROUTE_LR)
    val VS_ROUTES = intArrayOf(NativeAudioBridge.ROUTE_L, NativeAudioBridge.ROUTE_R, NativeAudioBridge.ROUTE_LR, NativeAudioBridge.ROUTE_MUTE)

    fun rateLabel(r: Float): String = String.format(Locale.US, "%.2fx", r).replace(".00x", ".0x")

    /** No Palco a velocidade é varispeed: abaixo de 1.0x o VS fica mais grave. */
    fun slowsPitch(rate: Float): Boolean = rate < 0.995f
    const val PITCH_DROP_NOTE = "tom cai"
    const val PITCH_DROP_HINT = "Abaixo de 1.0x o VS fica mais lento e mais grave (tom cai)."

    fun rateChip(rate: Float): String = if (slowsPitch(rate)) rateLabel(rate) + " " + PITCH_DROP_NOTE else rateLabel(rate)

    const val BUTTON_NEUTRAL = "Ajustes"

    /**
     * V7.6: texto do botão único de Ajustes — só os desvios ATIVOS do padrão de show (null = tudo padrão → "Ajustes").
     * Click L com VS em L+R e 1.0x → "Click L" (o VS padrão não aparece).
     */
    fun buttonLabel(rate: Float, vsRoute: Int, clickRoute: Int): String? {
        val out = ArrayList<String>(3)
        if (clickRoute != NativeAudioBridge.ROUTE_LR) out.add("Click " + routeShortLabel(clickRoute))
        // V7.7: no split normal (Click L + VS R ou Click R + VS L) o VS é a outra metade óbvia — só "Click L"
        if (vsRoute != NativeAudioBridge.ROUTE_LR && !isSplit(vsRoute, clickRoute)) out.add("VS " + routeShortLabel(vsRoute))
        if (abs(rate - 1f) > 0.005f) out.add(rateLabel(rate))
        return out.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Click e VS em lados opostos (L/R): o roteamento de show "click no fone, VS na PA". */
    fun isSplit(vsRoute: Int, clickRoute: Int): Boolean =
        (clickRoute == NativeAudioBridge.ROUTE_L && vsRoute == NativeAudioBridge.ROUTE_R) ||
            (clickRoute == NativeAudioBridge.ROUTE_R && vsRoute == NativeAudioBridge.ROUTE_L)

    enum class Dot { NONE, MINT, CYAN, AMBER }

    /**
     * V7.7 — bolinha do botão de Ajustes. Critério: ÂMBAR só para alerta real — VS Mudo, Click Mudo, ou o Click dividindo
     * um canal com o VS (Click L/R com VS L+R ou no mesmo lado: o click vaza na saída do VS). VERDE-MENTA = split normal
     * (Click L + VS R / Click R + VS L). CIANO = só a velocidade fora de 1.0x. Tudo no padrão = sem bolinha.
     */
    fun dot(rate: Float, vsRoute: Int, clickRoute: Int): Dot {
        val lr = NativeAudioBridge.ROUTE_LR
        if (vsRoute == NativeAudioBridge.ROUTE_MUTE || clickRoute == NativeAudioBridge.ROUTE_MUTE) return Dot.AMBER
        if (isSplit(vsRoute, clickRoute)) return Dot.MINT
        if (clickRoute != lr || vsRoute != lr) return Dot.AMBER
        return if (abs(rate - 1f) > 0.005f) Dot.CYAN else Dot.NONE
    }

    /** Chips ao lado do ícone de Ajustes: só o que difere do padrão de show (1.0x, L+R nos dois). */
    fun warnings(rate: Float, vsRoute: Int, clickRoute: Int): List<String> {
        val out = ArrayList<String>(3)
        if (abs(rate - 1f) > 0.005f) out.add(rateChip(rate))
        if (vsRoute != NativeAudioBridge.ROUTE_LR) out.add("VS: " + routeShortLabel(vsRoute))
        if (clickRoute != NativeAudioBridge.ROUTE_LR) out.add("Click: " + routeShortLabel(clickRoute))
        return out
    }
}

/** V7.7 — paleta discreta do Cockpit (a mesma do −1/+1): fundo, borda fina, textos e as cores da bolinha. */
internal object CockpitTone {
    val Card = Color(0xFF141F24)
    val Border = Color(0xFF263840)
    val Text = Color(0xFFE6EEF2)
    val Icon = Color(0xFF9BB0B8)
    val Mint = Color(0xFF1ED760)
    val Cyan = Color(0xFF00E5FF)
    val CyanDeep = Color(0xFF0C7F99)
    val Amber = Color(0xFFF5A623)
    val Future = Color(0xFF263740)

    fun dotColor(d: AjustesSpec.Dot): Color? = when (d) {
        AjustesSpec.Dot.NONE -> null
        AjustesSpec.Dot.MINT -> Mint
        AjustesSpec.Dot.CYAN -> Cyan
        AjustesSpec.Dot.AMBER -> Amber
    }
}

/**
 * V7.7 (S25) — UM botão de Ajustes discreto no cabeçalho do card do anel: fundo #141F24, borda 1 dp #263840, 32 dp de
 * altura, largura do conteúdo (sem o buraco de 120 dp). Bolinha de 6 dp com o estado ([AjustesSpec.dot]) + sliders +
 * texto só com os desvios ativos; tudo no padrão = "Ajustes" sem bolinha. Tocar SEMPRE abre a sheet (nunca alterna L/R).
 */
@Composable
internal fun AjustesButton(ui: PalcoUiState, act: PalcoActions, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val label = AjustesSpec.buttonLabel(ui.v.rate, ui.v.routing, ui.m.clickRouting) ?: AjustesSpec.BUTTON_NEUTRAL
    val dot = CockpitTone.dotColor(AjustesSpec.dot(ui.v.rate, ui.v.routing, ui.m.clickRouting))
    val shape = RoundedCornerShape(50)
    Row(modifier.fillMaxWidth().height(PalcoSpace.HEADER_ROW_DP.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).wrapContentWidth(Alignment.Start).height(PalcoSpace.HEADER_ROW_DP.dp).clip(shape).background(CockpitTone.Card)
                .border(1.dp, CockpitTone.Border, shape).stagePress { open = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (dot != null) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
            }
            Icon(Icons.Default.Tune, contentDescription = "Ajustes", tint = CockpitTone.Icon, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = CockpitTone.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        CockpitQuickChips(ui.s)
    }
    if (open) AjustesSheet(ui, act) { open = false }
}

/** v7.8c — à direita do Ajustes, sem gastar altura: ajustes desta música e a conferência antes do show. */
@Composable
private fun CockpitQuickChips(s: PalcoSongUi) {
    val song = s.song
    if (song != null) {
        HeaderChip("♪ Música", StageTrackColors.of(song.colorTag) ?: CockpitTone.Text, false,
            Modifier.semantics { contentDescription = "Ajustes desta música" }) { StageSheets.songId = song.id }
        Spacer(Modifier.width(6.dp))
    }
    if (s.band != null) HeaderChip("✓ Show", CockpitTone.Text, false,
        Modifier.semantics { contentDescription = "Conferir se está pronto para o show" }) { StageSheets.ready = true }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AjustesSheet(ui: PalcoUiState, act: PalcoActions, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardDark
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Ajustes", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            PalcoCalibrationSheet(ui.m, act.ma, ui.v, act.va)
        }
    }
}

/** Os 4 blocos: Roteamento L/R · Velocidade do VS · Click & Compasso · Andamento / Auto-Sync. */
@Composable
internal fun PalcoCalibrationSheet(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions) {
    var open by remember { mutableIntStateOf(CalibMenu.NONE) }
    SheetBlock("ROTEAMENTO (L / R)") {
        SegmentRow("Saída Click", AjustesSpec.CLICK_ROUTES, m.clickRouting, AccentGreen, ma.onChangeClickRouting)
        SegmentRow("Saída VS", AjustesSpec.VS_ROUTES, v.routing, AccentCyan, va.onRouting)
    }
    SheetBlock("VELOCIDADE DO VS") {
        RateRow(v, va)
        if (AjustesSpec.slowsPitch(v.rate)) Text(AjustesSpec.PITCH_DROP_HINT, color = AccentAmber, fontSize = 11.sp)
    }
    SheetBlock("CLICK & COMPASSO") { ClickBlock(m, ma, v, va, open) { open = CalibMenu.toggle(open, it) } }
    SheetBlock("AO TERMINAR A MÚSICA") { EndOfSongRow() }
    SheetBlock("FADE AO PAUSAR") { PauseFadeRows() }
    SheetBlock("ANDAMENTO / AUTO-SYNC") { SyncBlock(m, ma, open) { open = CalibMenu.toggle(open, it) } }
}

@Composable
private fun SheetBlock(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(BgDark.copy(alpha = 0.55f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Black)
        content()
    }
}

/** Cápsula segmentada (L · R · L+R · Mudo). */
@Composable
private fun SegmentRow(label: String, modes: IntArray, selected: Int, accent: Color, onSelect: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(0.32f))
        Row(Modifier.weight(0.68f).height(40.dp).clip(RoundedCornerShape(50)).background(CardElevated)) {
            for (mode in modes) {
                SegmentCell(routeShortLabel(mode), mode == selected, accent, Modifier.weight(1f)) { onSelect(mode) }
            }
        }
    }
}

@Composable
internal fun SegmentCell(text: String, on: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(50)).background(if (on) accent else Color.Transparent)
            .stagePress(onClick = onClick)
    ) { Text(text, color = if (on) BgDark else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun EndOfSongRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { EndOfSong.load(context); 0 }
    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(CardElevated)) {
        for (m in EndOfSong.Mode.entries) SegmentCell(m.label, EndOfSong.mode == m, AccentCyan, Modifier.weight(1f)) { EndOfSong.save(context, m) }
    }
    Text(EndOfSong.NOTE, color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun RateRow(v: PalcoVsUi, va: PalcoVsActions) {
    Row(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(CardElevated)) {
        for (r in AjustesSpec.RATES) {
            SegmentCell(AjustesSpec.rateLabel(r), abs(v.rate - r) < 0.01f, AccentCyan, Modifier.weight(1f)) { va.onRate(r) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClickBlock(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions, open: Int, onMenu: (Int) -> Unit) {
    var help by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("Subdivisão: ${m.clickSubdivision}x ▾", onClick = { onMenu(CalibMenu.SUB) }, active = open == CalibMenu.SUB,
            accent = AccentAmber, fontSize = 12, modifier = Modifier.weight(1f))
        TactileButton("Compasso: ${m.timeSigNum}/${m.timeSigDen} ▾", onClick = { onMenu(CalibMenu.METER) },
            active = open == CalibMenu.METER, accent = AccentAmber, fontSize = 12, modifier = Modifier.weight(1f))
    }
    ClickSubmenus(m, ma, open) { onMenu(open) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("Acento 1", onClick = ma.onToggleAccent, active = m.accentFirstBeat, accent = AccentAmber, fontSize = 12)
        TactileButton("Count-In", onClick = va.onToggleCountIn, active = v.countInEnabled, accent = AccentGreen, fontSize = 12)
        TactileButton("Link Click", onClick = va.onToggleSyncLink, active = v.syncLink, accent = AccentCyan, fontSize = 12)
        CompoundTurnToggle()
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).clip(CircleShape).stagePress { help = !help }) {
            Text("ⓘ", color = TextSecondary, fontSize = 16.sp)
        }
    }
    if (help) CompoundTurnHint()
}

@Composable
private fun ClickSubmenus(m: MetronomeUi, ma: MetronomeActions, open: Int, onClose: () -> Unit) {
    StageSubmenuReveal(visible = open == CalibMenu.SUB, topSpacing = 0.dp) {
        ClickSubdivisionSubmenuBox(selectedSubdivision = m.clickSubdivision) { sub ->
            runCatching { NativeAudioBridge.setManualSubdivision(sub) }
            ma.onChangeClickSubdivision(sub)
            onClose()
        }
    }
    StageSubmenuReveal(visible = open == CalibMenu.METER, topSpacing = 0.dp) {
        TimeSignatureSubmenuBox(timeSigNum = m.timeSigNum, timeSigDen = m.timeSigDen) { n, d -> ma.onChangeTimeSig(n, d); onClose() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncBlock(m: MetronomeUi, ma: MetronomeActions, open: Int, onMenu: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton(if (m.autoSync) "Auto-Sync: ON" else "Auto-Sync", onClick = ma.onToggleAutoSync, active = m.autoSync, fontSize = 12)
        TactileButton("Banda: ${autoSyncBandShortLabel(m.autoSyncBandMode)} ▾", onClick = { onMenu(CalibMenu.BAND) },
            active = open == CalibMenu.BAND, fontSize = 12)
        if (m.detectedBpm >= 45f) {
            TactileButton(String.format(Locale.US, "Det: %.0f", m.detectedBpm), onClick = { ma.onChangeBpm(m.detectedBpm) },
                active = m.detectedBeatCounter % 2 == 1, accent = AccentGreen, fontSize = 12)
        }
    }
    if (m.autoSync && !m.vsPlaying) {
        Text("Sem VS, o Auto-Sync ouve a banda pela entrada (IN ligado); com VS tocando segue o mapa.", color = TextSecondary,
            fontSize = 10.sp)
    }
    StageSubmenuReveal(visible = open == CalibMenu.BAND, topSpacing = 0.dp) {
        AutoSyncBandSubmenuBox(selectedBand = m.autoSyncBandMode) { ma.onChangeAutoSyncBand(it); onMenu(CalibMenu.BAND) }
    }
}
