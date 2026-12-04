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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import kotlin.math.roundToInt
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
 * 7ª aba — Estúdio (7.1 visor + sincronia; 7.2 synth, SYNTH|VS|MISTO, mixer, velocidade, loop A–B).
 *
 * Fonte única: a música ativa do Setlist e o VS/.beatmap já vinculados a ela. O cursor verde segue o
 * playhead real do motor Oboe (descontada a latência de saída), convertido em compasso pelos sync points
 * gerados do `.beatmap` v5. O synth toca os eventos MIDI da partitura agendados no MESMO playhead.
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
    onStatusMessage: (String) -> Unit,
    onLeaveStudio: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val songId = activeSong?.id

    // Ao sair da aba (ou trocar de tela) o motor volta exatamente ao estado do Palco
    val leaveStudio by rememberUpdatedState(onLeaveStudio)
    DisposableEffect(Unit) {
        onDispose { leaveStudio() }
    }
    var synthReady by remember { mutableStateOf(false) }
    var soundFontName by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        synthReady = withContext(Dispatchers.IO) { StudioNativeBridge.ensureReady(context) }
        soundFontName = StudioNativeBridge.soundFontName
    }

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
    var syncPointCount by remember(songId) { mutableIntStateOf(0) }
    var syncRevision by remember(songId) { mutableIntStateOf(0) }
    var built by remember(songId) { mutableStateOf<StudioMidi.Built?>(null) }
    var speed by remember { mutableStateOf(StudioSpeed.S100) }
    var loopOn by remember(songId) { mutableStateOf(false) }
    var loopA by remember(songId) { mutableIntStateOf(0) }
    var loopB by remember(songId) { mutableIntStateOf(3) }
    var silentActive by remember(songId) { mutableStateOf(false) }
    var visualOffsetMs by remember { mutableIntStateOf(StudioPrefs.visualOffsetMs(context)) }
    var synthVolume by remember { mutableFloatStateOf(StudioPrefs.synthVolume(context)) }
    var syncExpanded by remember { mutableStateOf(false) }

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

    // Sync points gerados do .beatmap — refeitos quando a grade ou o deslocamento mudam. Em seguida o MIDI
    // da partitura é regenerado no tempo do VS (mesmos sync points do cursor) e entregue ao synth nativo.
    LaunchedEffect(readyScore, beatGrid, readyMeta.barOffset, readyMeta.fineOffsetMs, synthReady) {
        val fallbackMs = (beatPayload?.downbeatSec ?: 0f) * 1000.0
        syncPointCount = ScoreSync.applySyncPoints(
            readyScore, beatGrid, readyMeta.barOffset, readyMeta.fineOffsetMs, fallbackMs
        )
        syncRevision++
        val result = withContext(Dispatchers.Default) { runCatching { StudioMidi.build(readyScore) } }
        result.onSuccess { b ->
            built = b
            if (synthReady) StudioNativeBridge.setEvents(b.events)
        }.onFailure {
            built = null
            onStatusMessage("Não foi possível gerar o MIDI desta partitura: ${it.message ?: "erro"}")
        }
    }

    // Chave SYNTH|VS|MISTO + mixer (Solo/Mute por canal) + "VS silencioso" quando a música não tem VS
    val audioMode = readyMeta.audioMode
    LaunchedEffect(audioMode, synthReady, hasStageAudio, built, readyMeta.mutedTracks, readyMeta.soloTracks, synthVolume) {
        if (!synthReady) return@LaunchedEffect
        StudioNativeBridge.setChannelGains(studioChannelGains(readyScore, readyMeta))
        StudioNativeBridge.setSynthVolume(synthVolume)
        StudioNativeBridge.setSynthEnabled(audioMode.usesSynth)
        StudioNativeBridge.setVsGain(if (audioMode.usesVs) 1f else 0f)
        val endSec = ((built?.endMs ?: 0.0) / 1000.0 + 2.0).toFloat()
        silentActive = if (!hasStageAudio && audioMode.usesSynth && built != null) {
            StudioNativeBridge.setSilentTransport(endSec)
        } else {
            if (!hasStageAudio) StudioNativeBridge.setSilentTransport(0f)
            false
        }
    }

    // Velocidade de estudo sem alterar o tom (Signalsmith Stretch; bypass em 100%)
    LaunchedEffect(speed, synthReady) {
        StudioNativeBridge.setPreservePitch(true)
        if (NativeAudioBridge.isLoaded) NativeAudioBridge.setVsPlaybackRate(speed.rate)
    }

    // Loop A–B por compassos (índices na ordem tocada, com repetições) convertido em segundos do VS
    val bars = built?.bars.orEmpty()
    val currentBarIdx = remember(bars, vsPosSec) {
        val posMs = vsPosSec * 1000.0
        var idx = 0
        for (i in bars.indices) if (bars[i].startMs <= posMs + 1.0) idx = i
        idx
    }
    LaunchedEffect(loopOn, loopA, loopB, bars) {
        if (!NativeAudioBridge.isLoaded) return@LaunchedEffect
        if (loopOn && bars.isNotEmpty()) {
            val a = loopA.coerceIn(0, bars.lastIndex)
            val b = loopB.coerceIn(a, bars.lastIndex)
            NativeAudioBridge.setVsLoop(true, (bars[a].startMs / 1000.0).toFloat(), (bars[b].endMs / 1000.0).toFloat())
        } else {
            NativeAudioBridge.setVsLoop(false, 0f, 0f)
        }
    }

    val scoreView: @Composable (Modifier) -> Unit = { modifier ->
        AlphaTabScoreView(
            modifier = modifier,
            score = readyScore,
            trackIndex = readyMeta.displayedTrackIndex,
            landscape = isLandscape,
            vsDurSec = vsDurSec,
            isVsPlaying = isVsPlaying,
            syncRevision = syncRevision,
            playbackSpeed = speed.rate.toDouble(),
            visualOffsetMs = visualOffsetMs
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
            onResetOffsets = { updateMeta { it.copy(barOffset = 0, fineOffsetMs = 0) } },
            visualOffsetMs = visualOffsetMs,
            onVisualOffset = { delta ->
                val next = (visualOffsetMs + delta).coerceIn(-StudioPrefs.VISUAL_OFFSET_LIMIT_MS, StudioPrefs.VISUAL_OFFSET_LIMIT_MS)
                visualOffsetMs = next
                StudioPrefs.setVisualOffsetMs(context, next)
            },
            expanded = syncExpanded || isLandscape,
            onToggleExpanded = { syncExpanded = !syncExpanded }
        )
    }
    val canPlay = hasStageAudio || silentActive
    val practice: @Composable () -> Unit = {
        StudioPracticeBar(
            stacked = isLandscape,
            speed = speed,
            onSpeed = { speed = it },
            loopOn = loopOn,
            hasBars = bars.isNotEmpty(),
            loopStartNumber = bars.getOrNull(loopA.coerceIn(0, maxOf(0, bars.lastIndex)))?.number ?: 1,
            loopEndNumber = bars.getOrNull(loopB.coerceIn(0, maxOf(0, bars.lastIndex)))?.number ?: 1,
            onToggleLoop = {
                if (!loopOn) {
                    loopA = currentBarIdx
                    loopB = (currentBarIdx + 3).coerceAtMost(maxOf(0, bars.lastIndex))
                }
                loopOn = !loopOn
            },
            onLoopStart = { delta -> loopA = (loopA + delta).coerceIn(0, loopB) },
            onLoopEnd = { delta -> loopB = (loopB + delta).coerceIn(loopA, maxOf(loopA, bars.lastIndex)) }
        )
    }
    val transport: @Composable () -> Unit = {
        StudioTransport(
            vertical = isLandscape,
            audioMode = audioMode,
            onAudioMode = { mode ->
                when {
                    mode.usesSynth && !synthReady -> onStatusMessage("Sintetizador indisponível neste aparelho.")
                    !mode.usesSynth && !hasStageAudio ->
                        onStatusMessage("Esta música não tem VS vinculado: use SYNTH ou vincule um VS no Setlist.")
                    else -> updateMeta { it.copy(audioMode = mode) }
                }
            },
            isPlaying = isVsPlaying,
            canPlay = canPlay,
            posSec = vsPosSec,
            durSec = vsDurSec,
            onPlayPause = {
                when {
                    hasStageAudio -> onToggleVsPlay()
                    silentActive -> NativeAudioBridge.setVsPlaying(!isVsPlaying)
                    else -> onStatusMessage("Sem VS vinculado: escolha SYNTH para tocar só a partitura.")
                }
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
                practice()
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
                    transport()
                    practice()
                    syncPanel()
                    AlphaTabCredit()
                }
            }
        }
    }

    val soundFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { StudioNativeBridge.importSoundFont(context, uri) }
            result.onSuccess {
                soundFontName = it
                onStatusMessage("SoundFont carregada no sintetizador.")
            }.onFailure { onStatusMessage(it.message ?: "Falha ao carregar a SoundFont") }
        }
    }
    if (showTrackSheet) {
        StudioMixerSheet(
            score = readyScore,
            meta = readyMeta,
            synthVolume = synthVolume,
            soundFontName = soundFontName,
            onSelectDisplayed = { idx ->
                updateMeta { it.copy(displayedTrackIndex = idx) }
                showTrackSheet = false
            },
            onToggleSolo = { idx ->
                updateMeta { m -> m.copy(soloTracks = if (idx in m.soloTracks) m.soloTracks - idx else m.soloTracks + idx) }
            },
            onToggleMute = { idx ->
                updateMeta { m -> m.copy(mutedTracks = if (idx in m.mutedTracks) m.mutedTracks - idx else m.mutedTracks + idx) }
            },
            onSynthVolume = { v ->
                synthVolume = v
                StudioPrefs.setSynthVolume(context, v)
            },
            onImportSoundFont = { soundFontLauncher.launch(arrayOf("*/*")) },
            onDefaultSoundFont = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { StudioNativeBridge.loadDefaultSoundFont(context) }
                    soundFontName = StudioNativeBridge.soundFontName
                    onStatusMessage(if (ok) "SoundFont padrão (SONiVOX) carregada." else "Falha ao carregar a SoundFont padrão.")
                }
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
    syncRevision: Int,
    playbackSpeed: Double,
    visualOffsetMs: Int
) {
    val currentVisualOffset by rememberUpdatedState(visualOffsetMs)
    val currentSpeed by rememberUpdatedState(playbackSpeed)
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

    // Velocidade de estudo: o alphaTab recebe o tempo do VS (mídia) e só usa a velocidade para animar o cursor
    LaunchedEffect(atView, playbackSpeed, playerReadyCount) {
        val view = atView ?: return@LaunchedEffect
        runCatching { view.api.playbackSpeed = playbackSpeed }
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
            // e menos o atraso visual calibrado para este aparelho (positivo = cursor mais tarde). Tudo isso é
            // tempo real; na linha do tempo do VS vale × velocidade de estudo.
            val audibleMs = if (playing) {
                val realMs = outLatencyMs - 2.0 * frameIntervalMs + currentVisualOffset
                max(0.0, rawMs - realMs * currentSpeed.coerceIn(0.25, 2.0))
            } else {
                rawMs
            }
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
    onResetOffsets: () -> Unit,
    visualOffsetMs: Int,
    onVisualOffset: (Int) -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit
) {
    val (statusText, statusColor) = when {
        !hasVs -> "Sem VS vinculado: o cursor fica parado" to AccentAmber
        !gridOk -> "Sem .beatmap confiável: cursor pelo andamento do arquivo" to AccentAmber
        needsReview -> "Sincronia pelo .beatmap ($syncPoints compassos) — revise o Tempo 1 no Palco" to AccentAmber
        else -> "Sincronia pelo .beatmap: $syncPoints compassos" to AccentGreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(stageShape(8.dp)).clickable(onClick = onToggleExpanded)
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(6.dp))
            Text(statusText, color = TextSecondary, fontSize = 11.sp, maxLines = 2, modifier = Modifier.weight(1f))
            if (!stacked) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Recolher ajustes de sincronia" else "Mostrar ajustes de sincronia",
                    tint = TextSecondary, modifier = Modifier.size(18.dp)
                )
            }
        }
        if (!expanded) return@Column
        val barValue = if (barOffset > 0) "+$barOffset" else "$barOffset"
        val reset: @Composable () -> Unit = {
            if (barOffset != 0 || fineOffsetMs != 0) {
                Text("Zerar", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(stageShape(8.dp)).clickable(onClick = onResetOffsets)
                        .padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
        val visualValue = if (visualOffsetMs > 0) "+$visualOffsetMs ms" else "$visualOffsetMs ms"
        if (stacked) {
            StepperChip(label = "Compasso", value = barValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onBarOffset(-1) }, onPlus = { onBarOffset(+1) })
            StepperChip(label = "Ajuste da música", value = "${fineOffsetMs} ms", modifier = Modifier.fillMaxWidth(),
                onMinus = { onFineOffset(-10) }, onPlus = { onFineOffset(+10) })
            StepperChip(label = "Tela do aparelho (todas)", value = visualValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onVisualOffset(-5) }, onPlus = { onVisualOffset(+5) })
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
                StepperChip(label = "Tela", value = visualValue,
                    onMinus = { onVisualOffset(-5) }, onPlus = { onVisualOffset(+5) })
            }
            reset()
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
                    color = if (selected) Color.Black else TextPrimary,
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

/** Ganho por canal MIDI a partir do Solo/Mute das faixas (canal sem faixa fica em 1). */
private fun studioChannelGains(score: Score, meta: StudioScoreMeta): FloatArray {
    val gains = FloatArray(16) { 1f }
    val used = BooleanArray(16)
    val audible = BooleanArray(16)
    score.tracks.forEachIndexed { idx, track ->
        val info = track.playbackInfo
        for (chD in listOf(info.primaryChannel, info.secondaryChannel)) {
            val ch = chD.toInt()
            if (ch !in 0..15) continue
            used[ch] = true
            if (meta.isTrackAudible(idx)) audible[ch] = true
        }
    }
    for (ch in 0 until 16) if (used[ch]) gains[ch] = if (audible[ch]) 1f else 0f
    return gains
}

private data class InstrumentLabel(val icon: String, val name: String)

private fun instrumentOf(track: Track): InstrumentLabel {
    val percussion = runCatching { track.staves.length > 0.0 && track.staves[0].isPercussion }.getOrDefault(false)
    if (percussion) return InstrumentLabel("🥁", "Bateria")
    return when (track.playbackInfo.program.toInt()) {
        in 0..7 -> InstrumentLabel("🎹", "Piano")
        in 8..23 -> InstrumentLabel("🎹", "Teclas")
        in 24..31 -> InstrumentLabel("🎸", "Guitarra")
        in 32..39 -> InstrumentLabel("🎸", "Baixo")
        in 40..51 -> InstrumentLabel("🎻", "Cordas")
        in 52..55 -> InstrumentLabel("🎤", "Voz")
        in 56..63 -> InstrumentLabel("🎺", "Metais")
        in 64..79 -> InstrumentLabel("🎷", "Sopros")
        else -> InstrumentLabel("🎵", "Instrumento")
    }
}

@Composable
private fun StudioPracticeBar(
    stacked: Boolean,
    speed: StudioSpeed,
    onSpeed: (StudioSpeed) -> Unit,
    loopOn: Boolean,
    hasBars: Boolean,
    loopStartNumber: Int,
    loopEndNumber: Int,
    onToggleLoop: () -> Unit,
    onLoopStart: (Int) -> Unit,
    onLoopEnd: (Int) -> Unit
) {
    val speedRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.clip(stageShape(12.dp)).background(BgDark).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            StudioSpeed.entries.forEach { s ->
                val selected = s == speed
                Text(
                    s.label,
                    color = if (selected) Color.Black else TextPrimary,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier
                        .clip(stageShape(10.dp))
                        .background(if (selected) AccentGreen else Color.Transparent)
                        .clickable { onSpeed(s) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
    val loopToggle: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(stageShape(10.dp))
                .background(if (loopOn) AccentAmber else BgDark)
                .clickable(enabled = hasBars, onClick = onToggleLoop)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Default.Repeat, contentDescription = "Loop A–B", tint = if (loopOn) Color.Black else TextPrimary,
                modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (loopOn) "Loop" else "Loop A–B", color = if (loopOn) Color.Black else TextPrimary,
                fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
    val loopRange: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            StepperChip(label = "Início", value = "c.$loopStartNumber", onMinus = { onLoopStart(-1) }, onPlus = { onLoopStart(+1) })
            StepperChip(label = "Fim", value = "c.$loopEndNumber", onMinus = { onLoopEnd(-1) }, onPlus = { onLoopEnd(+1) })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (stacked) {
            speedRow()
            loopToggle()
            if (loopOn) loopRange()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                speedRow()
                Spacer(Modifier.weight(1f))
                loopToggle()
            }
            if (loopOn) loopRange()
        }
    }
}

@Composable
private fun StudioMixerSheet(
    score: Score,
    meta: StudioScoreMeta,
    synthVolume: Float,
    soundFontName: String,
    onSelectDisplayed: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onToggleMute: (Int) -> Unit,
    onSynthVolume: (Float) -> Unit,
    onImportSoundFont: () -> Unit,
    onDefaultSoundFont: () -> Unit,
    onDismiss: () -> Unit
) {
    val tracks = remember(score) { score.tracks.toList() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(14.dp)) {
                Text("Mixer", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Synth", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                    Slider(
                        value = synthVolume,
                        onValueChange = onSynthVolume,
                        valueRange = 0f..1.5f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                    )
                    Text("${(synthVolume * 100).roundToInt()}", color = TextPrimary, fontSize = 12.sp,
                        modifier = Modifier.width(34.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "SoundFont: ${soundFontName.ifBlank { "carregando…" }}",
                        color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onImportSoundFont) { Text(".sf2", color = AccentCyan, fontSize = 12.sp) }
                    TextButton(onClick = onDefaultSoundFont) { Text("Padrão", color = TextSecondary, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tracks.forEachIndexed { idx, track ->
                        val displayed = idx == meta.displayedTrackIndex
                        val audible = meta.isTrackAudible(idx)
                        val solo = idx in meta.soloTracks
                        val muted = idx in meta.mutedTracks
                        val instrument = instrumentOf(track)
                        val fg = if (displayed) Color.Black else TextPrimary
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(stageShape(12.dp))
                                .background(if (displayed) AccentCyan.copy(alpha = 0.9f) else BgDark)
                                .clickable { onSelectDisplayed(idx) }
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape)
                                .background(if (audible) AccentGreen else TextSecondary.copy(alpha = 0.3f)))
                            Spacer(Modifier.width(8.dp))
                            Text(instrument.icon, fontSize = 18.sp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.name.ifBlank { "Faixa ${idx + 1}" }, color = fg, fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(instrument.name, track.shortName.takeIf { it.isNotBlank() && it != track.name })
                                        .filterNotNull().joinToString(" · "),
                                    color = if (displayed) Color.Black.copy(alpha = 0.7f) else TextSecondary,
                                    fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            MixerToggle(
                                active = solo,
                                activeColor = AccentAmber,
                                onClick = { onToggleSolo(idx) }
                            ) { tint ->
                                Icon(Icons.Default.Headphones, contentDescription = "Solo", tint = tint, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            MixerToggle(
                                active = muted,
                                activeColor = AccentRed,
                                onClick = { onToggleMute(idx) }
                            ) { tint ->
                                Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "Mute", tint = tint,
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Toque na faixa para exibi-la. Solo tem prioridade sobre Mute.", color = TextSecondary, fontSize = 10.sp)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Fechar", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun MixerToggle(
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(stageShape(10.dp))
            .background(if (active) activeColor else CardDark)
            .clickable(onClick = onClick)
    ) {
        content(if (active) Color.Black else TextPrimary)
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
