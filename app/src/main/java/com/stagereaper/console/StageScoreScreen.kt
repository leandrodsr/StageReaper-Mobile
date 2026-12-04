package com.stagereaper.console

import alphaTab.AlphaTabView
import alphaTab.LayoutMode
import alphaTab.PlayerMode
import alphaTab.ScrollMode
import alphaTab.Settings
import alphaTab.model.Score
import alphaTab.model.Track
import alphaTab.synth.IExternalMediaHandler
import alphaTab.synth.IExternalMediaSynthOutput
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import alphaTab.model.Color as AtColor

/** Janela após um toque na partitura em que um seek pedido pelo alphaTab é aceito (ms). */
private const val TOUCH_SEEK_WINDOW_MS = 700L

/**
 * Container que carimba o instante do último toque. O alphaTab só pode mover o VS (seek) logo depois de um
 * toque do músico; seeks internos (fim da partitura, re-render) nunca mexem no áudio.
 */
private class TouchStampFrameLayout(context: Context) : FrameLayout(context) {
    @Volatile
    var lastTouchUptimeMs: Long = 0L

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        lastTouchUptimeMs = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }
}

private fun buildAlphaTabSettings(landscape: Boolean): Settings = Settings().apply {
    core.engine = "skia"
    display.layoutMode = if (landscape) LayoutMode.Horizontal else LayoutMode.Page
    display.scale = if (landscape) 0.95 else 0.9
    display.resources.mainGlyphColor = AtColor(236.0, 238.0, 242.0, 255.0)
    display.resources.secondaryGlyphColor = AtColor(236.0, 238.0, 242.0, 110.0)
    display.resources.scoreInfoColor = AtColor(236.0, 238.0, 242.0, 255.0)
    display.resources.staffLineColor = AtColor(118.0, 122.0, 134.0, 255.0)
    display.resources.barSeparatorColor = AtColor(150.0, 154.0, 166.0, 255.0)
    display.resources.barNumberColor = AtColor(46.0, 204.0, 113.0, 255.0)
    // Relógio mestre único: o alphaTab NÃO toca áudio, só recebe a posição do motor Oboe
    player.playerMode = PlayerMode.EnabledExternalMedia
    player.enableCursor = true
    player.enableAnimatedBeatCursor = true
    player.enableUserInteraction = true
    player.scrollMode = ScrollMode.Continuous
}

private fun formatClock(sec: Float): String {
    val s = sec.coerceAtLeast(0f).toInt()
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

private fun trackOf(score: Score?, index: Int): Track? {
    val s = score ?: return null
    val count = s.tracks.length.toInt()
    if (count <= 0) return null
    return s.tracks[index.coerceIn(0, count - 1)]
}

/**
 * 7ª aba — Estúdio (Etapa 7.1: visor + sincronia com o VS).
 *
 * Fonte única: a música ativa do Setlist e o VS/.beatmap já vinculados a ela. O cursor verde segue o
 * playhead real do motor Oboe (descontada a latência de saída), convertido em compasso pelos sync points
 * gerados do `.beatmap` v5.
 */
@Composable
fun StudioTab(
    isLandscape: Boolean,
    activeSong: SetlistSong?,
    activeVsTrack: VsTrackItem?,
    hasStageAudio: Boolean,
    isVsPlaying: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    onToggleVsPlay: () -> Unit,
    onGoToSetlist: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val songId = activeSong?.id

    if (activeSong == null || songId == null) {
        StudioEmptyState(
            title = "Nenhuma música ativa",
            message = "O Estúdio usa a música selecionada no Setlist, com o VS e o .beatmap já vinculados a ela.",
            actionLabel = "Abrir Setlist",
            onAction = onGoToSetlist
        )
        return
    }

    var meta by remember(songId) { mutableStateOf<StudioScoreMeta?>(null) }
    var score by remember(songId) { mutableStateOf<Score?>(null) }
    var loading by remember(songId) { mutableStateOf(true) }
    var loadError by remember(songId) { mutableStateOf<String?>(null) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var audioMode by remember { mutableStateOf(StudioAudioMode.VS) }
    var syncPointCount by remember(songId) { mutableStateOf(0) }

    LaunchedEffect(songId) {
        loading = true
        loadError = null
        val loadedMeta = withContext(Dispatchers.IO) { ScoreStorage.loadMeta(context, songId) }
        meta = loadedMeta
        score = if (loadedMeta != null) {
            withContext(Dispatchers.Default) { ScoreStorage.loadScore(context, loadedMeta) }
                .onFailure { loadError = "Não foi possível abrir a partitura salva: ${it.message ?: "erro"}" }
                .getOrNull()
        } else {
            null
        }
        loading = false
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { ScoreStorage.importFromUri(context, songId, uri) }
            when (result) {
                is ScoreStorage.ImportResult.Success -> {
                    meta = result.meta
                    score = result.score
                    loadError = null
                    onStatusMessage("Partitura importada: ${result.meta.originalFileName}")
                }
                is ScoreStorage.ImportResult.Failure -> onStatusMessage(result.message)
            }
            loading = false
        }
    }
    val launchImport = { importLauncher.launch(arrayOf("*/*")) }

    fun updateMeta(transform: (StudioScoreMeta) -> StudioScoreMeta) {
        val current = meta ?: return
        val next = transform(current)
        if (next == current) return
        meta = next
        scope.launch(Dispatchers.IO) { ScoreStorage.saveMeta(context, next) }
    }

    // Grade do VS (somente leitura): o .beatmap efetivo da faixa que está carregada no motor
    val beatPayload = remember(activeVsTrack?.beatMapPayload) { BeatMapPayload.parse(activeVsTrack?.beatMapPayload) }
    val beatGrid = remember(activeVsTrack?.beatMapPayload) {
        if (beatPayload?.isTrusted == true) ScoreSync.BeatGrid.fromBeatMapJson(activeVsTrack?.beatMapPayload) else null
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentCyan)
        }
        return
    }
    val readyMeta = meta
    val readyScore = score
    if (readyMeta == null || readyScore == null) {
        StudioEmptyState(
            title = activeSong.title,
            message = loadError ?: ("Importe a partitura/tablatura desta música (Guitar Pro .gp3 a .gp ou " +
                "MusicXML). O cursor seguirá o VS vinculado pelo .beatmap."),
            actionLabel = "Importar partitura",
            onAction = launchImport
        )
        return
    }

    // Sync points gerados do .beatmap — refeitos quando a grade ou o deslocamento mudam
    LaunchedEffect(readyScore, beatGrid, readyMeta.barOffset, readyMeta.fineOffsetMs) {
        val fallbackMs = (beatPayload?.downbeatSec ?: 0f) * 1000.0
        syncPointCount = ScoreSync.applySyncPoints(
            readyScore, beatGrid, readyMeta.barOffset, readyMeta.fineOffsetMs, fallbackMs
        )
    }

    val scoreView: @Composable (Modifier) -> Unit = { modifier ->
        AlphaTabScoreView(
            modifier = modifier,
            score = readyScore,
            trackIndex = readyMeta.displayedTrackIndex,
            landscape = isLandscape,
            vsDurSec = vsDurSec,
            isVsPlaying = isVsPlaying,
            syncRevision = syncPointCount * 1_000_003 + readyMeta.barOffset * 7919 + readyMeta.fineOffsetMs
        )
    }

    val selectedTrack = trackOf(readyScore, readyMeta.displayedTrackIndex)
    val trackLabel = selectedTrack?.name?.ifBlank { "Faixa ${readyMeta.displayedTrackIndex + 1}" } ?: "-"
    val header: @Composable () -> Unit = {
        StudioHeader(
            songTitle = activeSong.title,
            scoreTitle = listOf(readyScore.title, readyScore.artist).filter { it.isNotBlank() }.joinToString(" · "),
            trackName = trackLabel,
            onOpenTracks = { showTrackSheet = true },
            onImport = launchImport,
            onDelete = { showDeleteConfirm = true }
        )
    }
    val syncPanel: @Composable () -> Unit = {
        StudioSyncPanel(
            stacked = isLandscape,
            hasVs = hasStageAudio && activeVsTrack != null,
            gridOk = beatGrid != null,
            needsReview = beatPayload?.needsReview == true,
            syncPoints = syncPointCount,
            barOffset = readyMeta.barOffset,
            fineOffsetMs = readyMeta.fineOffsetMs,
            onBarOffset = { delta ->
                updateMeta { m ->
                    m.copy(barOffset = (m.barOffset + delta).coerceIn(
                        -StudioScoreMeta.BAR_OFFSET_LIMIT, StudioScoreMeta.BAR_OFFSET_LIMIT
                    ))
                }
            },
            onFineOffset = { delta ->
                updateMeta { m ->
                    m.copy(fineOffsetMs = (m.fineOffsetMs + delta).coerceIn(
                        -StudioScoreMeta.FINE_OFFSET_LIMIT_MS, StudioScoreMeta.FINE_OFFSET_LIMIT_MS
                    ))
                }
            },
            onResetOffsets = { updateMeta { it.copy(barOffset = 0, fineOffsetMs = 0) } }
        )
    }
    val transport: @Composable () -> Unit = {
        StudioTransport(
            vertical = isLandscape,
            audioMode = audioMode,
            onAudioMode = { mode ->
                if (mode.availableNow) audioMode = mode
                else onStatusMessage("${mode.label} chega na Etapa 7.2 (sintetizador .sf2 no motor Oboe).")
            },
            isPlaying = isVsPlaying,
            canPlay = hasStageAudio,
            posSec = vsPosSec,
            durSec = vsDurSec,
            onPlayPause = {
                if (hasStageAudio) onToggleVsPlay() else onStatusMessage("Vincule um VS a esta música no Setlist.")
            }
        )
    }

    if (isLandscape) {
        // Paisagem: a partitura ocupa toda a altura; título, faixa, transporte e sincronia ficam no painel
        Row(Modifier.fillMaxSize()) {
            scoreView(Modifier.weight(1f).fillMaxHeight())
            Column(
                modifier = Modifier
                    .width(236.dp)
                    .fillMaxHeight()
                    .background(CardDark)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioSidePanelHeader(
                    songTitle = activeSong.title,
                    trackName = trackLabel,
                    onOpenTracks = { showTrackSheet = true },
                    onImport = launchImport,
                    onDelete = { showDeleteConfirm = true }
                )
                transport()
                syncPanel()
                AlphaTabCredit()
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            header()
            scoreView(Modifier.weight(1f).fillMaxWidth())
            Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    syncPanel()
                    transport()
                    AlphaTabCredit()
                }
            }
        }
    }

    if (showTrackSheet) {
        StudioTrackSheet(
            score = readyScore,
            selectedIndex = readyMeta.displayedTrackIndex,
            onSelect = { idx ->
                updateMeta { it.copy(displayedTrackIndex = idx) }
                showTrackSheet = false
            },
            onDismiss = { showTrackSheet = false }
        )
    }
    if (showDeleteConfirm) {
        Dialog(onDismissRequest = { showDeleteConfirm = false }) {
            Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Remover partitura?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Apaga só o projeto do Estúdio desta música. O VS, o .beatmap e o Setlist não mudam.",
                        color = TextSecondary, fontSize = 13.sp
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar", color = TextSecondary) }
                        TextButton(onClick = {
                            showDeleteConfirm = false
                            scope.launch {
                                withContext(Dispatchers.IO) { ScoreStorage.deleteProject(context, songId) }
                                meta = null
                                score = null
                                onStatusMessage("Partitura removida do Estúdio.")
                            }
                        }) { Text("Remover", color = AccentRed, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

/**
 * Visor alphaTab embutido. Alimentado a cada quadro de tela pela posição REAL do motor (frame do VS na
 * linha do tempo original, descontada a latência de saída enquanto toca). O alphaTab converte essa posição em
 * compasso/batida pelos sync points.
 */
@Composable
private fun AlphaTabScoreView(
    modifier: Modifier,
    score: Score,
    trackIndex: Int,
    landscape: Boolean,
    vsDurSec: Float,
    isVsPlaying: Boolean,
    syncRevision: Int
) {
    var container by remember { mutableStateOf<TouchStampFrameLayout?>(null) }
    var atView by remember { mutableStateOf<AlphaTabView?>(null) }
    // Conta os "player pronto" do alphaTab: o espelho do Play é reaplicado quando a partitura termina de carregar
    var playerReadyCount by remember { mutableIntStateOf(0) }
    val bgColor = BgDark.toArgb()
    val cursorColor = AccentGreen

    val durationMs = remember(vsDurSec) { max(1.0, vsDurSec.toDouble() * 1000.0) }
    val handler = remember {
        object : IExternalMediaHandler {
            var durMs: Double = 1.0
            override val backingTrackDuration: Double get() = durMs
            override var playbackRate: Double = 1.0
            override var masterVolume: Double = 1.0
            override fun seekTo(time: Double) {
                // Só toques do músico movem o VS; seeks internos do alphaTab (fim, re-render) são ignorados
                val touchedAt = container?.lastTouchUptimeMs ?: 0L
                if (SystemClock.uptimeMillis() - touchedAt > TOUCH_SEEK_WINDOW_MS) return
                if (!time.isFinite()) return
                NativeAudioBridge.seekVs((max(0.0, time) / 1000.0).toFloat())
            }
            // O transporte é do motor Oboe (botão Play do Estúdio); o alphaTab só espelha o estado
            override fun play() {}
            override fun pause() {}
        }
    }
    handler.durMs = durationMs

    AndroidView(
        modifier = modifier.background(BgDark),
        factory = { ctx ->
            TouchStampFrameLayout(ctx).also { frame ->
                frame.setBackgroundColor(bgColor)
                val view = AlphaTabView(ctx, null)
                view.setBackgroundColor(bgColor)
                view.beatCursorFillColor = android.graphics.Color.argb(
                    220, (cursorColor.red * 255).toInt(), (cursorColor.green * 255).toInt(), (cursorColor.blue * 255).toInt()
                )
                view.barCursorFillColor = android.graphics.Color.argb(36, 46, 204, 113)
                view.selectionFillColor = android.graphics.Color.argb(40, 46, 204, 113)
                frame.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                view.api.playerReady.on { playerReadyCount++ }
                container = frame
                atView = view
            }
        }
    )

    // (Re)render quando a partitura, a faixa ou a orientação mudam
    LaunchedEffect(atView, score, trackIndex, landscape) {
        val view = atView ?: return@LaunchedEffect
        val track = trackOf(score, trackIndex) ?: return@LaunchedEffect
        runCatching {
            view.settings = buildAlphaTabSettings(landscape)
            view.tracks = listOf(track)
        }
    }

    // Sync points novos (deslocamento/grade) entram sem re-render
    LaunchedEffect(atView, syncRevision) {
        val view = atView ?: return@LaunchedEffect
        runCatching { view.api.updateSyncPoints() }
    }

    // Espelha Play/Pause do motor (cursor animado entre as batidas enquanto toca)
    LaunchedEffect(atView, isVsPlaying, score, trackIndex, playerReadyCount) {
        val view = atView ?: return@LaunchedEffect
        runCatching { if (isVsPlaying) view.api.play() else view.api.pause() }
    }

    // Relógio: a cada quadro de tela, posição real do VS -> alphaTab
    LaunchedEffect(atView) {
        val view = atView ?: return@LaunchedEffect
        var lastSentMs = Double.NaN
        var outLatencyMs = 0.0
        var lastLatencyQueryNs = 0L
        var prevFrameNs = 0L
        var frameIntervalMs = 16.7
        while (isActive) {
            val frameNs = withFrameNanos { it }
            if (prevFrameNs != 0L) {
                val dt = (frameNs - prevFrameNs) / 1_000_000.0
                // Média móvel do intervalo de quadro (120 Hz no S25 ≈ 8,3 ms); ignora pausas da tela
                if (dt in 4.0..34.0) frameIntervalMs += (dt - frameIntervalMs) * 0.1
            }
            prevFrameNs = frameNs
            val output = runCatching { view.api.player?.output as? IExternalMediaSynthOutput }.getOrNull()
                ?: continue
            if (output.handler !== handler) output.handler = handler
            if (frameNs - lastLatencyQueryNs > 500_000_000L) {
                lastLatencyQueryNs = frameNs
                val lat = NativeAudioBridge.getAudioClockInfo().outputLatencyMs.toDouble()
                outLatencyMs = if (lat.isFinite()) lat.coerceIn(0.0, 500.0) else 0.0
            }
            val rawMs = NativeAudioBridge.getVsPositionSec().toDouble() * 1000.0
            val playing = NativeAudioBridge.isVsPlaying()
            // O que o músico OUVE quando ESTE quadro chegar à tela: playhead renderizado, menos a latência até o
            // fone, mais ~2 quadros do pipeline de exibição (o quadro calculado agora aparece depois)
            val audibleMs = if (playing) max(0.0, rawMs - outLatencyMs + 2.0 * frameIntervalMs) else rawMs
            if (lastSentMs.isNaN() || abs(audibleMs - lastSentMs) >= 0.5) {
                runCatching { output.updatePosition(audibleMs) }
                lastSentMs = audibleMs
            }
        }
    }
}

@Composable
private fun StudioHeader(
    songTitle: String,
    scoreTitle: String,
    trackName: String,
    onOpenTracks: () -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(songTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (scoreTitle.isNotBlank()) {
                    Text(scoreTitle, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(stageShape(10.dp))
                    .background(AccentCyan.copy(alpha = 0.14f))
                    .clickable(onClick = onOpenTracks)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.LibraryMusic, contentDescription = "Faixas", tint = AccentCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(trackName, color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp))
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Default.FolderOpen, contentDescription = "Importar outra partitura", tint = TextSecondary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onImport).padding(8.dp).size(20.dp)
            )
            Icon(
                Icons.Default.Delete, contentDescription = "Remover partitura", tint = TextSecondary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(8.dp).size(20.dp)
            )
        }
    }
}

@Composable
private fun StudioSidePanelHeader(
    songTitle: String,
    trackName: String,
    onOpenTracks: () -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(songTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(stageShape(10.dp))
                    .background(AccentCyan.copy(alpha = 0.14f))
                    .clickable(onClick = onOpenTracks)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.LibraryMusic, contentDescription = "Faixas", tint = AccentCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(trackName, color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                Icons.Default.FolderOpen, contentDescription = "Importar outra partitura", tint = TextSecondary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onImport).padding(6.dp).size(20.dp)
            )
            Icon(
                Icons.Default.Delete, contentDescription = "Remover partitura", tint = TextSecondary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(6.dp).size(20.dp)
            )
        }
    }
}

@Composable
private fun StudioSyncPanel(
    stacked: Boolean,
    hasVs: Boolean,
    gridOk: Boolean,
    needsReview: Boolean,
    syncPoints: Int,
    barOffset: Int,
    fineOffsetMs: Int,
    onBarOffset: (Int) -> Unit,
    onFineOffset: (Int) -> Unit,
    onResetOffsets: () -> Unit
) {
    val (statusText, statusColor) = when {
        !hasVs -> "Sem VS vinculado: o cursor fica parado" to AccentAmber
        !gridOk -> "Sem .beatmap confiável: cursor pelo andamento do arquivo" to AccentAmber
        needsReview -> "Sincronia pelo .beatmap ($syncPoints compassos) — revise o Tempo 1 no Palco" to AccentAmber
        else -> "Sincronia pelo .beatmap: $syncPoints compassos" to AccentGreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(6.dp))
            Text(statusText, color = TextSecondary, fontSize = 11.sp, maxLines = 2)
        }
        val barValue = if (barOffset > 0) "+$barOffset" else "$barOffset"
        val reset: @Composable () -> Unit = {
            if (barOffset != 0 || fineOffsetMs != 0) {
                Text("Zerar", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(stageShape(8.dp)).clickable(onClick = onResetOffsets)
                        .padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
        if (stacked) {
            StepperChip(label = "Compasso", value = barValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onBarOffset(-1) }, onPlus = { onBarOffset(+1) })
            StepperChip(label = "Ajuste", value = "${fineOffsetMs} ms", modifier = Modifier.fillMaxWidth(),
                onMinus = { onFineOffset(-10) }, onPlus = { onFineOffset(+10) })
            reset()
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StepperChip(label = "Compasso", value = barValue,
                    onMinus = { onBarOffset(-1) }, onPlus = { onBarOffset(+1) })
                StepperChip(label = "Ajuste", value = "${fineOffsetMs} ms",
                    onMinus = { onFineOffset(-10) }, onPlus = { onFineOffset(+10) })
                reset()
            }
        }
    }
}

@Composable
private fun StepperChip(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(stageShape(8.dp))
            .border(1.dp, BorderSubtle, stageShape(8.dp))
            .padding(horizontal = 2.dp)
    ) {
        Text("−", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onMinus).padding(horizontal = 8.dp, vertical = 2.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = TextSecondary, fontSize = 9.sp, maxLines = 1, softWrap = false)
            Text(value, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
        Text("+", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onPlus).padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
private fun StudioTransport(
    vertical: Boolean,
    audioMode: StudioAudioMode,
    onAudioMode: (StudioAudioMode) -> Unit,
    isPlaying: Boolean,
    canPlay: Boolean,
    posSec: Float,
    durSec: Float,
    onPlayPause: () -> Unit
) {
    val modeSwitch: @Composable () -> Unit = {
        Row(
            modifier = Modifier.clip(stageShape(12.dp)).background(BgDark).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            StudioAudioMode.entries.forEach { mode ->
                val selected = mode == audioMode
                Text(
                    text = mode.label,
                    color = when {
                        selected -> Color.Black
                        mode.availableNow -> TextPrimary
                        else -> TextSecondary.copy(alpha = 0.55f)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(stageShape(10.dp))
                        .background(if (selected) AccentCyan else Color.Transparent)
                        .clickable { onAudioMode(mode) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
    val playButton: @Composable () -> Unit = {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (canPlay) AccentCyan else AccentCyan.copy(alpha = 0.3f))
                .clickable(onClick = onPlayPause)
        ) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pausar VS" else "Tocar VS",
                tint = Color.Black,
                modifier = Modifier.size(30.dp)
            )
        }
    }
    val clock: @Composable () -> Unit = {
        Text(
            "${formatClock(posSec)} / ${formatClock(durSec)}",
            color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium
        )
    }
    if (vertical) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()) {
            playButton()
            clock()
            modeSwitch()
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            playButton()
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { clock() }
            modeSwitch()
        }
    }
}

@Composable
private fun AlphaTabCredit() {
    Text(
        "Partitura renderizada com alphaTab (alphaTab.net · MPL-2.0)",
        color = TextSecondary.copy(alpha = 0.7f), fontSize = 9.sp
    )
}

@Composable
private fun StudioTrackSheet(
    score: Score,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val tracks = remember(score) { score.tracks.toList() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(14.dp)) {
                Text("Faixas", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(4.dp))
                Text("Solo/Mute por faixa chegam com o sintetizador (Etapa 7.2).", color = TextSecondary, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tracks.forEachIndexed { idx, track ->
                        val selected = idx == selectedIndex
                        val percussion = runCatching { track.staves.length > 0.0 && track.staves[0].isPercussion }
                            .getOrDefault(false)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(stageShape(12.dp))
                                .background(if (selected) AccentCyan.copy(alpha = 0.9f) else BgDark)
                                .clickable { onSelect(idx) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(34.dp).clip(CircleShape)
                                    .background(if (selected) Color.Black.copy(alpha = 0.15f) else CardDark)
                            ) {
                                Text(if (percussion) "🥁" else "🎸", fontSize = 16.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    track.name.ifBlank { "Faixa ${idx + 1}" },
                                    color = if (selected) Color.Black else TextPrimary,
                                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (track.shortName.isNotBlank() && track.shortName != track.name) {
                                    Text(track.shortName, color = if (selected) Color.Black.copy(alpha = 0.7f) else TextSecondary,
                                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Fechar", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun StudioEmptyState(title: String, message: String, actionLabel: String, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(40.dp))
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(message, color = TextSecondary, fontSize = 13.sp)
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                    shape = stageShape(10.dp)
                ) { Text(actionLabel, fontWeight = FontWeight.Bold) }
                AlphaTabCredit()
            }
        }
    }
}
