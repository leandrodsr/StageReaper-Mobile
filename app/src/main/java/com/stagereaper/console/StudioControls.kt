package com.stagereaper.console

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================================================================================================
// v7.3 — Estúdio em nível profissional: transporte enxuto + 4 categorias com gaveta única.
// Regras puras (testadas em StageLayoutTest/StudyToolsTest) + componentes Compose. Nada aqui lê o motor por quadro.
// ======================================================================================================

/**
 * As categorias do rodapé do Estúdio (uma gaveta aberta por vez). v7.3: "TAB & Faixa" e o mixer subiram para a
 * Central de Faixas & Mixer (pílula do cabeçalho) — ficam 3 botões largos, sem corte de texto.
 */
enum class StudioCategory(val title: String, val icon: String) {
    TEMPO("Tempo & Loop", "⏱"),
    PITCH("Tom", "♯"),
    SYNC("Sincronia", "⇄")
}

/** O que o visor mostra: partitura + TAB (padrão), só partitura, só TAB ou a cifra (quando existe). */
enum class StudioViewMode(val label: String) { BOTH("Pauta+TAB"), TAB("Só TAB"), SCORE("Só Pauta"), CIFRA("Cifra") }

/** Retrato do que está ligado em cada categoria (só valores; o botão acende e resume). */
internal class StudioControlsState(
    val speedPct: Int,
    val trainerOn: Boolean,
    val trainerPct: Int,
    val loop: StudioLoopState,
    val countInOn: Boolean,
    val pitchSemis: Int,
    val stemsOn: Boolean,
    val quickTabOn: Boolean,
    val viewMode: StudioViewMode,
    val trackName: String,
    val barOffset: Int,
    val fineMs: Int,
    val visualMs: Int,
    val syncWarning: Boolean
)

internal object StudioCategories {
    fun active(c: StudioCategory, s: StudioControlsState): Boolean = when (c) {
        StudioCategory.TEMPO -> s.speedPct != 100 || s.trainerOn || s.loop != StudioLoopState.OFF || s.countInOn
        StudioCategory.PITCH -> s.pitchSemis != 0
        StudioCategory.SYNC -> s.barOffset != 0 || s.fineMs != 0 || s.visualMs != 0
    }

    /** Resumo curto da 2ª linha do botão (ex.: "85% · Loop"). Nunca vazio. */
    fun summary(c: StudioCategory, s: StudioControlsState): String {
        val parts = ArrayList<String>()
        when (c) {
            StudioCategory.TEMPO -> {
                parts += if (s.trainerOn) "${s.trainerPct}%↑" else "${s.speedPct}%"
                when (s.loop) {
                    StudioLoopState.ACTIVE -> parts += "Loop"
                    StudioLoopState.A_SET -> parts += "Loop A"
                    StudioLoopState.OFF -> Unit
                }
                if (s.countInOn) parts += "1 comp."
            }
            StudioCategory.PITCH -> parts += if (s.pitchSemis != 0) "${StudyTools.semisLabel(s.pitchSemis)} st" else "original"
            StudioCategory.SYNC -> parts += when {
                s.syncWarning -> "revisar"
                active(c, s) -> "ajustada"
                else -> "ok"
            }
        }
        return parts.joinToString(" · ")
    }

    /** Valor do "Deslocamento" da partitura × VS (compassos), legível e sem parecer um contador de compasso. */
    fun barOffsetLabel(offset: Int): String = when {
        offset == 0 -> "0"
        offset > 0 -> "+$offset comp."
        else -> "−${-offset} comp."
    }

    /** Compasso atual para o transporte: nunca 0 ou negativo antes do Play (compasso de entrada/anacruse = 1). */
    fun currentBarLabel(number: Int?): String? = number?.let { "c. ${it.coerceAtLeast(1)}" }

    /**
     * V7.5 (S25): compasso do transporte na numeração da GRADE (a mesma do Palco). A transcrição abre a partitura no
     * compasso da primeira nota (anacruse → [StudioScoreMeta.barOffset] = −1), então o compasso `masterBarIndex` da
     * partitura é o `masterBarIndex + barOffset` da grade (antes: c. 63 no Estúdio contra c. 62 no Palco).
     */
    fun gridBarNumber(masterBarNumber: Int?, barOffset: Int): Int? = masterBarNumber?.let { it + barOffset }

    /**
     * V7.5 (S25 F2): compasso do rodapé = o do MAPA do VS (a mesma conta do anel do Palco, [barProgress]); só sem mapa
     * com compassos cai para a partitura ([gridBarNumber]). Na captura do S25 (0:28, 169,995 BPM, Tempo 1 em 0,379 s)
     * o rodapé dizia c. 21 e o Palco c. 20: o número vinha da partitura, que pode ter o Tempo 1 conferido pela bateria
     * (BarPhase) ou compassos a mais no início — o mapa do VS é a referência única.
     */
    fun footerBar(vsMap: BeatgridOps.Grid?, posSec: Float, scoreNumber: Int?, barOffset: Int): Int? =
        barProgress(vsMap, posSec)?.first ?: gridBarNumber(scoreNumber, barOffset)
}

private fun StudioCategory.accent(): Color = when (this) {
    StudioCategory.TEMPO -> LedGreen
    StudioCategory.PITCH -> LedAmber
    StudioCategory.SYNC -> AccentCyan
}

/** Botão de categoria (v7.3): ícone + LED + título em cima, resumo embaixo; acende quando algo está ligado. */
@Composable
internal fun StudioCategoryButton(
    category: StudioCategory,
    state: StudioControlsState,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArrow: Boolean = true,
    heightDp: Int = 52,
    oneLine: Boolean = false
) {
    val active = StudioCategories.active(category, state)
    val warn = category == StudioCategory.SYNC && state.syncWarning
    val accent = if (warn) LedAmber else category.accent()
    val lit = active || warn
    val ms = StageUi.motionMs(StageUi.ANIM_MS, rememberAnimScale())
    val angle by animateFloatAsState(if (open) 180f else 0f, if (ms == 0) snap() else tween(ms), label = "setaCategoria")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            // V7.7.2: altura MÍNIMA (nunca fixa abaixo das linhas de texto — cortava "100%", "original", "ajustada")
            .heightIn(min = heightDp.dp)
            .clip(stageShape(12.dp))
            .background(if (lit) accent.copy(alpha = 0.16f) else BgDark)
            .border(if (open) 2.dp else 1.dp, if (open || lit) accent else BorderSubtle, stageShape(12.dp))
            .stagePress(onClick = onClick)
            .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
    ) {
        val tint = if (lit || open) accent else TextPrimary
        val summary = StudioCategories.summary(category, state)
        // V7.7.2: conteúdo em helpers (o botão passou de 120 registradores no dex-guard)
        if (oneLine) CategoryOneLine(category, tint, accent, lit, summary, Modifier.weight(1f))
        else CategoryTwoLines(category, tint, accent, lit, summary, Modifier.weight(1f))
        if (showArrow) Icon(Icons.Default.KeyboardArrowDown, contentDescription = if (open) "Fechar ${category.title}" else "Abrir ${category.title}",
            tint = if (open) accent else TextSecondary, modifier = Modifier.size(18.dp).rotate(angle))
    }
}

/** V7.7.2 (paisagem): "[ícone] Tempo & Loop      • 100%" numa linha só. */
@Composable
private fun CategoryOneLine(category: StudioCategory, tint: Color, accent: Color, lit: Boolean, summary: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(category.icon, color = if (tint == TextPrimary) TextSecondary else tint, fontSize = 12.sp)
        Spacer(Modifier.width(4.dp))
        Text(category.title, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        StageLed(accent, on = lit, size = 6)
        Spacer(Modifier.width(4.dp))
        Text(summary, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
    }
}

/** Título em cima, LED + resumo embaixo (linhas justas de [StudioHeaderSpec.LINE_SP]). */
@Composable
private fun CategoryTwoLines(category: StudioCategory, tint: Color, accent: Color, lit: Boolean, summary: String, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(category.icon, color = if (tint == TextPrimary) TextSecondary else tint, fontSize = 12.sp)
            Spacer(Modifier.width(4.dp))
            Text(category.title, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false, lineHeight = StudioHeaderSpec.LINE_SP.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            StageLed(accent, on = lit, size = 6)
            Spacer(Modifier.width(4.dp))
            Text(summary, color = TextSecondary, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, lineHeight = StudioHeaderSpec.LINE_SP.sp)
        }
    }
}

/** As 3 categorias: uma linha (em pé) ou uma coluna (painel lateral estreito). */
@Composable
internal fun StudioCategoryBar(
    state: StudioControlsState,
    open: StudioCategory?,
    grid: Boolean,
    onToggle: (StudioCategory) -> Unit
) {
    val cats = StudioCategory.entries
    if (grid) {
        // V7.7 (paisagem): grade compacta — Tempo & Loop na largura toda, Tom | Sincronia lado a lado, 40 dp cada
        // (antes 3 × 52 dp em pilha: Sincronia encostava na borda de baixo em telas de 360 dp)
        // V7.7.2: Tempo & Loop numa linha (34 dp) e Tom | Sincronia com as 2 linhas inteiras (mín. 46 dp)
        Column(verticalArrangement = Arrangement.spacedBy(StudioHeaderSpec.SIDE_GAP_DP.dp)) {
            cats.firstOrNull()?.let { c ->
                StudioCategoryButton(c, state, open == c, { onToggle(c) }, Modifier.fillMaxWidth(), heightDp = StudioHeaderSpec.SIDE_ROW1_DP, oneLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                cats.drop(1).forEach { c ->
                    StudioCategoryButton(c, state, open == c, { onToggle(c) }, Modifier.weight(1f), showArrow = false, heightDp = StudioHeaderSpec.SIDE_ROW2_DP)
                }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            cats.forEach { c -> StudioCategoryButton(c, state, open == c, { onToggle(c) }, Modifier.weight(1f), showArrow = false) }
        }
    }
}

/** Gaveta única: abre suave (160 ms) com o conteúdo da categoria aberta; fecha ao tocar de novo ou na partitura. */
@Composable
internal fun StudioDrawer(open: StudioCategory?, modifier: Modifier = Modifier, content: @Composable (StudioCategory) -> Unit) {
    val scale = rememberAnimScale()
    val ms = StageUi.motionMs(StageUi.ANIM_MS, scale)
    val shown = remember { arrayOfNulls<StudioCategory>(1) }
    if (open != null) shown[0] = open
    AnimatedVisibility(
        visible = open != null,
        modifier = modifier,
        enter = if (ms == 0) fadeIn(snap()) else expandVertically(tween(ms)) + fadeIn(tween(ms)),
        exit = if (ms == 0) fadeOut(snap()) else shrinkVertically(tween(StageUi.motionMs(StageUi.ANIM_FAST_MS, scale))) +
            fadeOut(tween(StageUi.motionMs(StageUi.ANIM_FAST_MS, scale)))
    ) {
        val c = shown[0] ?: return@AnimatedVisibility
        Column(
            Modifier.fillMaxWidth().clip(stageShape(12.dp)).border(1.dp, c.accent().copy(alpha = 0.6f), stageShape(12.dp))
                .background(BgDark).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(c.title, color = c.accent(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            content(c)
        }
    }
}

/** Play/Pause ≥ 56 dp com trava contra toque duplo, vibração e escala ao tocar. */
@Composable
internal fun StudioPlayButton(isPlaying: Boolean, canPlay: Boolean, sizeDp: Int = StageUi.MAIN_ACTION_MIN_DP, onPlayPause: () -> Unit) {
    var lastTap by remember { mutableLongStateOf(0L) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(stageShape(14.dp))
            .background(if (canPlay) AccentCyan else AccentCyan.copy(alpha = 0.3f))
            .border(if (isPlaying) 2.dp else 0.dp, if (isPlaying) Color.White else Color.Transparent, stageShape(14.dp))
            .stagePress {
                val now = android.os.SystemClock.uptimeMillis()
                if (StageUi.tapAllowed(lastTap, now, busy = false)) { lastTap = now; onPlayPause() }
            }
    ) {
        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "Pausar" else "Tocar", tint = Color.Black, modifier = Modifier.size(30.dp))
    }
}

/** Relógio + compasso atual + velocidade (toque abre Tempo & Loop). */
@Composable
internal fun StudioClock(posSec: Float, durSec: Float, barLabel: String?, speedPct: Int, onSpeedTap: () -> Unit,
                         modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("${formatClock(posSec)} / ${formatClock(durSec)}", color = TextPrimary, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (barLabel != null) {
                Text(barLabel, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                Spacer(Modifier.width(6.dp))
            }
            // v7.8e: com o número da pauta ao lado, os 100% saem para o rótulo caber (a velocidade segue em Tempo & Loop)
            if (speedPct != 100 || barLabel?.contains(StudioBarLabels.SCORE_MARK) != true) Text(
                "$speedPct%", color = if (speedPct != 100) LedGreen else TextSecondary, fontSize = 11.sp,
                fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.clip(stageShape(6.dp)).stagePress(onClick = onSpeedTap).padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

/** Chave única A/B: [A · Stem | B · Synth]; tocar o lado aceso desliga (sem botão órfão "A/B desl."). */
@Composable
internal fun StudioAbSwitch(side: StudyTools.AbSide, onSide: (StudyTools.AbSide) -> Unit, modifier: Modifier = Modifier,
                            compact: Boolean = false, heightDp: Int = 40) {
    val sel = when (side) {
        StudyTools.AbSide.STEM -> 0
        StudyTools.AbSide.SYNTH -> 1
        StudyTools.AbSide.OFF -> -1
    }
    StageSegmented(
        options = if (compact) listOf("A", "B") else listOf("A · Stem", "B · Synth"), selected = sel, accent = LedAmber,
        height = heightDp.dp, fontSize = if (compact) 13 else 11,
        modifier = modifier,
        onSelect = { i ->
            val target = if (i == 0) StudyTools.AbSide.STEM else StudyTools.AbSide.SYNTH
            onSide(if (target == side) StudyTools.AbSide.OFF else target)
        }
    )
}

/** Faixa exibida (abre a folha de faixas e mixer do synth). */
@Composable
internal fun StudioTrackChip(trackName: String, onOpenTracks: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.defaultMinSize(minHeight = StageUi.TOUCH_MIN_DP.dp).clip(stageShape(10.dp))
            .background(AccentCyan.copy(alpha = 0.14f)).stagePress(onClick = onOpenTracks).padding(horizontal = 10.dp)
    ) {
        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Column {
            Text("Faixa exibida", color = TextSecondary, fontSize = 10.sp, maxLines = 1)
            Text(trackName, color = AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Ponto de status da sincronia (verde = .beatmap ok; âmbar = sem VS/grade ou revisar). */
@Composable
internal fun StudioSyncStatus(text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) AccentGreen else LedAmber))
        Spacer(Modifier.width(6.dp))
        Text(text, color = TextSecondary, fontSize = 11.sp, maxLines = 2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioChipFlow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/**
 * V7.7 — faixa fina do título no topo da partitura (retrato e paisagem): título completo (14 sp SemiBold, uma linha) e o
 * menu ⋮ fixo no canto direito da tela; editando, o "✓ Concluir" fica nessa mesma faixa. Os controles (A/B + pílula) vão na linha de
 * baixo (retrato) ou na coluna da direita (paisagem), sem disputar largura com o título.
 */
@Composable
internal fun StudioTitleStrip(
    title: String,
    editing: Boolean,
    onDoneEditing: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
    /** v7.8e: controles de leitura entre o título e o ⋮ (paisagem). */
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth().height(StudioHeaderSpec.TITLE_STRIP_DP.dp).padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = CockpitTone.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (editing) {
            Text("✓ Concluir", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(stageShape(10.dp)).background(LedAmber).stagePress(onClick = onDoneEditing)
                    .padding(horizontal = 10.dp, vertical = 5.dp))
        }
        trailing()
        Icon(
            Icons.Default.MoreVert, contentDescription = "Importar, buscar, transcrever, editar e exportar", tint = TextSecondary,
            modifier = Modifier.size(StudioHeaderSpec.TITLE_STRIP_DP.dp).clip(CircleShape).stagePress(onClick = onOpenMenu).padding(6.dp)
        )
    }
}

/** V7.7 — medidas do cabeçalho do Estúdio. */
internal object StudioHeaderSpec {
    /** Faixa do título + ⋮. */
    const val TITLE_STRIP_DP = 32
    /** Respiro acima da partitura (anotações "③ = F ⑥ = C" não encostam na borda). */
    const val SCORE_TOP_PAD_DP = 8
    const val SCORE_END_PAD_DP = 10
    fun scoreStartPadDp(side: Boolean): Int = if (side) 12 else 0
    /** Paisagem: espaço entre os blocos da coluna da direita e as margens de cima/baixo. */
    const val SIDE_GAP_DP = 4
    const val SIDE_TOP_PAD_DP = 4
    const val SIDE_BOTTOM_PAD_DP = 10
    /** V7.7.2 (S25: Tom/Sincronia cortados em 40 dp fixos) — Tempo & Loop em 1 linha; Tom | Sincronia com 2 linhas. */
    const val SIDE_ROW1_DP = 34
    const val SIDE_ROW2_DP = 46
    /** Altura de linha dos textos dos botões de categoria (2 linhas + 4 + 4 dp de respiro cabem nos 46 dp). */
    const val LINE_SP = 15
    const val CATEGORY_PAD_V_DP = 4
    /** Paisagem: blocos de cima mais baixos (pílula, A/B, Play, SYNTH|VS|MISTO). */
    const val SIDE_PILL_DP = 44
    const val SIDE_AB_DP = 30
    const val SIDE_PLAY_DP = 48
    const val SIDE_MODE_DP = 40

    /**
     * Altura da coluna da direita em paisagem (sem gaveta aberta nem faixa de trabalho): pílula · A/B · Play · SYNTH|VS|MISTO ·
     * Tempo & Loop (1 linha) · Tom | Sincronia (2 linhas) · espaços e margens. Teste: ≤ 305 dp.
     */
    fun sidePanelDp(): Int = SIDE_TOP_PAD_DP + SIDE_PILL_DP + SIDE_AB_DP + SIDE_PLAY_DP + SIDE_MODE_DP +
        SIDE_ROW1_DP + SIDE_ROW2_DP + 5 * SIDE_GAP_DP + SIDE_BOTTOM_PAD_DP

    /** Menor altura que as 2 linhas de texto do botão de categoria precisam (nenhum card pode ser menor). */
    fun twoLineMinDp(fontScale: Float = 1f): Int = Math.ceil(2 * LINE_SP * fontScale + 2.0 * CATEGORY_PAD_V_DP).toInt()

    /** "Título — Artista" (artista da música do Setlist; senão o da partitura). */
    fun title(song: String, songArtist: String, scoreArtist: String): String {
        val artist = songArtist.ifBlank { scoreArtist }.trim()
        return if (artist.isEmpty() || song.isBlank()) song.ifBlank { artist } else "$song — $artist"
    }
}
