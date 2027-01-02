package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * V7.5 — acompanhamento da letra (Kotlin puro, testado na JVM): posição da música pelo VS ou, só com o Click, pelo
 * compasso e tempo do motor convertidos pelo BPM; verso ativo; alvo para centralizar; pausa de 3 s após arrasto.
 */
internal object LyricsFollow {
    const val PAUSE_MS = 3000L

    /** Segundos desde o 1º tempo do compasso 1 com só o Click tocando (compasso e tempo 1-based). */
    fun clickPositionSec(bar: Int, beat: Int, beatsPerBar: Int, bpm: Float): Float? {
        if (bpm <= 0f || bar < 1 || beatsPerBar < 1) return null
        val beats = (bar - 1) * beatsPerBar + (beat - 1).coerceAtLeast(0)
        return beats * 60f / bpm
    }

    /** Posição da música: o VS quando há áudio rodando ou posicionado; senão o Click tocando; senão nenhuma. */
    fun songPositionSec(hasAudio: Boolean, vsPlaying: Boolean, vsPosSec: Float, clickPlaying: Boolean, clickPosSec: Float?): Float? = when {
        hasAudio && (vsPlaying || vsPosSec > 0f) -> vsPosSec
        clickPlaying -> clickPosSec
        else -> null
    }

    /** Verso sincronizado ativo (o último que já começou); -1 antes do 1º ou sem posição. */
    fun activeSynced(times: List<Float>, posSec: Float?): Int = if (posSec == null) -1 else times.indexOfLast { it <= posSec }

    /** Letra sem tempos: linha proporcional à posição do VS (sem VS não há como saber). */
    fun activePlain(lineCount: Int, posSec: Float?, durSec: Float): Int =
        if (posSec == null || durSec <= 1f || lineCount == 0) -1 else ((posSec / durSec) * lineCount).toInt().coerceIn(0, lineCount - 1)

    /** Item do topo para o verso [active] ficar no meio dos [visible] itens visíveis. */
    fun centerTarget(active: Int, visible: Int): Int = (active - visible / 2).coerceAtLeast(0)
}

/** Pausa da rolagem automática: arrastar com o dedo pausa; 3 s depois de soltar ela volta (o botão segue ON). */
internal class AutoScrollGate {
    var dragging = false
        private set
    var pausedUntilMs = 0L
        private set

    fun dragStart() { dragging = true }

    fun dragEnd(nowMs: Long) {
        dragging = false
        pausedUntilMs = nowMs + LyricsFollow.PAUSE_MS
    }

    fun canAutoScroll(nowMs: Long, enabled: Boolean): Boolean = enabled && !dragging && nowMs >= pausedUntilMs
}

/** "Rolagem Auto" salva nas preferências do Palco (ligada por padrão). */
internal object LyricsFollowPrefs {
    const val PREFS = "stagereaper_palco_prefs"
    const val KEY = "lyrics_auto_scroll"
    const val DEFAULT_ON = true

    fun read(store: CymbalFilterPrefs.Store): Boolean = store.get(KEY, DEFAULT_ON)

    fun write(store: CymbalFilterPrefs.Store, on: Boolean) = store.put(KEY, on)

    private class Shared(context: android.content.Context) : CymbalFilterPrefs.Store {
        private val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        override fun get(key: String, default: Boolean): Boolean = p.getBoolean(key, default)
        override fun put(key: String, value: Boolean) { p.edit().putBoolean(key, value).apply() }
    }

    fun isOn(context: android.content.Context): Boolean = read(Shared(context))

    fun set(context: android.content.Context, on: Boolean) = write(Shared(context), on)

    fun label(on: Boolean): String = if (on) "Rolagem Auto: ON" else "Rolagem Auto: OFF"
}

/** Linhas exibidas: versos sincronizados (com tempo) ou a letra livre. */
private class LyricLines(val texts: List<String>, val times: List<Float>?)

/**
 * V7.5 — sub-aba Letra em largura plena: cabeçalho com "Rolagem Auto: ON/OFF", seções e a lista. Com ON, o verso
 * cantado vai para o meio da tela a cada troca; arrastar pausa 3 s. Toque num verso salta o VS.
 */
@Composable
internal fun PalcoLyricsPane(ui: PalcoUiState, act: PalcoActions, wide: Boolean, modifier: Modifier) {
    val song = ui.s.song
    if (song == null) {
        Column(modifier.padding(10.dp)) {
            TactileButton("Abrir Setlist para escolher ou criar música", onClick = ui.s.onGoToSetlist, accent = AccentCyan,
                modifier = Modifier.fillMaxWidth(), height = 48.dp)
        }
        return
    }
    val context = LocalContext.current
    var auto by remember { mutableStateOf(LyricsFollowPrefs.isOn(context)) }
    val lines = remember(song.id, song.syncedLines, song.lyricsAndChords) { lyricLinesOf(song) }
    val active = activeLine(ui, lines)
    Column(modifier.padding(start = 10.dp, end = 10.dp, top = if (wide) 2.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 2.dp else 6.dp)) {
        LyricsHeader(song, MiniPlayerSpec.title(ui.v.title, song.title), auto, wide) { auto = !auto; LyricsFollowPrefs.set(context, auto) }
        if (lines.texts.isEmpty()) {
            LyricsEmpty(ui.s.onGoToSetlist)
        } else {
            LyricsList(lines, active, auto, ui, act, wide, Modifier.weight(1f))
        }
    }
}

private fun lyricLinesOf(song: SetlistSong): LyricLines =
    if (song.syncedLines.isNotEmpty()) LyricLines(song.syncedLines.map { it.text }, song.syncedLines.map { it.timeSec })
    else LyricLines(song.lyricsAndChords.lines().filter { it.isNotBlank() }, null)

/** Verso ativo pelo VS ou, só com o Click, pelo compasso/tempo do motor (lido quando o tempo muda). */
@Composable
private fun activeLine(ui: PalcoUiState, lines: LyricLines): Int {
    val m = ui.m
    val clickOnly = m.playing && !ui.v.playing
    val clickPos = if (clickOnly) {
        LyricsFollow.clickPositionSec(NativeAudioBridge.getCurrentBarNumber(), m.currentBeat, m.timeSigNum, m.bpm)
    } else null
    val pos = LyricsFollow.songPositionSec(ui.v.hasAudio, ui.v.playing, ui.v.posSec, m.playing, clickPos)
    val times = lines.times
    return if (times != null) LyricsFollow.activeSynced(times, pos)
    else LyricsFollow.activePlain(lines.texts.size, if (ui.v.hasAudio) pos else null, ui.v.durSec)
}

@Composable
private fun LyricsHeader(song: SetlistSong, title: String, auto: Boolean, wide: Boolean, onToggle: () -> Unit) {
    val sections = remember(song.lyricsAndChords) { StageParsers.extractSections(song.lyricsAndChords).map { it.label } }
    // V7.5: o mesmo título do Cockpit e do Mini Player (VS vinculado; sem VS, o nome do Setlist)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        // v7.8c-ui: deitado as seções sobem para esta linha; a altura que elas ocupavam vira mais versos na tela
        // (e só reservam lugar quando existem: sem seções o título usa a linha inteira)
        if (LyricsHeaderSpec.sectionsInRow(wide, sections.size)) Box(Modifier.weight(1f)) { LyricSections(sections) }
        TactileButton(LyricsFollowPrefs.label(auto), onClick = onToggle, active = auto, accent = AccentCyan, fontSize = 12, height = if (wide) 34.dp else 40.dp)
    }
    if (!wide) LyricSections(sections)
}

internal object LyricsHeaderSpec {
    fun sectionsInRow(wide: Boolean, count: Int): Boolean = wide && count > 0
}

@Composable
private fun LyricSections(sections: List<String>) {
    if (sections.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        sections.forEach { BadgePill(text = it, color = AccentCyan) }
    }
}

@Composable
private fun LyricsList(
    lines: LyricLines, active: Int, auto: Boolean, ui: PalcoUiState, act: PalcoActions, wide: Boolean, modifier: Modifier
) {
    val state = rememberLazyListState()
    val gate = remember { AutoScrollGate() }
    var resumeTick by remember { mutableIntStateOf(0) }
    var dragEnds by remember { mutableIntStateOf(0) }
    WatchDrags(state, gate) { dragEnds++ }
    LaunchedEffect(dragEnds) {
        if (dragEnds == 0) return@LaunchedEffect
        delay(LyricsFollow.PAUSE_MS)          // novo arrasto reinicia a espera (o efeito anterior é cancelado)
        resumeTick++
    }
    LaunchedEffect(active, auto, resumeTick) {
        if (active < 0 || !gate.canAutoScroll(System.currentTimeMillis(), auto)) return@LaunchedEffect
        val visible = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
        state.animateScrollToItem(LyricsFollow.centerTarget(active, visible))
    }
    LazyColumn(state = state, modifier = modifier.fillMaxSize().scrollHint(state, 22.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        itemsIndexed(lines.texts) { idx, text ->
            LyricRow(text, lines.times?.getOrNull(idx), idx == active, if (wide) 4 else 7) { jumpTo(idx, lines, ui, act) }
        }
    }
}

/** Arrastar com o dedo pausa a rolagem automática; ao soltar avisa ([onDragEnd]) para contar os 3 s. */
@Composable
private fun WatchDrags(state: LazyListState, gate: AutoScrollGate, onDragEnd: () -> Unit) {
    LaunchedEffect(state) {
        state.interactionSource.interactions.collect { i ->
            when (i) {
                is DragInteraction.Start -> gate.dragStart()
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    gate.dragEnd(System.currentTimeMillis())
                    onDragEnd()
                }
            }
        }
    }
}

private fun jumpTo(idx: Int, lines: LyricLines, ui: PalcoUiState, act: PalcoActions) {
    val v = ui.v
    if (!v.hasAudio || v.durSec <= 1f) { ui.s.onNotifyNoVs(); return }
    val t = lines.times?.getOrNull(idx) ?: (idx.toFloat() / maxOf(1, lines.texts.size - 1) * v.durSec)
    act.va.onSeek(t)
}

@Composable
private fun LyricRow(text: String, timeSec: Float?, current: Boolean, padV: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(stageShape(8.dp))
            .background(if (current) AccentGreen.copy(alpha = 0.16f) else BgDark)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = padV.dp)
    ) {
        Text(text, color = if (current) AccentGreen else TextPrimary.copy(alpha = 0.88f),
            fontWeight = if (current) FontWeight.ExtraBold else FontWeight.Normal, fontSize = if (current) 20.sp else 16.sp,
            lineHeight = if (current) 26.sp else 22.sp, modifier = Modifier.weight(1f))
        if (timeSec != null) {
            Text(StageStudioExtensions.formatDuration(timeSec), color = TextSecondary.copy(alpha = 0.6f), fontSize = 10.sp,
                style = TabularNums, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Sem letra: atalho discreto para a aba Setlist (lá a música é editada e a letra buscada online). */
@Composable
private fun LyricsEmpty(onGoToSetlist: () -> Unit) {
    MixerInset {
        Text("Sem letra cadastrada para esta música.", color = TextSecondary, fontSize = 12.sp)
        TactileButton("Abrir Setlist", onClick = onGoToSetlist, accent = AccentCyan, fontSize = 13, height = 44.dp)
    }
}
