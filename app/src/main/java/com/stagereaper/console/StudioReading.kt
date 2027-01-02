package com.stagereaper.console

import alphaTab.AlphaTabView
import alphaTab.model.Score
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * v7.8e — leitura da partitura: Pauta/TAB, tamanho, rolagem, cursor leve, número do compasso e a barra
 * Copiar | Colar | Desfazer.
 */

internal object StudioReading {
    val STAVES = listOf(StudioViewMode.BOTH, StudioViewMode.TAB, StudioViewMode.SCORE)
    val ZOOMS = listOf(80, 100, 125, 150)

    fun scrollLabel(continuous: Boolean): String = if (continuous) "↔ Tira" else "▤ Página"

    /** Explica o botão Página / Tira na hora do toque. */
    fun scrollHint(continuous: Boolean): String =
        if (continuous) "Tira: a partitura corre para o lado, um sistema por vez" else "Página: a partitura inteira, rolando para baixo"

    fun zoom(current: Int, delta: Int): Int = ZOOMS[(ZOOMS.indexOf(current).coerceAtLeast(0) + delta).coerceIn(ZOOMS.indices)]

    /** Uma linha só: pauta e TAB cabem na altura do visor. Página: 0,9 de sempre. O tamanho escolhido multiplica. */
    fun scale(horizontal: Boolean, heightDp: Int, zoomPct: Int): Double =
        Math.round(StageLayout.alphaTabScale(horizontal, heightDp) * zoomPct).toDouble() / 100.0
}

/**
 * O número do compasso é um só: o do mapa do VS (Palco, player, Cifra). A pauta é a exceção que não dá para mudar: o
 * alphaTab desenha a posição do compasso no arquivo, e a transcrição guarda a anacruse como compasso 1.
 */
internal object StudioBarLabels {
    const val SCORE_MARK = "♪"

    fun clock(label: String?, bar: Int?, scoreNumber: Int?, scoreVisible: Boolean): String? =
        if (label == null || !scoreVisible || scoreNumber == null || bar == null || bar.coerceAtLeast(1) == scoreNumber) label
        else "$label · $SCORE_MARK $scoreNumber"

    /** Frase da gaveta Sincronia; null quando os dois números são iguais. */
    fun explain(firstScoreNumber: Int?, barOffset: Int): String? {
        if (firstScoreNumber == null || barOffset == 0) return null
        val n = 10
        return "O compasso ${n - barOffset} desenhado na pauta ($SCORE_MARK) é o c. $n do VS" +
            if (barOffset == -1) ": a pauta conta a anacruse como compasso 1." else "."
    }
}

/** Compasso ativo: fundo leve com contorno, em vez do bloco verde. */
internal object ScoreCursorStyle {
    /** ~11% de verde. */
    const val BAR_FILL = 0x1C2ECC71
    private const val BAR_STROKE = 0xCC2ECC71.toInt()
    private const val STROKE_DP = 1.5f

    /**
     * O alphaTab só aceita a cor de fundo; o contorno entra no View do cursor de compasso dele, achado pelo nome da
     * classe. Não achou (versão nova da lib): fica só o fundo leve.
     */
    fun apply(view: AlphaTabView) {
        val bar = find(view) { it.javaClass.name.contains("createCursors\$barCursor") } ?: return
        if (bar.background is GradientDrawable) return
        val density = view.resources.displayMetrics.density
        bar.background = GradientDrawable().apply {
            setColor(BAR_FILL)
            setStroke((STROKE_DP * density).toInt().coerceAtLeast(1), BAR_STROKE)
            cornerRadius = 4f * density
        }
    }

    private fun find(v: View, match: (View) -> Boolean): View? {
        if (match(v)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), match)?.let { return it }
        return null
    }
}

// ---------------- controles de leitura ----------------

@Composable
private fun StaveSwitch(m: StudioSongModel, score: Score, modifier: Modifier, heightDp: Int) {
    val percussion = StudioEditor.isPercussion(score, m.displayedTrack)
    val modes = StudioReading.STAVES
    StageSegmented(
        options = modes.map { it.label }, selected = if (percussion) 0 else modes.indexOf(m.staveMode),
        onSelect = { m.setViewMode(modes[it]) }, modifier = modifier, height = heightDp.dp, fontSize = 10,
        enabledAt = { !percussion || it == 0 }
    )
}

@Composable
private fun ReadChip(text: String, description: String, enabled: Boolean = true, heightDp: Int = 34, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(heightDp.dp).clip(stageShape(8.dp)).background(BgDark).border(1.dp, BorderSubtle, stageShape(8.dp))
            .semantics { contentDescription = description }.stagePress { if (enabled) onClick() }.padding(horizontal = 9.dp)
    ) {
        Text(text, color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.4f), fontSize = 12.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** Em pé: [Pauta+TAB | Só TAB | Só Pauta] · rolagem · tamanho. */
@Composable
internal fun StudioPortraitReadTools(m: StudioSongModel, score: Score) {
    val s = m.session
    val zoom = s.scoreZoom
    Row(
        Modifier.fillMaxWidth().background(CardDark).padding(start = 10.dp, end = 10.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        StaveSwitch(m, score, Modifier.weight(1f), 34)
        ScrollChip(m, side = false, 34)
        ZoomChips(zoom, 34) { s.scoreZoom = it }
    }
}

/** "▤ Página" / "↔ Tira": a mesma chave em pé e deitado, com a escolha guardada para cada posição. */
@Composable
private fun ScrollChip(m: StudioSongModel, side: Boolean, heightDp: Int) {
    val s = m.session
    val strip = s.scoreStrip(side)
    val label = StudioReading.scrollLabel(strip)
    ReadChip(label, "Rolagem da partitura: $label. Toque para trocar.", heightDp = heightDp) {
        s.setScoreStrip(m.context, side, !strip)
        Toast.makeText(m.context, StudioReading.scrollHint(!strip), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ZoomChips(zoom: Int, heightDp: Int, onChange: (Int) -> Unit) {
    ReadChip("A−", "Diminuir a partitura ($zoom%)", zoom > StudioReading.ZOOMS.first(), heightDp) { onChange(StudioReading.zoom(zoom, -1)) }
    ReadChip("A+", "Aumentar a partitura ($zoom%)", zoom < StudioReading.ZOOMS.last(), heightDp) { onChange(StudioReading.zoom(zoom, +1)) }
}

/** Deitado, na faixa do título: Pauta/TAB, A− / A+ e Página/Tira; com a coluna recolhida, também o Play e "Controles". */
@Composable
internal fun StudioSideReadTools(m: StudioSongModel, env: StudioEnv, score: Score) {
    if (!m.showCifra) {
        StaveSwitch(m, score, Modifier.width(190.dp), 28)
        ZoomChips(m.session.scoreZoomSide, 28) { m.session.scoreZoomSide = it }
        ScrollChip(m, side = true, 28)
    }
    if (!m.editing) StudioPanelToggle(m, env)
}

/** Coluna recolhida pelo menu ⋮ ("Esconder os controles"): o Play continua à mão aqui, e "Controles" a traz de volta. */
@Composable
internal fun StudioPanelToggle(m: StudioSongModel, env: StudioEnv) {
    if (!m.session.panelHidden) return
    StudioPlayButton(env.isVsPlaying, env.hasStageAudio || m.silentActive, 30) { m.playPause(env) }
    ReadChip("Controles", "Mostrar os controles", heightDp = 28) { m.session.panelHidden = false }
}

// ---------------- Copiar | Colar | Desfazer ----------------

/** O que a barra mostra para a batida escolhida. */
internal class StudioClipBarState(val copyNote: Boolean, val copyBar: String, val paste: String, val pasteOn: Boolean, val undoOn: Boolean) {
    companion object {
        fun of(info: StudioBeatInfo, note: StudioNoteClip.Clip?, bar: StudioScoreEditorBars.Clip?, canUndo: Boolean, busy: Boolean) = StudioClipBarState(
            copyNote = !busy && (info.drumKeys.isNotEmpty() || info.fretsByString.any { it >= 0 }),
            copyBar = "Copiar compasso ${info.barNumber}",
            paste = when {
                note != null -> "Colar nota"
                bar != null -> "Colar c. ${bar.barNumber}"
                else -> "Colar"
            },
            // colar o compasso nele mesmo não faz nada
            pasteOn = !busy && (note != null || (bar != null && bar.barNumber != info.barNumber)),
            undoOn = canUndo && !busy
        )

        /** Editando, sempre que há batida escolhida; lendo, só com a música parada e fora do Modo show. */
        fun visible(selected: Boolean, editing: Boolean, playing: Boolean, cifra: Boolean, showMode: Boolean): Boolean =
            selected && !cifra && (editing || (!playing && !showMode))
    }
}

@Composable
internal fun StudioClipBarHost(m: StudioSongModel, env: StudioEnv, score: Score) {
    val editing = m.editing
    val playing = env.isVsPlaying
    val sel = m.selectedRef
    // tocando, a escolha para copiar sai (inclusive a de um toque durante a música), para a barra não surgir na próxima pausa
    LaunchedEffect(playing, sel) { if (playing && !m.editing) m.selection = null }
    if (!StudioClipBarState.visible(sel != null, editing, playing, m.showCifra, ShowMode.on)) return
    val info = remember(score, sel) { sel?.let { beatInfoOf(score, it) } } ?: return
    StudioClipBar(StudioClipBarState.of(info, m.noteClip, m.barClip, m.undoStack.isNotEmpty(), m.editBusy), m.editActions,
        onClose = if (editing) null else ({ m.selection = null }))
}

@Composable
private fun StudioClipBar(s: StudioClipBarState, act: StudioEditActions, onClose: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().background(CardDark).padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        ClipButton("Copiar nota", s.copyNote, AccentCyan, Modifier.weight(1f), act.onCopyNote)
        ClipButton(s.copyBar, true, AccentCyan, Modifier.weight(1.3f), act.onCopyBar)
        ClipButton(s.paste, s.pasteOn, AccentGreen, Modifier.weight(1f), act.onPaste)
        ClipButton("Desfazer", s.undoOn, LedAmber, Modifier.weight(1.1f), act.onUndo)
        if (onClose != null) ClipButton("✕", true, TextSecondary, Modifier.width(34.dp), onClose, "Fechar a barra de copiar")
    }
}

@Composable
private fun ClipButton(text: String, enabled: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit, description: String = text) {
    val tint = if (enabled) accent else TextSecondary.copy(alpha = 0.4f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(44.dp).clip(stageShape(9.dp)).background(BgDark).border(1.dp, tint.copy(alpha = 0.6f), stageShape(9.dp))
            .semantics { contentDescription = if (enabled) description else "$description, indisponível" }
            .stagePress { if (enabled) onClick() }.padding(horizontal = 3.dp)
    ) {
        Text(text, color = tint, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2,
            textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}
