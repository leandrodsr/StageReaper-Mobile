package com.stagereaper.console

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import alphaTab.StaveProfile
import alphaTab.AlphaTabView
import alphaTab.LayoutMode
import alphaTab.NotationElement
import alphaTab.PlayerMode
import alphaTab.ScrollMode
import alphaTab.Settings
import alphaTab.model.Beat
import alphaTab.model.Score
import alphaTab.model.Track
import alphaTab.synth.IExternalMediaHandler
import alphaTab.synth.IExternalMediaSynthOutput
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
private const val UNDO_LIMIT = 40

/**
 * Container que carimba o instante do último toque e guarda a "foto" da partitura durante um redesenho.
 * O alphaTab só pode mover o VS (seek) logo depois de um toque do músico; seeks internos nunca mexem no áudio.
 */
private class TouchStampFrameLayout(context: Context) : FrameLayout(context) {
    @Volatile
    var lastTouchUptimeMs: Long = 0L
    val freezeView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        isClickable = false
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        lastTouchUptimeMs = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }

    /** Congela a imagem atual por cima da partitura até o novo desenho ficar pronto (sem tela preta). */
    fun freeze(source: View) {
        if (source.width <= 0 || source.height <= 0) return
        runCatching {
            val bmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            source.draw(Canvas(bmp))
            (freezeView.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.recycle()
            freezeView.setImageBitmap(bmp)
            freezeView.visibility = View.VISIBLE
            freezeView.bringToFront()
            // Segurança: nunca deixa a foto presa se o alphaTab não avisar o fim do desenho
            removeCallbacks(unfreezeRunnable)
            postDelayed(unfreezeRunnable, 4000L)
        }
    }

    val unfreezeRunnable = Runnable { unfreeze() }

    fun unfreeze() {
        removeCallbacks(unfreezeRunnable)
        if (freezeView.visibility != View.GONE) {
            freezeView.visibility = View.GONE
            freezeView.setImageDrawable(null)
        }
    }
}

private fun buildAlphaTabSettings(landscape: Boolean, staveMode: StudioViewMode, scale: Double): Settings = Settings().apply {
    StudioAlphaTabCompat.ensure()
    core.engine = "skia"
    // O título/artista já estão no cabeçalho do Estúdio: o cabeçalho interno do alphaTab só roubava área da TAB
    for (element in listOf(
        NotationElement.ScoreTitle, NotationElement.ScoreSubTitle, NotationElement.ScoreArtist,
        NotationElement.ScoreAlbum, NotationElement.ScoreWords, NotationElement.ScoreMusic,
        NotationElement.ScoreWordsAndMusic, NotationElement.ScoreCopyright
    )) notation.elements.set(element, false)
    display.layoutMode = if (landscape) LayoutMode.Horizontal else LayoutMode.Page
    // v7.3: deitado, a escala sai da altura livre do visor para partitura E TAB caberem inteiras (antes 0,95 fixo
    // cortava a TAB no rodapé do S25); em pé segue 0,9
    display.scale = scale
    // v7.3: Partitura + TAB (padrão), só partitura ou só TAB
    display.staveProfile = when (staveMode) {
        StudioViewMode.SCORE -> StaveProfile.Score
        StudioViewMode.TAB -> StaveProfile.Tab
        else -> StaveProfile.Default
    }
    // Folga no fim: o painel de transporte/sincronia nunca cobre a última linha da TAB
    display.lastSystemPaddingBottom = 180.0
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

internal fun formatClock(sec: Float): String {
    val s = sec.coerceAtLeast(0f).toInt()
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

private fun trackOf(score: Score?, index: Int): Track? {
    val s = score ?: return null
    val count = s.tracks.length.toInt()
    if (count <= 0) return null
    return s.tracks[index.coerceIn(0, count - 1)]
}

/** Lê o estado da batida selecionada para o painel de edição. */
private fun beatInfoOf(score: Score, ref: StudioEditor.BeatRef): StudioBeatInfo? {
    val beat = StudioEditor.beatAt(score, ref) ?: return null
    val strings = StudioEditor.stringCount(score, ref.track)
    val frets = IntArray(maxOf(strings, 0)) { -1 }
    for (n in beat.notes) {
        val s = n.string.toInt()
        if (s in 1..strings) frets[s - 1] = n.fret.toInt()
    }
    val chordName = runCatching {
        val id = beat.chordId
        if (id == null) "" else beat.voice.bar.staff.chords?.get(id)?.name.orEmpty()
    }.getOrDefault("")
    return StudioBeatInfo(
        barNumber = ref.bar + 1,
        beatNumber = ref.beat + 1,
        durationValue = StudioEditor.durationValue(beat),
        dotted = beat.dots > 0.0,
        triplet = beat.tupletNumerator == 3.0,
        isRest = beat.notes.length <= 0.0,
        fretsByString = frets,
        drumKeys = StudioEditor.drumKeysAt(score, ref),
        chord = chordName,
        lyric = beat.lyrics?.let { if (it.length > 0.0) it[0] else "" }.orEmpty(),
        barCheck = StudioEditor.checkBar(score, ref)
    )
}

/**
 * 7ª aba — Estúdio.
 * 7.1 visor + sincronia; 7.2 synth, SYNTH|VS|MISTO, mixer, velocidade, loop A–B;
 * 7.3 edição por toque, letras sob as notas, cifras, importação/exportação e navegador com busca automática.
 *
 * Fonte única: a música ativa do Setlist e o VS/.beatmap já vinculados a ela. O cursor verde segue o
 * playhead real do motor Oboe; o synth toca os eventos MIDI da partitura agendados no MESMO playhead.
 */
@Composable
fun StudioTab(
    activeSong: SetlistSong?,
    activeVsTrack: VsTrackItem?,
    hasStageAudio: Boolean,
    isVsPlaying: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    onToggleVsPlay: () -> Unit,
    onGoToSetlist: () -> Unit,
    onStatusMessage: (String) -> Unit,
    onLeaveStudio: () -> Unit,
    /** v7.1 (Frente 6a): grava o .beatmap recalibrado pelos stems (edição manual conferida pelo motor). */
    onApplyStemBeatMap: (((Long) -> String?) -> String)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val songId = activeSong?.id
    // v7.2.3: decisões de layout pela classe da janela (LocalStageWindow), não por isLandscape
    val stageWindow = LocalStageWindow.current
    val studioLayout = StageLayout.studio(stageWindow)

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
    var scoreBytes by remember(songId) { mutableStateOf<ByteArray?>(null) }
    var cifra by remember(songId) { mutableStateOf<List<String>?>(null) }
    // v6.4: linha do tempo da cifra transcrita (modo Cifra Club: acorde atual + rolagem pelo playhead)
    var cifraSync by remember(songId) { mutableStateOf<CifraSync?>(null) }
    var showCifra by remember(songId) { mutableStateOf(false) }
    var loading by remember(songId) { mutableStateOf(true) }
    var loadError by remember(songId) { mutableStateOf<String?>(null) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showStems by remember { mutableStateOf(false) }
    var showBrowser by remember { mutableStateOf(false) }
    var showTranscribe by remember { mutableStateOf(false) }
    val txState = remember(songId) { StudioTranscribeState() }
    var syncPointCount by remember(songId) { mutableIntStateOf(0) }
    var syncRevision by remember(songId) { mutableIntStateOf(0) }
    var built by remember(songId) { mutableStateOf<StudioMidi.Built?>(null) }
    var speed by remember { mutableStateOf(StudioSpeed.S100) }
    // v7.2.2: ferramentas de estudo (só no Estúdio)
    var countInOn by remember { mutableStateOf(false) }
    var countInLeft by remember { mutableIntStateOf(0) }
    var pitchSemis by remember(songId) { mutableIntStateOf(0) }
    var trainerOn by remember(songId) { mutableStateOf(false) }
    var trainerStart by remember { mutableIntStateOf(70) }
    var trainerCeil by remember { mutableIntStateOf(100) }
    var trainer by remember(songId) { mutableStateOf(StudyTools.SpeedTrainer(70, 100)) }
    var trainerPct by remember(songId) { mutableIntStateOf(70) }
    var quickTabOn by remember(songId) { mutableStateOf(false) }   // v7.3 (revisão): não vaza para a próxima música
    var quickTabRef by remember(songId) { mutableStateOf<StudioEditor.BeatRef?>(null) }
    var loopState by remember(songId) { mutableStateOf(StudioLoopState.OFF) }
    var loopA by remember(songId) { mutableIntStateOf(0) }
    var loopB by remember(songId) { mutableIntStateOf(3) }
    var silentActive by remember(songId) { mutableStateOf(false) }
    var visualOffsetMs by remember { mutableIntStateOf(StudioPrefs.visualOffsetMs(context)) }
    var synthVolume by remember { mutableFloatStateOf(StudioPrefs.synthVolume(context)) }
    // v7.3: uma gaveta de categoria aberta por vez; modo do visor (Partitura + TAB / só partitura / só TAB)
    var openCategory by remember(songId) { mutableStateOf<StudioCategory?>(null) }
    // v7.3: Banco de SoundFonts (abre pelo botão Timbres da Central)
    var showSoundFontBank by remember { mutableStateOf(false) }
    var staveMode by remember { mutableStateOf(StudioViewMode.BOTH) }
    // Edição (7.3)
    var editing by remember(songId) { mutableStateOf(false) }
    var selection by remember(songId) { mutableStateOf<StudioEditor.BeatRef?>(null) }
    var editBusy by remember(songId) { mutableStateOf(false) }
    val undoStack = remember(songId) { mutableStateListOf<ByteArray>() }
    val redoStack = remember(songId) { mutableStateListOf<ByteArray>() }

    LaunchedEffect(songId) {
        loading = true
        loadError = null
        val loadedMeta = withContext(Dispatchers.IO) { ScoreStorage.loadMeta(context, songId) }
        cifra = withContext(Dispatchers.IO) { ScoreStorage.loadCifra(context, songId) }
        cifraSync = withContext(Dispatchers.IO) { ScoreStorage.loadCifraSync(context, songId) }
        meta = loadedMeta
        if (loadedMeta != null) {
            val bytes = withContext(Dispatchers.IO) { ScoreStorage.readSource(context, loadedMeta) }
            scoreBytes = bytes
            score = if (bytes != null) {
                withContext(Dispatchers.Default) { runCatching { ScoreStorage.parseScore(bytes) } }
                    .onFailure { loadError = "Não foi possível abrir a partitura salva: ${it.message ?: "erro"}" }
                    .getOrNull()
            } else null
        } else {
            score = null
            scoreBytes = null
        }
        showCifra = score == null && cifra != null
        loading = false
    }

    // v6.4: letra da música do Setlist para a cifra sincronizada (LRC com tempos; letra simples pelos blocos de voz)
    val cifraLyrics = remember(activeSong.syncedLines, activeSong.lyricsAndChords, activeSong.lyricOffsetSec, cifraSync) {
        val sync = cifraSync
        when {
            sync == null -> emptyList()
            activeSong.syncedLines.isNotEmpty() -> {
                val ls = activeSong.syncedLines.sortedBy { it.timeSec }.filter { it.text.isNotBlank() }
                ls.mapIndexed { i, l ->
                    val t = (l.timeSec + activeSong.lyricOffsetSec).toDouble()
                    val next = ls.getOrNull(i + 1)?.let { (it.timeSec + activeSong.lyricOffsetSec).toDouble() } ?: (t + 6.0)
                    Triple(t, next, l.text.trim())
                }
            }
            else -> CifraLayout.timePlainLyrics(CifraLayout.plainLyrics(activeSong.lyricsAndChords), sync.vocalBlocks)
        }
    }

    /** Resultado de qualquer importação (arquivo, download do navegador ou texto capturado). */
    fun handleImport(result: Result<ScoreStorage.ImportKind>) {
        result.onSuccess { kind ->
            when (kind) {
                is ScoreStorage.ImportKind.ScoreImported -> {
                    meta = kind.meta
                    score = kind.score
                    scoreBytes = ScoreStorage.readSource(context, kind.meta)
                    undoStack.clear(); redoStack.clear()
                    selection = null
                    editing = false
                    showCifra = false
                    loadError = null
                    onStatusMessage(
                        when (kind.meta.format) {
                            StudioScoreFormat.MIDI -> "MIDI convertido em partitura: ${kind.meta.originalFileName}"
                            StudioScoreFormat.TRANSCRIPTION -> "Transcrição pronta: confira no modo MISTO (synth + VS)."
                            else -> "Partitura importada: ${kind.meta.originalFileName}"
                        }
                    )
                }
                is ScoreStorage.ImportKind.CifraImported -> {
                    cifra = kind.lines
                    cifraSync = null
                    showCifra = true
                    onStatusMessage("Cifra salva no Estúdio (${kind.lines.size} linhas).")
                }
            }
        }.onFailure { onStatusMessage(it.message ?: "Falha na importação") }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { ScoreStorage.importFromUri(context, songId, uri) }
            handleImport(result)
            loading = false
        }
    }
    val launchImport = { importLauncher.launch(arrayOf("*/*")) }

    // Exportação (.gp canônico / .mid no andamento do arquivo)
    var pendingExport by remember { mutableStateOf<ByteArray?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = pendingExport
        pendingExport = null
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        // v7.3: a escrita roda no escopo do processo — trocar de aba ou apagar a tela não corta o arquivo no meio
        val app = context.applicationContext
        TranscriptionJobs.launchIo {
            val ok = runCatching { app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data) } != null }.getOrDefault(false)
            withContext(Dispatchers.Main) { onStatusMessage(if (ok) "Arquivo exportado." else "Falha ao exportar.") }
        }
    }
    fun export(kind: String) {
        val s = score ?: return
        val baseName = activeSong.title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "partitura" }
        scope.launch {
            val data = withContext(Dispatchers.Default) {
                runCatching { if (kind == "mid") StudioEditor.exportMidi(s) else StudioEditor.exportGp(s) }.getOrNull()
            }
            if (data == null) {
                onStatusMessage("Falha ao gerar o arquivo.")
                return@launch
            }
            pendingExport = data
            exportLauncher.launch("$baseName.$kind")
        }
    }

    fun updateMeta(transform: (StudioScoreMeta) -> StudioScoreMeta) {
        val current = meta ?: return
        val next = transform(current)
        if (next == current) return
        meta = next
        scope.launch(Dispatchers.IO) { ScoreStorage.saveMeta(context, next) }
    }

    // Grade do VS (somente leitura): o .beatmap efetivo da faixa que está carregada no motor
    val beatPayload = remember(activeVsTrack?.beatMapPayload) { BeatMapPayload.parse(activeVsTrack?.beatMapPayload) }
    // v7.4/v6.6: toda transcrição guarda a grade em que as notas foram quantizadas (.beatmap, neural ou fixa) —
    // o cursor, os sync points e o synth seguem essa grade mesmo com o .beatmap do VS não confiável ou ausente
    val gridOverride = remember(songId, meta?.sourceFileName, meta?.importedAtMs) {
        if (meta != null) ScoreStorage.loadGridOverride(context, songId) else null
    }
    val beatGrid = remember(activeVsTrack?.beatMapPayload, gridOverride) {
        gridOverride?.let { ScoreSync.BeatGrid.fromBeatMapJson(it) }
            ?: if (beatPayload?.isTrusted == true) ScoreSync.BeatGrid.fromBeatMapJson(activeVsTrack?.beatMapPayload) else null
    }

    val browserDialog: @Composable () -> Unit = {
        if (showBrowser) {
            StudioBrowserDialog(
                songTitle = activeSong.title,
                songArtist = activeSong.artist,
                onDownloaded = { bytes, name ->
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { ScoreStorage.importBytes(context, songId, bytes, name) }
                        }
                        if (result.isSuccess) showBrowser = false
                        handleImport(result)
                    }
                },
                onCapturedText = { text ->
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { ScoreStorage.importBytes(context, songId, text.toByteArray(Charsets.UTF_8), "cifra.txt") }
                        }
                        if (result.isSuccess) showBrowser = false
                        handleImport(result)
                    }
                },
                onMessage = onStatusMessage,
                onDismiss = { showBrowser = false }
            )
        }
    }
    val vsPcmPathForStems = activeVsTrack?.filePath?.takeIf { java.io.File(it).isFile }
    fun toggleEditFromMenu() {
        editing = !editing
        if (editing) { showCifra = false; openCategory = null }
    }
    val menuDialog: @Composable () -> Unit = {
        if (showMenu) {
            StudioActionsMenu(
                hasScore = score != null,
                hasCifra = cifra != null,
                onImport = launchImport,
                onWebSearch = { showBrowser = true },
                onTranscribe = { showTranscribe = true },
                onExportGp = { export("gp") },
                onExportMidi = { export("mid") },
                onDeleteScore = { showDeleteConfirm = true },
                onDismiss = { showMenu = false },
                onStems = if (score != null) ({ showTrackSheet = true })
                    else if (hasStageAudio && vsPcmPathForStems != null) ({ showStems = true }) else null,
                editing = editing,
                onEditScore = if (score != null && !showCifra) ({ toggleEditFromMenu() }) else null
            )
        }
    }

    // ---------------- Transcrição offline (7.4) ----------------
    val vsPcmPath = activeVsTrack?.filePath?.takeIf { java.io.File(it).isFile }
    // v7.3: a tela do Estúdio não segura mais FLAG_KEEP_SCREEN_ON durante transcrição/stems — quem decide é a
    // MainActivity (OledRules.keepScreenOn): com o player parado a tela apaga no tempo normal do S25.
    // ---------------- v7.2.1: Mixer de stems ----------------
    var stemsReady by remember(songId, vsPcmPath) { mutableStateOf<StudioStems.Ready?>(null) }
    var stemsOn by remember(songId) { mutableStateOf(false) }
    var stemsMix by remember(songId) { mutableStateOf(StudioStems.Mix.unity(0)) }
    var stemsProgress by remember { mutableStateOf(0f) }
    var stemsPhase by remember { mutableStateOf("") }
    var stemsError by remember(songId) { mutableStateOf<String?>(null) }
    val bgJob by TranscriptionJobs.state.collectAsState()
    val stemsGenerating = bgJob?.let { it.kind == TranscriptionJobs.Kind.STEMS && it.running && it.songId == songId } == true
    var consumedResult by remember(songId) { mutableStateOf(0L) }
    LaunchedEffect(bgJob, songId) {
        val j = bgJob ?: return@LaunchedEffect
        if (j.songId != songId) return@LaunchedEffect
        if (j.kind == TranscriptionJobs.Kind.STEMS) {
            // v7.3: stems gerados em segundo plano (fila única com a transcrição)
            stemsProgress = j.progress
            stemsPhase = j.phase
            stemsError = j.error
            val r = j.stems
            if (j.finished && r != null && j.resultId != consumedResult) {
                consumedResult = j.resultId
                stemsMix = StudioStems.Mix.unity(r.names.size)
                stemsReady = r
                stemsOn = true
                onStatusMessage("Stems prontos: ${r.names.joinToString { StudioStems.label(it) }}.")
                TranscriptionJobs.clear()
            }
            return@LaunchedEffect
        }
        txState.running = j.running
        txState.progress = j.progress
        txState.phase = j.phase
        txState.error = j.error
        txState.report = j.report
        txState.finished = j.finished
        val saved = j.saved
        if (j.finished && saved != null && j.resultId != consumedResult) {
            consumedResult = j.resultId
            handleImport(Result.success(saved))
            if (j.cifra != null) { cifra = j.cifra; cifraSync = j.cifraSync }
        }
    }
    fun startTranscription(choice: StudioTranscribeChoice) {
        if (txState.running || TranscriptionJobs.isRunning) {
            if (TranscriptionJobs.isRunning && TranscriptionJobs.state.value?.songId != songId)
                onStatusMessage("Já existe uma transcrição em andamento em outra música.")
            return
        }
        val request = StudioTranscriber.Request(
            songId = songId,
            title = activeSong.title,
            artist = activeSong.artist,
            vsPcmPath = vsPcmPath,
            beatMapJson = activeVsTrack?.beatMapPayload,
            source = choice.source,
            parts = choice.parts,
            stems = choice.stems,
            accel = choice.accel,
            reuseSeparatedStems = choice.reuseStems,
            neuralGrid = choice.neuralGrid,
            engines = choice.engines,
            muVariant = choice.muVariant,
            soloBars = choice.soloBars
        )
        txState.reset()
        txState.running = true
        txState.phase = "Preparando…"
        if (!TranscriptionJobs.start(context, request, "Transcrição · ${choice.source.label}")) txState.reset()
    }
    val transcribeDialog: @Composable () -> Unit = {
        if (showTranscribe) {
            StudioTranscribeDialog(
                songId = songId,
                hasVs = vsPcmPath != null,
                vsPcmPath = vsPcmPath,
                gridTrusted = beatGrid != null,
                hasScore = score != null,
                state = txState,
                onStart = {
                    // v7.2.1: separador ocupado gerando stems — uma separação por vez (memória)
                    if (stemsGenerating) onStatusMessage("Aguarde a separação dos instrumentos terminar.")
                    else startTranscription(it)
                },
                onCancelJob = { TranscriptionJobs.cancel() },
                onOpenResult = {
                    showTranscribe = false
                    txState.reset()
                    TranscriptionJobs.clear()
                },
                onDismiss = {
                    showTranscribe = false
                    if (!txState.running) { txState.reset(); TranscriptionJobs.clear() }
                },
                currentBeatMapJson = activeVsTrack?.beatMapPayload,
                onApplyStemBeatMap = onApplyStemBeatMap
            )
        }
    }

    // v7.2.2: chave A/B (stem da pista × synth da TAB) — o stem certo vem da pista exibida
    var abSide by remember(songId) { mutableStateOf(StudyTools.AbSide.OFF) }
    var abStemIdx by remember(songId) { mutableIntStateOf(-1) }
    LaunchedEffect(songId, vsPcmPath) {
        val r = withContext(Dispatchers.IO) { StudioStems.ready(context, songId, vsPcmPath) }
        stemsReady = r
        if (r != null) stemsMix = StudioStems.loadMix(context, songId, r.names.size)
    }
    // Arquivos mapeados no motor só enquanto há stems prontos (o Palco limpa tudo ao sair do Estúdio)
    LaunchedEffect(stemsReady, synthReady) {
        if (!synthReady) return@LaunchedEffect
        val r = stemsReady
        val ok = r != null && withContext(Dispatchers.IO) { StudioNativeBridge.stemsLoad(r.files, r.frames) }
        if (!ok) StudioNativeBridge.stemsClear()
        if (r != null && !ok) { stemsOn = false; onStatusMessage("Não foi possível abrir os stems desta música.") }
    }
    LaunchedEffect(stemsReady) { if (stemsReady == null) abSide = StudyTools.AbSide.OFF }
    val abStemActive = abSide == StudyTools.AbSide.STEM && stemsReady != null && abStemIdx >= 0
    LaunchedEffect(stemsOn, stemsReady, synthReady, abStemActive) {
        if (synthReady) StudioNativeBridge.stemsSetEnabled((stemsOn || abStemActive) && stemsReady != null)
    }
    LaunchedEffect(stemsMix, synthReady, abStemActive, abStemIdx) {
        // Lado A do A/B: só o stem da pista (Solo temporário; a mistura salva do músico não muda)
        val m = if (abStemActive) StudyTools.abStemMix(stemsReady?.names?.size ?: 0, abStemIdx) else stemsMix
        if (synthReady && m.gains.isNotEmpty()) StudioNativeBridge.stemsSetMix(m.gains, m.mute, m.solo)
    }
    fun generateStems(pack: StudioModelStore.Pack) {
        val pcm = vsPcmPath ?: return
        // v7.3: gerenciador de processo + ForegroundService; uma tarefa pesada por vez (RAM e calor)
        if (TranscriptionJobs.isRunning || txState.running) {
            onStatusMessage(if (stemsGenerating) "A separação já está em andamento." else "Aguarde a transcrição terminar para gerar os stems.")
            return
        }
        stemsError = null
        stemsProgress = 0f
        stemsPhase = "Preparando…"
        if (!TranscriptionJobs.startStems(context, songId, activeSong.title, pcm, pack)) onStatusMessage("Já existe um processamento em andamento.")
    }
    val stemsDialog: @Composable () -> Unit = {
        if (showStems) {
            val installed = remember(showStems) {
                listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST).filter { StudioModelStore.isInstalled(context, it) }
            }
            val ready = stemsReady
            StudioStemsDialog(
                ui = StudioStemsUi(
                    names = ready?.names,
                    generating = stemsGenerating,
                    progress = stemsProgress,
                    phase = stemsPhase,
                    error = stemsError,
                    packs = installed,
                    estimateMb = { p -> vsPcmPath?.let { StudioStems.estimateBytes(it, p.sources.size) / 1_048_576 } ?: 0L },
                    clipped = ready?.clipped ?: 0L
                ),
                enabled = stemsOn,
                onEnabled = { stemsOn = it },
                mix = stemsMix,
                onMix = { m ->
                    stemsMix = m
                    StudioStems.saveMix(context, songId, m)
                },
                onGenerate = { generateStems(it) },
                onCancelGenerate = { TranscriptionJobs.cancel() },
                abSide = abSide,
                abStemLabel = stemsReady?.names?.getOrNull(abStemIdx)?.let { StudioStems.label(it) },
                abAvailable = score != null && abStemIdx >= 0,
                onAbSide = { abSide = it },
                onDeleteSongStems = {
                    abSide = StudyTools.AbSide.OFF
                    stemsOn = false
                    stemsReady = null
                    StudioNativeBridge.stemsClear()
                    scope.launch { withContext(Dispatchers.IO) { StudioStems.dir(context, songId).deleteRecursively() } }
                },
                onDismiss = { showStems = false }
            )
        }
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
        val cifraLines = cifra
        if (cifraLines != null) {
            // Só cifra: cabeçalho + cifra + transporte simples do VS
            Column(Modifier.fillMaxSize()) {
                StudioTopRow(songTitle = activeSong.title, subtitle = "Cifra", showAb = false, ab = {}, pill = null, editing = false,
                    onDoneEditing = {}, onOpenMenu = { showMenu = true })
                StudioCifraView(cifraLines, Modifier.weight(1f).fillMaxWidth(), onDelete = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ScoreStorage.deleteCifra(context, songId) }
                        cifra = null
                        cifraSync = null
                    }
                }, sync = cifraSync, lyrics = cifraLyrics, positionSec = vsPosSec, playing = isVsPlaying)
                Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StudioPlayButton(isVsPlaying, hasStageAudio) {
                                if (hasStageAudio) onToggleVsPlay() else onStatusMessage("Vincule um VS a esta música no Setlist.")
                            }
                            Spacer(Modifier.width(10.dp))
                            StudioClock(vsPosSec, vsDurSec, null, 100, onSpeedTap = {})
                        }
                    }
                }
            }
        } else {
            StudioEmptyState(
                title = activeSong.title,
                message = loadError ?: ("Importe a partitura/tablatura (Guitar Pro .gp3 a .gp, MusicXML ou MIDI) ou a cifra " +
                    "(ChordPro/TXT) desta música, busque na web com o nome e a banda já preenchidos — ou transcreva " +
                    "do próprio VS, de stems ou com o separador neural, tudo offline."),
                actionLabel = "Importar arquivo",
                onAction = launchImport,
                secondaryLabel = "Buscar na web",
                onSecondary = { showBrowser = true },
                tertiaryLabel = "Transcrever do áudio",
                onTertiary = { showTranscribe = true }
            )
        }
        menuDialog()
        browserDialog()
        transcribeDialog()
        stemsDialog()
        return
    }

    // ------------------------------------------------------------------
    // Partitura carregada
    // ------------------------------------------------------------------

    // Sync points gerados do .beatmap — refeitos quando a grade, o deslocamento ou a partitura (edição) mudam.
    // Em seguida o MIDI da partitura é regenerado no tempo do VS (mesmos sync points do cursor) e vai para o synth.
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
    // v7.2.2: stem que corresponde à pista exibida (para a chave A/B)
    val abTrack = readyMeta.displayedTrackIndex.coerceIn(0, maxOf(0, readyScore.tracks.length.toInt() - 1))
    LaunchedEffect(stemsReady, abTrack, readyScore) {
        val names = stemsReady?.names
        abStemIdx = if (names == null) -1 else runCatching {
            val t = readyScore.tracks[abTrack]
            StudyTools.stemForTrack(t.name, t.playbackInfo.program.toInt(), StudioEditor.isPercussion(readyScore, abTrack), names)
        }.getOrDefault(-1)
    }
    LaunchedEffect(audioMode, synthReady, hasStageAudio, built, readyMeta.mutedTracks, readyMeta.soloTracks, readyMeta.trackVolumes,
        synthVolume, abSide, abTrack) {
        if (!synthReady) return@LaunchedEffect
        // A/B: A = só o stem da pista (VS pelos stems, synth mudo); B = só a pista da TAB no synth (VS mudo)
        val ab = if (stemsReady != null) abSide else StudyTools.AbSide.OFF
        val gainsMeta = if (ab == StudyTools.AbSide.SYNTH) readyMeta.copy(soloTracks = setOf(abTrack), mutedTracks = emptySet()) else readyMeta
        StudioNativeBridge.setChannelGains(studioChannelGains(readyScore, gainsMeta))
        StudioNativeBridge.setSynthVolume(synthVolume)
        StudioNativeBridge.setSynthEnabled(when (ab) {
            StudyTools.AbSide.STEM -> false
            StudyTools.AbSide.SYNTH -> true
            StudyTools.AbSide.OFF -> audioMode.usesSynth
        })
        StudioNativeBridge.setVsGain(when (ab) {
            StudyTools.AbSide.STEM -> 1f
            StudyTools.AbSide.SYNTH -> 0f
            StudyTools.AbSide.OFF -> if (audioMode.usesVs) 1f else 0f
        })
        val endSec = ((built?.endMs ?: 0.0) / 1000.0 + 2.0).toFloat()
        silentActive = if (!hasStageAudio && audioMode.usesSynth && built != null) {
            StudioNativeBridge.setSilentTransport(endSec)
        } else {
            if (!hasStageAudio) StudioNativeBridge.setSilentTransport(0f)
            false
        }
    }

    // Velocidade de estudo sem alterar o tom (Signalsmith Stretch; bypass em 100%). v7.2.2: o Speed Trainer manda na
    // velocidade enquanto o loop A–B estiver ativo
    val trainerRunning = trainerOn && loopState == StudioLoopState.ACTIVE
    val effectiveRate = if (trainerRunning) trainerPct / 100f else speed.rate
    LaunchedEffect(effectiveRate, synthReady) {
        StudioNativeBridge.setPreservePitch(true)
        if (NativeAudioBridge.isLoaded) NativeAudioBridge.setVsPlaybackRate(effectiveRate)
    }
    // v7.2.2: transposição −6…+6 (VS pelo Signalsmith + synth); o Palco volta a 0 ao sair
    LaunchedEffect(pitchSemis, synthReady) {
        if (synthReady) StudioNativeBridge.setPitchSemitones(pitchSemis)
    }

    // Loop A–B por compassos (índices na ordem tocada, com repetições) convertido em segundos do VS
    val bars = built?.bars.orEmpty()
    val currentBarIdx = remember(bars, vsPosSec) {
        val posMs = vsPosSec * 1000.0
        var idx = 0
        for (i in bars.indices) if (bars[i].startMs <= posMs + 1.0) idx = i
        idx
    }
    LaunchedEffect(loopState, loopA, loopB, bars) {
        if (!NativeAudioBridge.isLoaded) return@LaunchedEffect
        if (loopState == StudioLoopState.ACTIVE && bars.isNotEmpty()) {
            val a = loopA.coerceIn(0, bars.lastIndex)
            val b = loopB.coerceIn(a, bars.lastIndex)
            NativeAudioBridge.setVsLoop(true, (bars[a].startMs / 1000.0).toFloat(), (bars[b].endMs / 1000.0).toFloat())
        } else {
            NativeAudioBridge.setVsLoop(false, 0f, 0f)
        }
    }
    // v7.2.2: Speed Trainer — cada volta B → A sobe +5% até o teto
    val loopSecA = bars.getOrNull(loopA.coerceIn(0, maxOf(0, bars.lastIndex)))?.let { (it.startMs / 1000.0).toFloat() } ?: 0f
    val loopSecB = bars.getOrNull(loopB.coerceIn(0, maxOf(0, bars.lastIndex)))?.let { (it.endMs / 1000.0).toFloat() } ?: 0f
    var lastPos by remember { mutableFloatStateOf(vsPosSec) }
    LaunchedEffect(vsPosSec) {
        val prev = lastPos
        lastPos = vsPosSec
        if (trainerRunning && isVsPlaying && StudyTools.loopWrapped(prev, vsPosSec, loopSecA, loopSecB)) {
            val t = trainer
            if (!t.atCeiling) {
                trainerPct = t.onLap()
                if (t.atCeiling) onStatusMessage("Speed Trainer: teto de ${t.ceilPct}% alcançado.")
            }
        }
    }

    // ---------------- Edição ----------------
    fun applyEdit(op: (Score) -> StudioEditor.BeatRef?) {
        val bytes = scoreBytes ?: return
        val m = meta ?: return
        if (editBusy) return
        editBusy = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    var newRef: StudioEditor.BeatRef? = null
                    val (gp, newScore) = StudioEditor.edit(bytes) { copy -> newRef = op(copy) }
                    Triple(gp, newScore, newRef)
                }
            }
            result.onSuccess { (gp, newScore, newRef) ->
                undoStack.add(bytes)
                while (undoStack.size > UNDO_LIMIT) undoStack.removeAt(0)
                redoStack.clear()
                scoreBytes = gp
                score = newScore
                if (newRef != null) selection = newRef
                withContext(Dispatchers.IO) { ScoreStorage.saveEdited(context, m, gp) }?.let { meta = it }
            }.onFailure { onStatusMessage("Edição não aplicada: ${it.message ?: "erro"}") }
            editBusy = false
        }
    }
    fun restore(from: MutableList<ByteArray>, to: MutableList<ByteArray>) {
        val target = from.removeLastOrNull() ?: return
        val current = scoreBytes ?: return
        val m = meta ?: return
        editBusy = true
        scope.launch {
            val parsed = withContext(Dispatchers.Default) { runCatching { ScoreStorage.parseScore(target) } }
            parsed.onSuccess {
                to.add(current)
                scoreBytes = target
                score = it
                withContext(Dispatchers.IO) { ScoreStorage.saveEdited(context, m, target) }?.let { saved -> meta = saved }
            }.onFailure { from.add(target) }
            editBusy = false
        }
    }
    val displayedTrack = readyMeta.displayedTrackIndex.coerceIn(0, maxOf(0, readyScore.tracks.length.toInt() - 1))
    val sel = selection?.takeIf { it.track == displayedTrack }
    val beatInfo = remember(readyScore, sel) { sel?.let { beatInfoOf(readyScore, it) } }
    val editActions = StudioEditActions(
        onPrev = { sel?.let { selection = StudioEditor.step(readyScore, it, -1) } },
        onNext = { sel?.let { selection = StudioEditor.step(readyScore, it, +1) } },
        onUndo = { restore(undoStack, redoStack) },
        onRedo = { restore(redoStack, undoStack) },
        onDone = { editing = false },
        onDuration = { v -> sel?.let { r -> applyEdit { s -> StudioEditor.setDuration(s, r, v); r } } },
        onDot = { sel?.let { r -> applyEdit { s -> StudioEditor.toggleDot(s, r); r } } },
        onTriplet = { sel?.let { r -> applyEdit { s -> StudioEditor.toggleTriplet(s, r); r } } },
        onRest = { sel?.let { r -> applyEdit { s -> StudioEditor.makeRest(s, r); r } } },
        onInsert = { sel?.let { r -> applyEdit { s -> StudioEditor.insertAfter(s, r) } } },
        onDelete = { sel?.let { r -> applyEdit { s -> StudioEditor.deleteBeat(s, r) } } },
        onFret = { string, fret -> sel?.let { r -> applyEdit { s -> StudioEditor.toggleFret(s, r, string, fret); r } } },
        onDrum = { gm -> sel?.let { r -> applyEdit { s -> StudioEditor.toggleDrum(s, r, gm); r } } },
        onChord = { name -> sel?.let { r -> applyEdit { s -> StudioEditor.setChord(s, r, name); r } } },
        onLyric = { text ->
            sel?.let { r ->
                applyEdit { s ->
                    StudioEditor.setLyric(s, r, text)
                    // avança para a próxima batida com nota
                    var next = StudioEditor.step(s, r, 1)
                    var guard = 0
                    while (guard++ < 64 && next != r && (StudioEditor.beatAt(s, next)?.notes?.length ?: 0.0) <= 0.0) {
                        val n2 = StudioEditor.step(s, next, 1)
                        if (n2 == next) break
                        next = n2
                    }
                    next
                }
            }
        },
        onDistributeLyrics = { text -> sel?.let { r -> applyEdit { s -> StudioEditor.distributeLyrics(s, r, text) } } }
    )
    val onBeatTapped: (Beat) -> Unit = { beat ->
        val ref = StudioEditor.refOf(beat)
        if (editing) {
            if (ref.track == displayedTrack) selection = ref
        } else if (quickTabOn && ref.track == displayedTrack && !StudioEditor.isPercussion(readyScore, displayedTrack) &&
            StudioEditor.fingeringsAt(readyScore, ref).isNotEmpty()) {
            // v7.2.2: editor rápido na TAB (corda/casa) sem entrar no modo edição
            quickTabRef = ref
        }
    }

    // v7.2.2: contagem na tela (o motor é lido só enquanto a contagem existe, a cada 60 ms)
    LaunchedEffect(countInLeft > 0) {
        while (countInLeft > 0) {
            kotlinx.coroutines.delay(60)
            countInLeft = StudioNativeBridge.countInRemaining()
        }
    }
    quickTabRef?.let { ref ->
        val fingerings = remember(readyScore, ref) { StudioEditor.fingeringsAt(readyScore, ref) }
        val tuning = remember(readyScore, ref.track) { StudioEditor.tuningLowToHigh(readyScore, ref.track) }
        if (fingerings.isEmpty() || tuning.isEmpty()) {
            quickTabRef = null
        } else {
            StudioQuickTabDialog(
                fingerings = fingerings,
                tuningLowToHigh = tuning,
                busy = editBusy,
                onMove = { from, to -> applyEdit { sc -> StudioEditor.moveNote(sc, ref, from.string, to); ref } },
                onDismiss = { quickTabRef = null }
            )
        }
    }

    val trackLabel = trackOf(readyScore, displayedTrack)?.name?.ifBlank { "Faixa ${displayedTrack + 1}" } ?: "-"
    val toggleEdit = { toggleEditFromMenu() }
    val hasVs = hasStageAudio && activeVsTrack != null
    val syncPanel: @Composable () -> Unit = {
        StudioSyncPanel(
            stacked = true,
            hasVs = hasVs,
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
            expanded = true,
            onToggleExpanded = {}
        )
    }
    val canPlay = hasStageAudio || silentActive
    val onAudioMode: (StudioAudioMode) -> Unit = { mode ->
        when {
            mode.usesSynth && !synthReady -> onStatusMessage("Sintetizador indisponível neste aparelho.")
            !mode.usesSynth && !hasStageAudio ->
                onStatusMessage("Esta música não tem VS vinculado: use SYNTH ou vincule um VS no Setlist.")
            else -> updateMeta { it.copy(audioMode = mode) }
        }
    }
    val onPlayPause: () -> Unit = {
        val canStart = hasStageAudio || silentActive
        when {
            // v7.2.2: count-in de 1 compasso — o VS fica parado no ponto de Play enquanto o clique conta
            !isVsPlaying && countInOn && canStart -> {
                val q = StudyTools.quarterSecAt(beatGrid?.frames, beatGrid?.quarterPos, vsPosSec.toDouble(),
                    (beatPayload?.bpm ?: 120f).toDouble())
                val plan = StudyTools.countInPlan(q, beatPayload?.timeSigNumerator ?: 4, beatPayload?.timeSigDenominator ?: 4,
                    effectiveRate)
                StudioNativeBridge.armCountIn(plan.beats, plan.beatSec)
                countInLeft = plan.beats
                NativeAudioBridge.setVsPlaying(true)
            }
            isVsPlaying && countInLeft > 0 -> {
                StudioNativeBridge.armCountIn(0, 0.5)
                countInLeft = 0
                NativeAudioBridge.setVsPlaying(false)
            }
            hasStageAudio -> onToggleVsPlay()
            silentActive -> NativeAudioBridge.setVsPlaying(!isVsPlaying)
            else -> onStatusMessage("Sem VS vinculado: escolha SYNTH para tocar só a partitura.")
        }
    }
    val editPanel: @Composable (Modifier) -> Unit = { modifier ->
        StudioEditPanel(
            info = beatInfo,
            percussion = StudioEditor.isPercussion(readyScore, displayedTrack),
            stringCount = StudioEditor.stringCount(readyScore, displayedTrack),
            canUndo = undoStack.isNotEmpty() && !editBusy,
            canRedo = redoStack.isNotEmpty() && !editBusy,
            busy = editBusy,
            setlistLyrics = activeSong.lyricsAndChords,
            actions = editActions,
            modifier = modifier
        )
    }

    // ---------------- v7.3: transporte enxuto + 4 categorias com gaveta única ----------------
    val percussionTrack = StudioEditor.isPercussion(readyScore, displayedTrack)
    val viewModes = StudioViewMode.entries.filter { it != StudioViewMode.CIFRA || cifra != null }
    val viewMode = if (showCifra && cifra != null) StudioViewMode.CIFRA else staveMode
    val speedPct = (effectiveRate * 100f).roundToInt()
    val controls = StudioControlsState(
        speedPct = speedPct, trainerOn = trainerOn, trainerPct = trainerPct, loop = loopState, countInOn = countInOn,
        pitchSemis = pitchSemis, stemsOn = stemsOn, quickTabOn = quickTabOn, viewMode = viewMode, trackName = trackLabel,
        barOffset = readyMeta.barOffset, fineMs = readyMeta.fineOffsetMs, visualMs = visualOffsetMs,
        syncWarning = hasVs && (beatGrid == null || beatPayload?.needsReview == true)
    )
    val abAvailable = stemsReady != null && abStemIdx >= 0
    val barLabel = if (countInLeft > 0) "Contagem $countInLeft"
        else StudioCategories.currentBarLabel(bars.getOrNull(currentBarIdx)?.number)
    val toggleCategory: (StudioCategory) -> Unit = { c -> openCategory = if (openCategory == c) null else c }
    val modeSwitch: @Composable (Modifier) -> Unit = { m ->
        StageSegmented(
            options = StudioAudioMode.entries.map { it.label },
            selected = StudioAudioMode.entries.indexOf(audioMode),
            onSelect = { onAudioMode(StudioAudioMode.entries[it]) },
            modifier = m, fontSize = 11
        )
    }
    val abSwitch: @Composable (Modifier) -> Unit = { m -> StudioAbSwitch(abSide, { abSide = it }, m) }
    val clock: @Composable (Modifier) -> Unit = { m ->
        StudioClock(vsPosSec, vsDurSec, barLabel, speedPct, onSpeedTap = { openCategory = StudioCategory.TEMPO }, modifier = m)
    }
    val drawerContent: @Composable (StudioCategory) -> Unit = { c ->
        when (c) {
            StudioCategory.TEMPO -> {
                StageSegmented(
                    options = StudioSpeed.entries.map { it.label }, selected = StudioSpeed.entries.indexOf(speed),
                    onSelect = { speed = StudioSpeed.entries[it] }, accent = LedGreen, modifier = Modifier.fillMaxWidth()
                )
                StudioPracticeBar(
                    stacked = studioLayout.stackedPractice,
                    showSpeed = false,
                    speed = speed,
                    onSpeed = { speed = it },
                    loopState = loopState,
                    hasBars = bars.isNotEmpty(),
                    loopStartNumber = bars.getOrNull(loopA.coerceIn(0, maxOf(0, bars.lastIndex)))?.number ?: 1,
                    loopEndNumber = bars.getOrNull(loopB.coerceIn(0, maxOf(0, bars.lastIndex)))?.number ?: 1,
                    onToggleLoop = {
                        loopState = when (loopState) {
                            StudioLoopState.OFF -> {
                                loopA = currentBarIdx
                                loopB = currentBarIdx
                                StudioLoopState.A_SET
                            }
                            StudioLoopState.A_SET -> {
                                if (currentBarIdx >= loopA) loopB = currentBarIdx
                                else { loopB = loopA; loopA = currentBarIdx }
                                StudioLoopState.ACTIVE
                            }
                            StudioLoopState.ACTIVE -> StudioLoopState.OFF
                        }
                    },
                    onLoopStart = { delta -> loopA = (loopA + delta).coerceIn(0, loopB) },
                    onLoopEnd = { delta -> loopB = (loopB + delta).coerceIn(loopA, maxOf(loopA, bars.lastIndex)) }
                )
                StudioChipFlow {
                    StudyChip(text = if (countInLeft > 0) "Contagem: $countInLeft" else "Count-in 1 comp.",
                        on = countInOn, accent = LedAmber, onClick = { countInOn = !countInOn })
                    StudyChip(text = if (trainerOn) "Speed Trainer ligado" else "Speed Trainer", on = trainerOn, accent = LedGreen,
                        onClick = {
                            trainerOn = !trainerOn
                            trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil)
                            trainerPct = trainer.pct
                            if (trainerOn && loopState != StudioLoopState.ACTIVE) onStatusMessage("Speed Trainer: marque o loop A–B para começar.")
                        })
                }
                if (trainerOn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StepperChip(label = "Início", value = "$trainerStart%", modifier = Modifier.weight(1f), onMinus = {
                            trainerStart = (trainerStart - 5).coerceIn(StudyTools.SpeedTrainer.MIN_PCT, trainerCeil)
                            trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil); trainerPct = trainer.pct
                        }, onPlus = {
                            trainerStart = (trainerStart + 5).coerceIn(StudyTools.SpeedTrainer.MIN_PCT, trainerCeil)
                            trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil); trainerPct = trainer.pct
                        })
                        StepperChip(label = "Teto", value = "$trainerCeil%", modifier = Modifier.weight(1f), onMinus = {
                            trainerCeil = (trainerCeil - 5).coerceIn(trainerStart, StudyTools.SpeedTrainer.MAX_PCT)
                            trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil); trainerPct = trainer.pct
                        }, onPlus = {
                            trainerCeil = (trainerCeil + 5).coerceIn(trainerStart, StudyTools.SpeedTrainer.MAX_PCT)
                            trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil); trainerPct = trainer.pct
                        })
                    }
                    Text(
                        if (trainerRunning) "Agora $trainerPct% · +5% a cada volta do loop A–B até $trainerCeil% (o tom não muda)."
                        else "Marque o loop A–B: a cada volta a velocidade sobe 5% até o teto (o tom não muda).",
                        color = TextSecondary, fontSize = 11.sp
                    )
                }
            }
            StudioCategory.PITCH -> {
                StepperChip(label = "Tom (semitons, −6 a +6)", value = StudyTools.semisLabel(pitchSemis), modifier = Modifier.fillMaxWidth(),
                    onMinus = { pitchSemis = StudyTools.clampSemis(pitchSemis - 1) },
                    onPlus = { pitchSemis = StudyTools.clampSemis(pitchSemis + 1) })
                StudioChipFlow {
                    if (pitchSemis != 0) StudyChip(text = "Tom original", on = false, accent = LedAmber, onClick = { pitchSemis = 0 })
                    StudyChip(text = "Faixas & Mixer", on = stemsOn, accent = LedAmber, onClick = { showTrackSheet = true })
                }
                Text("O tom muda sem mudar a velocidade. Volume, Mute e Solo por instrumento ficam na pílula de Faixas & Mixer " +
                    "no topo" + (if (!abAvailable) "; a chave A/B (stem × synth) aparece lá quando esta música tem stems." else "."),
                    color = TextSecondary, fontSize = 11.sp)
            }
            StudioCategory.SYNC -> syncPanel()
        }
    }
    val scoreArea: @Composable (Modifier) -> Unit = { modifier ->
        // Tocar na partitura fecha a gaveta aberta (o toque segue para o alphaTab normalmente)
        val closeOnTouch = Modifier.pointerInput(openCategory != null) {
            if (openCategory == null) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                openCategory = null
            }
        }
        BoxWithConstraints(modifier.then(closeOnTouch)) {
            val h = maxHeight.value.toInt()
            if (showCifra && cifra != null) {
                StudioCifraView(cifra.orEmpty(), Modifier.fillMaxSize(), onDelete = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ScoreStorage.deleteCifra(context, songId) }
                        cifra = null
                        cifraSync = null
                        showCifra = false
                    }
                }, sync = cifraSync, lyrics = cifraLyrics, positionSec = vsPosSec, playing = isVsPlaying)
            } else {
                AlphaTabScoreView(
                    modifier = Modifier.fillMaxSize(),
                    score = readyScore,
                    trackIndex = displayedTrack,
                    landscape = studioLayout.sidePanel,
                    staveMode = if (percussionTrack) StudioViewMode.BOTH else staveMode,
                    scale = StageLayout.alphaTabScale(studioLayout.sidePanel, h),
                    vsDurSec = vsDurSec,
                    isVsPlaying = isVsPlaying,
                    syncRevision = syncRevision,
                    playbackSpeed = effectiveRate.toDouble(),
                    visualOffsetMs = visualOffsetMs,
                    editing = editing,
                    onBeatTapped = onBeatTapped
                )
            }
        }
    }
    val instrument = runCatching { trackOf(readyScore, displayedTrack)?.let { instrumentOf(it) } }.getOrNull()
    val pillLed = when {
        stemsGenerating -> LedAmber
        stemsReady != null && stemsOn -> AccentGreen
        stemsReady != null -> AccentCyan
        else -> TextSecondary
    }
    val pill: @Composable (Modifier, Int) -> Unit = { m, maxW ->
        StudioAudioPill(
            icon = instrument?.icon ?: "🎼", trackName = trackLabel,
            stemsText = StudioCentralRules.pillStems(stemsReady?.names?.size, stemsGenerating),
            ledColor = pillLed, onClick = { openCategory = null; showTrackSheet = true }, modifier = m, maxWidthDp = maxW
        )
    }
    val topRow: @Composable () -> Unit = {
        StudioTopRow(
            songTitle = activeSong.title,
            subtitle = if (studioLayout.sidePanel) "" else listOf(readyScore.title, readyScore.artist).filter { it.isNotBlank() }.joinToString(" · "),
            showAb = abAvailable && !studioLayout.sidePanel,
            ab = { StudioAbSwitch(abSide, { abSide = it }, Modifier.width(84.dp), compact = true) },
            pill = if (studioLayout.sidePanel) null else ({ pill(Modifier, studioPillMaxDp(abAvailable)) }),
            editing = editing,
            onDoneEditing = toggleEdit,
            onOpenMenu = { showMenu = true }
        )
    }

    if (studioLayout.sidePanel) {
        // Paisagem ou tela larga: a partitura ocupa toda a altura; o painel (largura que nunca come a partitura) leva
        // título, A/B, transporte, as 4 categorias em 2×2 e a gaveta aberta
        Row(Modifier.fillMaxSize()) {
            scoreArea(Modifier.weight(1f).fillMaxHeight())
            Column(
                modifier = Modifier
                    .width(if (editing) studioLayout.panelEditDp.dp else studioLayout.panelDp.dp)
                    .fillMaxHeight()
                    .background(CardDark)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                topRow()
                StudioJobBanner()
                if (editing) {
                    editPanel(Modifier)
                } else {
                    pill(Modifier.fillMaxWidth(), studioLayout.panelDp)
                    if (abAvailable) abSwitch(Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StudioPlayButton(isVsPlaying, canPlay, onPlayPause)
                        Spacer(Modifier.width(10.dp))
                        clock(Modifier.weight(1f))
                    }
                    modeSwitch(Modifier.fillMaxWidth())
                    StudioCategoryBar(controls, openCategory, grid = true, onToggle = toggleCategory)
                    StudioDrawer(openCategory) { drawerContent(it) }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            topRow()
            StudioJobBanner()
            scoreArea(Modifier.weight(1f).fillMaxWidth())
            if (editing) {
                editPanel(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
            } else {
                Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
                    // v7.3: painel de controles com no máximo 30% da altura (a partitura fica com 65–75% em pé)
                    Column(Modifier.fillMaxWidth().heightIn(max = StageLayout.studioPanelMaxDp(stageWindow).dp)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StudioPlayButton(isVsPlaying, canPlay, onPlayPause)
                            Spacer(Modifier.width(10.dp))
                            clock(Modifier.widthIn(min = 76.dp))
                            Spacer(Modifier.width(8.dp))
                            modeSwitch(Modifier.weight(1f))
                        }
                        StudioCategoryBar(controls, openCategory, grid = false, onToggle = toggleCategory)
                        StudioDrawer(openCategory) { drawerContent(it) }
                    }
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
        // v7.3: Central de Faixas, Separação & Mixer (pílula do cabeçalho)
        val trackThrottle = remember { FaderThrottle() }
        val tracks = remember(readyScore, readyMeta) {
            readyScore.tracks.toList().mapIndexed { i, t ->
                val ins = instrumentOf(t)
                CentralTrack(i, ins.icon, t.name.ifBlank { "Faixa ${i + 1} · ${ins.name}" }, readyMeta.trackVolume(i),
                    i in readyMeta.mutedTracks, i in readyMeta.soloTracks, readyMeta.isTrackAudible(i))
            }
        }
        val installedPacks = remember(showTrackSheet) {
            listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST).filter { StudioModelStore.isInstalled(context, it) }
        }
        StudioCentralDialog(
            ui = StudioCentralUi(
                tracks = tracks, displayed = displayedTrack, playing = isVsPlaying, viewModes = viewModes, viewMode = viewMode,
                percussion = percussionTrack, quickTabOn = quickTabOn, audioMode = audioMode, synthVolume = synthVolume,
                soundFontName = soundFontName, stemNames = stemsReady?.names, stemsMix = if (stemsReady != null) stemsMix else null,
                stemsOn = stemsOn, stemsGenerating = stemsGenerating, stemsProgress = stemsProgress, stemsPhase = stemsPhase,
                stemsError = stemsError, packs = installedPacks, canSeparate = hasStageAudio && vsPcmPath != null
            ),
            act = StudioCentralActions(
                onSelectTrack = { idx ->
                    if (idx != displayedTrack) {
                        selection = null
                        updateMeta { it.copy(displayedTrackIndex = idx) }
                    }
                },
                onViewMode = { m ->
                    when (m) {
                        StudioViewMode.CIFRA -> { showCifra = true; editing = false }
                        else -> { showCifra = false; staveMode = m }
                    }
                },
                onQuickTab = { quickTabOn = !quickTabOn },
                onTrackVolume = { idx, v, final ->
                    // arrasto: ganho direto no synth (o fader já limita a 40 ms); soltar: salva na partitura
                    if (final) {
                        updateMeta { m -> m.copy(trackVolumes = m.trackVolumes + (idx to v)) }
                    } else if (trackThrottle.shouldSend(android.os.SystemClock.uptimeMillis())) {
                        StudioNativeBridge.setChannelGains(studioChannelGains(readyScore, readyMeta.copy(
                            trackVolumes = readyMeta.trackVolumes + (idx to v))))
                    }
                },
                onTrackMute = { idx ->
                    updateMeta { m -> m.copy(mutedTracks = if (idx in m.mutedTracks) m.mutedTracks - idx else m.mutedTracks + idx) }
                },
                onTrackSolo = { idx ->
                    updateMeta { m -> m.copy(soloTracks = if (idx in m.soloTracks) m.soloTracks - idx else m.soloTracks + idx) }
                },
                onSynthVolume = { v ->
                    synthVolume = v
                    StudioPrefs.setSynthVolume(context, v)
                },
                onStemsMix = { m, final ->
                    stemsMix = m
                    if (!stemsOn) stemsOn = true
                    if (final) StudioStems.saveMix(context, songId, m)
                },
                onStemsOn = { stemsOn = it },
                onSeparate = { generateStems(it) },
                onCancelSeparate = { TranscriptionJobs.cancel() },
                onOpenSoundFonts = { showSoundFontBank = true },
                onDismiss = { showTrackSheet = false }
            )
        )
    }
    if (showSoundFontBank) {
        StudioSoundFontBankDialog(
            soundFontName = soundFontName,
            onSoundFontChanged = { name ->
                soundFontName = name
                onStatusMessage("Timbres ativos: $name")
            },
            onImport = { soundFontLauncher.launch(arrayOf("*/*")) },
            onDefault = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { StudioNativeBridge.loadDefaultSoundFont(context) }
                    soundFontName = StudioNativeBridge.soundFontName
                    onStatusMessage(if (ok) "Timbres padrão (SONiVOX GM) restaurados." else "Falha ao carregar a SoundFont padrão.")
                }
            },
            onDismiss = { showSoundFontBank = false }
        )
    }
    if (showDeleteConfirm) {
        Dialog(onDismissRequest = { showDeleteConfirm = false }) {
            Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Remover partitura?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Apaga a partitura (e as edições) do Estúdio desta música. O VS, o .beatmap, a cifra e o Setlist não mudam.",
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
                                scoreBytes = null
                                editing = false
                                undoStack.clear(); redoStack.clear()
                                showCifra = cifra != null
                                onStatusMessage("Partitura removida do Estúdio.")
                            }
                        }) { Text("Remover", color = AccentRed, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
    menuDialog()
    browserDialog()
    transcribeDialog()
    stemsDialog()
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
    staveMode: StudioViewMode,
    scale: Double,
    vsDurSec: Float,
    isVsPlaying: Boolean,
    syncRevision: Int,
    playbackSpeed: Double,
    visualOffsetMs: Int,
    editing: Boolean,
    onBeatTapped: (Beat) -> Unit
) {
    val currentVisualOffset by rememberUpdatedState(visualOffsetMs)
    val currentSpeed by rememberUpdatedState(playbackSpeed)
    val currentEditing by rememberUpdatedState(editing)
    val currentOnBeat by rememberUpdatedState(onBeatTapped)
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
                // Só toques do músico (fora do modo edição) movem o VS; seeks internos do alphaTab são ignorados
                if (currentEditing) return
                val touchedAt = container?.lastTouchUptimeMs ?: 0L
                if (SystemClock.uptimeMillis() - touchedAt > TOUCH_SEEK_WINDOW_MS) return
                if (!time.isFinite()) return
                // Blindagem: nunca além do fim do VS (um andamento corrompido no arquivo não pode mandar o motor longe)
                NativeAudioBridge.seekVs((time.coerceIn(0.0, durMs) / 1000.0).toFloat())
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
                view.selectionFillColor = android.graphics.Color.argb(70, 255, 193, 7)
                frame.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                frame.addView(frame.freezeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                view.api.playerReady.on { playerReadyCount++ }
                view.api.renderFinished.on { _ -> frame.post { frame.unfreeze() } }
                view.api.beatMouseDown.on { beat -> frame.post { currentOnBeat(beat) } }
                container = frame
                atView = view
            }
        },
        onRelease = { frame -> frame.unfreeze() }
    )

    // Orientação: só as configurações de layout mudam
    LaunchedEffect(atView, landscape, staveMode, scale) {
        val view = atView ?: return@LaunchedEffect
        runCatching { view.settings = buildAlphaTabSettings(landscape, staveMode, scale) }
    }

    // Partitura ou faixa nova: congela a imagem atual e redesenha já (renderTracks), sem passar por tela preta
    LaunchedEffect(atView, score, trackIndex) {
        val view = atView ?: return@LaunchedEffect
        val frame = container ?: return@LaunchedEffect
        val track = trackOf(score, trackIndex) ?: return@LaunchedEffect
        frame.freeze(view)
        runCatching { view.tracks = listOf(track) }
            .onFailure { frame.unfreeze() }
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
            // fone, mais ~2 quadros do pipeline de exibição, menos o atraso visual calibrado (positivo = cursor
            // mais tarde). Tudo isso é tempo real; na linha do tempo do VS vale × velocidade de estudo.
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
