package com.stagereaper.console

import alphaTab.model.Beat
import alphaTab.model.Score
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * v7.3 (correção do VerifyError no S25): o estado e as ações do Estúdio saíram do corpo do `StudioTab`.
 *
 * O `StudioTab` tinha ~1.200 linhas num único método (272 registradores / 18.975 instruções no DEX) e o verificador
 * do ART recusou a classe no Galaxy S25 (`java.lang.VerifyError: Verifier rejected class StageScoreScreenKt`).
 * Agora: [StudioSession] guarda o que sobrevive à troca de música (antes `remember {}`), [StudioSongModel] guarda o
 * que é da música (antes `remember(songId) {}`) e as ações viram funções comuns (sem lambdas gigantes dentro do
 * composable). As telas ficam em composables pequenos e isolados (StudioScoreViewport.kt,
 * StudioTransportAndDrawers.kt, StudioTrackCentralSheet.kt, StudioTabDialogs.kt, StudioTabEffects.kt) e o CI mede cada
 * método com o `dexdump` (tools/ci/dex_guard.py).
 */

/** Estado do Estúdio que sobrevive à troca de música (diálogos abertos, velocidade, volume do synth, preferências). */
internal class StudioSession(context: Context) {
    var synthReady by mutableStateOf(false)
    var soundFontName by mutableStateOf("")
    var showTrackSheet by mutableStateOf(false)
    var showDeleteConfirm by mutableStateOf(false)
    var showRestoreConfirm by mutableStateOf(false)
    var showMenu by mutableStateOf(false)
    var showStems by mutableStateOf(false)
    var showBrowser by mutableStateOf(false)
    var showTranscribe by mutableStateOf(false)
    var speed by mutableStateOf(StudioSpeed.S100)
    var countInOn by mutableStateOf(false)
    var countInLeft by mutableIntStateOf(0)
    var trainerStart by mutableIntStateOf(70)
    var trainerCeil by mutableIntStateOf(100)
    var visualOffsetMs by mutableIntStateOf(StudioPrefs.visualOffsetMs(context))
    var synthVolume by mutableFloatStateOf(StudioPrefs.synthVolume(context))
    var showSoundFontBank by mutableStateOf(false)
    var staveMode by mutableStateOf(StudioViewMode.BOTH)
    /** v7.8e: leitura (vale para todas as músicas até fechar o app; a rolagem da partitura fica salva). */
    var showCifraDelete by mutableStateOf(false)
    var cifraFontSp by mutableIntStateOf(14)
    var cifraFollow by mutableStateOf(true)
    var panelHidden by mutableStateOf(false)
    var scoreZoom by mutableIntStateOf(100)
    /** Deitado, à parte do zoom em pé: 100% = pauta e TAB inteiras na altura do visor. */
    var scoreZoomSide by mutableIntStateOf(100)
    private var scoreContinuous by mutableStateOf(StudioPrefs.scoreContinuous(context))
    /** Deitado o padrão é Página: 2 sistemas inteiros na altura da tela. */
    private var scoreContinuousSide by mutableStateOf(StudioPrefs.scoreContinuous(context, side = true))

    fun scoreStrip(side: Boolean): Boolean = if (side) scoreContinuousSide else scoreContinuous

    fun setScoreStrip(context: Context, side: Boolean, value: Boolean) {
        if (side) scoreContinuousSide = value else scoreContinuous = value
        StudioPrefs.setScoreContinuous(context, value, side)
    }

    var pendingExport by mutableStateOf<ByteArray?>(null)
    var stemsProgress by mutableFloatStateOf(0f)
    var stemsPhase by mutableStateOf("")
}

/**
 * Parâmetros do `StudioTab` + valores derivados lembrados (grade, letra sincronizada, fila de jobs). Data class: com o
 * strong skipping do Compose, um composável filho só recompõe quando algo daqui muda de fato. A posição do VS
 * (`vsPosSec`, ~60 Hz) NÃO entra aqui — vai como parâmetro só para relógio, cifra e efeitos que precisam dela.
 */
internal data class StudioEnv(
    val activeSong: SetlistSong,
    val activeVsTrack: VsTrackItem?,
    val hasStageAudio: Boolean,
    val isVsPlaying: Boolean,
    val vsDurSec: Float,
    val onToggleVsPlay: () -> Unit,
    val onApplyStemBeatMap: (((Long) -> String?) -> String)?,
    val studioLayout: StageLayout.Studio,
    val stageWindow: StageWindow,
    val vsPcmPath: String?,
    val beatPayload: BeatMapPayload?,
    val beatGrid: ScoreSync.BeatGrid?,
    val cifraLyrics: List<Triple<Double, Double, String>>,
    val stemsGenerating: Boolean
) {
    val hasVs: Boolean get() = hasStageAudio && activeVsTrack != null
}

/** Estado e ações de UMA música no Estúdio (recriado quando a música ativa muda). */
internal class StudioSongModel(
    val session: StudioSession,
    val songId: String,
    val context: Context,
    val scope: CoroutineScope
) {
    // ---- sessão (delegado) ----
    var synthReady by session::synthReady
    var soundFontName by session::soundFontName
    var showTrackSheet by session::showTrackSheet
    var showDeleteConfirm by session::showDeleteConfirm
    var showRestoreConfirm by session::showRestoreConfirm
    var showMenu by session::showMenu
    var showStems by session::showStems
    var showBrowser by session::showBrowser
    var showTranscribe by session::showTranscribe
    var speed by session::speed
    var countInOn by session::countInOn
    var countInLeft by session::countInLeft
    var trainerStart by session::trainerStart
    var trainerCeil by session::trainerCeil
    var visualOffsetMs by session::visualOffsetMs
    var synthVolume by session::synthVolume
    var showSoundFontBank by session::showSoundFontBank
    var staveMode by session::staveMode
    var showCifraDelete by session::showCifraDelete
    var pendingExport by session::pendingExport
    var stemsProgress by session::stemsProgress
    var stemsPhase by session::stemsPhase

    // ---- música ----
    var meta by mutableStateOf<StudioScoreMeta?>(null)
    var score by mutableStateOf<Score?>(null)
    var scoreBytes by mutableStateOf<ByteArray?>(null)
    var cifra by mutableStateOf<List<String>?>(null)
    /** v6.4: linha do tempo da cifra transcrita (modo Cifra Club: acorde atual + rolagem pelo playhead) */
    var cifraSync by mutableStateOf<CifraSync?>(null)
    /** v7.8.5-1: transposição e capo da cifra, salvos na pasta da música */
    var cifraTone by mutableStateOf(CifraTone())
        private set
    var showCifra by mutableStateOf(false)
    var loading by mutableStateOf(true)
    var loadError by mutableStateOf<String?>(null)
    val txState = StudioTranscribeState()
    /** v7.4: painel de calibração (perfis/chaves) — estado e regeneração num controlador fora dos @Composable */
    val calibUi = StudioCalibController(context, scope, songId)
    /** v7.4: menu ⋯ → "Ver relatório da transcrição" */
    val reportUi = StudioReportController(context, songId)
    var syncPointCount by mutableIntStateOf(0)
    var syncRevision by mutableIntStateOf(0)
    var built by mutableStateOf<StudioMidi.Built?>(null)
    var pitchSemis by mutableIntStateOf(0)
    var trainerOn by mutableStateOf(false)
    var trainer by mutableStateOf(StudyTools.SpeedTrainer(70, 100))
    var trainerPct by mutableIntStateOf(70)
    /** v7.3 (revisão): não vaza para a próxima música */
    var quickTabOn by mutableStateOf(false)
    var quickTabRef by mutableStateOf<StudioEditor.BeatRef?>(null)
    var loopState by mutableStateOf(StudioLoopState.OFF)
    var loopA by mutableIntStateOf(0)
    var loopB by mutableIntStateOf(3)
    var silentActive by mutableStateOf(false)
    /** v7.3: uma gaveta de categoria aberta por vez */
    var openCategory by mutableStateOf<StudioCategory?>(null)
    var editing by mutableStateOf(false)
    var selection by mutableStateOf<StudioEditor.BeatRef?>(null)
    var editBusy by mutableStateOf(false)
    /** v7.8.5-2: compasso copiado (só desta música; sai ao trocar ou apagar a partitura). */
    var barClip by mutableStateOf<StudioScoreEditorBars.Clip?>(null)
        private set
    /** v7.8e: notas copiadas de uma batida. Só um recorte por vez: copiar nota esquece o compasso, e vice-versa. */
    var noteClip by mutableStateOf<StudioNoteClip.Clip?>(null)
        private set
    val undoStack = mutableStateListOf<ByteArray>()
    val redoStack = mutableStateListOf<ByteArray>()
    var stemsReady by mutableStateOf<StudioStems.Ready?>(null)
    var stemsOn by mutableStateOf(false)
    var stemsMix by mutableStateOf(StudioStems.Mix.unity(0))
    var stemsError by mutableStateOf<String?>(null)
    var consumedResult by mutableLongStateOf(0L)
    /** v7.2.2: chave A/B (stem da pista × synth da TAB) — o stem certo vem da pista exibida */
    var abSide by mutableStateOf(StudyTools.AbSide.OFF)
    var abStemIdx by mutableIntStateOf(-1)

    // ---- ligações com a tela (atualizadas a cada composição do StudioTab; não são estado do Compose) ----
    var onStatusMessage: (String) -> Unit = {}
    /** Última posição do VS vista pela tela: lida só no toque (Play/count-in, loop A–B). */
    var vsPosNow = 0f
    var launchImport: () -> Unit = {}
    var launchExportFile: (String) -> Unit = {}
    var launchSoundFont: () -> Unit = {}

    private var stemsSourceBound = false
    private var stemsSourceKey: String? = null

    /** Equivale ao antigo `remember(songId, vsPcmPath)` dos stems: trocar o VS da música descarta os stems lidos. */
    fun bindStemsSource(path: String?) {
        if (stemsSourceBound && stemsSourceKey == path) return
        if (stemsSourceBound) stemsReady = null
        stemsSourceBound = true
        stemsSourceKey = path
    }

    // ---------------- derivados ----------------
    val displayedTrack: Int
        get() {
            val s = score ?: return 0
            val m = meta ?: return 0
            return m.displayedTrackIndex.coerceIn(0, maxOf(0, s.tracks.length.toInt() - 1))
        }
    val selectedRef: StudioEditor.BeatRef? get() = selection?.takeIf { it.track == displayedTrack }
    val bars get() = built?.bars.orEmpty()
    val trainerRunning: Boolean get() = trainerOn && loopState == StudioLoopState.ACTIVE
    /** Velocidade de estudo sem alterar o tom. v7.2.2: o Speed Trainer manda enquanto o loop A–B estiver ativo. */
    val effectiveRate: Float get() = if (trainerRunning) trainerPct / 100f else speed.rate
    val speedPct: Int get() = (effectiveRate * 100f).roundToInt()
    val abStemActive: Boolean get() = abSide == StudyTools.AbSide.STEM && stemsReady != null && abStemIdx >= 0
    val abAvailable: Boolean get() = stemsReady != null && abStemIdx >= 0
    val viewModes: List<StudioViewMode> get() = StudioViewMode.entries.filter { it != StudioViewMode.CIFRA || cifra != null }
    val viewMode: StudioViewMode get() = if (showCifra && cifra != null) StudioViewMode.CIFRA else staveMode

    fun barIndexClamped(i: Int): Int = i.coerceIn(0, maxOf(0, bars.lastIndex))
    fun currentBarIdx(posSec: Float): Int {
        val b = bars
        val posMs = posSec * 1000.0
        var idx = 0
        for (i in b.indices) if (b[i].startMs <= posMs + 1.0) idx = i
        return idx
    }
    val loopSecA: Float get() = bars.getOrNull(barIndexClamped(loopA))?.let { (it.startMs / 1000.0).toFloat() } ?: 0f
    val loopSecB: Float get() = bars.getOrNull(barIndexClamped(loopB))?.let { (it.endMs / 1000.0).toFloat() } ?: 0f
    val loopStartNumber: Int get() = bars.getOrNull(barIndexClamped(loopA))?.number ?: 1
    val loopEndNumber: Int get() = bars.getOrNull(barIndexClamped(loopB))?.number ?: 1

    fun trackLabel(s: Score): String {
        val dt = displayedTrack
        return trackOf(s, dt)?.name?.ifBlank { "Faixa ${dt + 1}" } ?: "-"
    }

    fun controlsState(env: StudioEnv, s: Score, m: StudioScoreMeta): StudioControlsState {
        val warn = env.hasVs && (env.beatGrid == null || env.beatPayload?.needsReview == true)
        return StudioControlsState(
            speedPct = speedPct, trainerOn = trainerOn, trainerPct = trainerPct, loop = loopState, countInOn = countInOn,
            pitchSemis = pitchSemis, stemsOn = stemsOn, quickTabOn = quickTabOn, viewMode = viewMode, trackName = trackLabel(s),
            barOffset = m.barOffset, fineMs = m.fineOffsetMs, visualMs = visualOffsetMs, syncWarning = warn
        )
    }

    // ---------------- carga / importação / exportação ----------------
    suspend fun load() {
        loading = true
        loadError = null
        val loadedMeta = withContext(Dispatchers.IO) { ScoreStorage.loadMeta(context, songId) }
        cifra = withContext(Dispatchers.IO) { ScoreStorage.loadCifra(context, songId) }
        cifraSync = withContext(Dispatchers.IO) { ScoreStorage.loadCifraSync(context, songId) }
        cifraTone = withContext(Dispatchers.IO) { ScoreStorage.loadCifraTone(context, songId) }
        meta = loadedMeta
        if (loadedMeta != null) {
            val bytes = withContext(Dispatchers.IO) { ScoreStorage.readSource(context, loadedMeta) }
            scoreBytes = bytes
            // V7.7.3: voltar ao Estúdio com a mesma partitura não reparseia o arquivo (ScoreCache: 1 partitura, chave = arquivo)
            val cacheKey = withContext(Dispatchers.IO) { ScoreStorage.sourceFile(context, loadedMeta)?.let { ScoreCache.keyOf(it) } }
            val cached = ScoreCache.get(cacheKey)
            score = when {
                cached != null -> cached.also { AlphaTabPerf.mark(AlphaTabPerf.PARSED, "cache") }
                bytes != null -> withContext(Dispatchers.Default) { runCatching { ScoreStorage.parseScore(bytes) } }
                    .onFailure { loadError = "Não foi possível abrir a partitura salva: ${it.message ?: "erro"}" }
                    .getOrNull()?.also { ScoreCache.put(cacheKey, it); AlphaTabPerf.mark(AlphaTabPerf.PARSED, "${bytes.size / 1024} KB") }
                else -> null
            }
        } else {
            score = null
            scoreBytes = null
        }
        showCifra = score == null && cifra != null
        loading = false
    }

    /** Resultado de qualquer importação (arquivo, download do navegador ou texto capturado). */
    fun handleImport(result: Result<ScoreStorage.ImportKind>) {
        result.onSuccess { kind ->
            when (kind) {
                is ScoreStorage.ImportKind.ScoreImported -> {
                    meta = kind.meta
                    score = kind.score
                    scoreBytes = ScoreStorage.readSource(context, kind.meta)
                    undoStack.clear(); redoStack.clear(); barClip = null; noteClip = null
                    selection = null
                    quickTabRef = null
                    editing = false
                    showCifra = false
                    loadError = null
                    onStatusMessage(importMessage(kind.meta))
                }
                is ScoreStorage.ImportKind.CifraImported -> {
                    cifra = kind.lines
                    cifraSync = null
                    cifraTone = CifraTone()
                    showCifra = true
                    onStatusMessage("Cifra salva no Estúdio (${kind.lines.size} linhas).")
                }
            }
        }.onFailure { onStatusMessage(it.message ?: "Falha na importação") }
    }

    private fun importMessage(m: StudioScoreMeta): String = when (m.format) {
        StudioScoreFormat.MIDI -> "MIDI convertido em partitura: ${m.originalFileName}"
        StudioScoreFormat.TRANSCRIPTION -> "Transcrição pronta: confira no modo MISTO (synth + VS)."
        else -> "Partitura importada: ${m.originalFileName}"
    }

    fun importFromUri(uri: Uri) {
        loading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { ScoreStorage.importFromUri(context, songId, uri) }
            handleImport(result)
            loading = false
        }
    }

    /** Download do navegador ou texto capturado (cifra). */
    fun importBytes(bytes: ByteArray, name: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ScoreStorage.importBytes(context, songId, bytes, name) } }
            if (result.isSuccess) showBrowser = false
            handleImport(result)
        }
    }

    /** Exportação (.gp canônico / .mid no andamento do arquivo). */
    fun export(kind: String, title: String) {
        val s = score ?: return
        val baseName = title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "partitura" }
        scope.launch {
            val data = withContext(Dispatchers.Default) {
                runCatching { if (kind == "mid") StudioEditor.exportMidi(s) else StudioEditor.exportGp(s) }.getOrNull()
            }
            if (data == null) {
                onStatusMessage("Falha ao gerar o arquivo.")
                return@launch
            }
            pendingExport = data
            launchExportFile("$baseName.$kind")
        }
    }

    fun writeExport(uri: Uri?) {
        val data = pendingExport
        pendingExport = null
        if (uri == null || data == null) return
        // v7.3: a escrita roda no escopo do processo — trocar de aba ou apagar a tela não corta o arquivo no meio
        val app = context.applicationContext
        val status = onStatusMessage
        TranscriptionJobs.launchIo {
            val ok = runCatching { app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data) } != null }.getOrDefault(false)
            withContext(Dispatchers.Main) { status(if (ok) "Arquivo exportado." else "Falha ao exportar.") }
        }
    }

    fun importSoundFont(uri: Uri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { StudioNativeBridge.importSoundFont(context, uri) }
            result.onSuccess {
                soundFontName = it
                onStatusMessage("SoundFont carregada no sintetizador.")
            }.onFailure { onStatusMessage(it.message ?: "Falha ao carregar a SoundFont") }
        }
    }

    fun restoreDefaultSoundFont() {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { StudioNativeBridge.loadDefaultSoundFont(context) }
            soundFontName = StudioNativeBridge.soundFontName
            onStatusMessage(if (ok) "Timbres padrão (SONiVOX GM) restaurados." else "Falha ao carregar a SoundFont padrão.")
        }
    }

    fun deleteCifra() {
        if (ShowMode.blocks("apagar a cifra")) return
        scope.launch {
            withContext(Dispatchers.IO) { ScoreStorage.deleteCifra(context, songId) }
            cifra = null
            cifraSync = null
            cifraTone = CifraTone()
            showCifra = false
        }
    }

    fun updateCifraTone(tone: CifraTone) {
        if (tone == cifraTone) return
        cifraTone = tone
        // escopo do processo e sempre o valor mais novo: toques seguidos ou sair da aba não perdem nem invertem a gravação
        TranscriptionJobs.launchIo { synchronized(toneLock) { ScoreStorage.saveCifraTone(context, songId, cifraTone) } }
    }

    private val toneLock = Any()

    /** v7.8.5-1: volta a partitura ao que a IA entregou. O Desfazer traz as edições de volta nesta sessão. */
    fun restoreAiOriginal() {
        showRestoreConfirm = false
        val m = meta ?: return
        if (editBusy) return
        editBusy = true
        scope.launch {
            val original = withContext(Dispatchers.IO) { ScoreStorage.readAiOriginal(context, m) }
            val current = scoreBytes
            if (original == null || current == null) {
                onStatusMessage("O original da IA não está mais guardado nesta música.")
            } else if (original.contentEquals(current)) {
                onStatusMessage("A partitura já está igual ao original da IA.")
            } else {
                withContext(Dispatchers.Default) { runCatching { ScoreStorage.parseScore(original) } }.onSuccess { s ->
                    if (!saveEdited(original) { it.forAiOriginal(s.tracks.length.toInt()) }) {
                        onStatusMessage("Não foi possível gravar a partitura restaurada.")
                    } else {
                        pushUndo(current)
                        scoreBytes = original
                        score = s
                        selection = null
                        quickTabRef = null
                        onStatusMessage("Original da IA restaurado. Desfazer (↶) traz as edições de volta.")
                    }
                }.onFailure { onStatusMessage("Não foi possível abrir o original da IA: ${it.message ?: "erro"}") }
            }
            editBusy = false
        }
    }

    private fun pushUndo(bytes: ByteArray) {
        undoStack.add(bytes)
        while (undoStack.size > UNDO_LIMIT) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun deleteScore() {
        showDeleteConfirm = false
        scope.launch {
            val ticket = metaWrites.issue() // gravação de metadados ainda na fila não recria o projeto apagado
            withContext(Dispatchers.IO) { metaWrites.commit(ticket) { ScoreStorage.deleteProject(context, songId) } }
            meta = null
            score = null
            scoreBytes = null
            editing = false
            selection = null
            quickTabRef = null
            undoStack.clear(); redoStack.clear(); barClip = null; noteClip = null
            showCifra = cifra != null
            onStatusMessage("Partitura removida do Estúdio.")
        }
    }

    fun updateMeta(transform: (StudioScoreMeta) -> StudioScoreMeta) {
        val current = meta ?: return
        val next = transform(current)
        if (next == current) return
        meta = next
        val ticket = metaWrites.issue()
        // escopo do processo: sair da aba logo depois do toque não perde a gravação
        TranscriptionJobs.launchIo { metaWrites.commit(ticket) { ScoreStorage.saveMeta(context, next) } }
    }

    /** Fila única do `score.meta.json` desta música: toques rápidos nunca gravam fora de ordem. */
    private val metaWrites = LatestWriteQueue()

    /**
     * Grava a partitura editada e aponta o projeto para ela. [change] parte do `meta` de AGORA, não do que valia quando a
     * edição começou: um ajuste de sincronia ou de volume feito nesse intervalo não é desfeito.
     */
    private suspend fun saveEdited(gp: ByteArray, change: (StudioScoreMeta) -> StudioScoreMeta = { it }): Boolean {
        if (!withContext(Dispatchers.IO) { ScoreStorage.writeEdited(context, songId, gp) }) return false
        val next = change(meta ?: return false).copy(sourceFileName = ScoreStorage.EDITED_FILE)
        meta = next
        val ticket = metaWrites.issue()
        withContext(Dispatchers.IO) { metaWrites.commit(ticket) { ScoreStorage.saveMeta(context, next) } }
        return true
    }

    fun toggleEditFromMenu() {
        editing = !editing
        if (editing) { showCifra = false; openCategory = null; quickTabRef = null }
    }

    // ---------------- sincronia ----------------
    fun nudgeBarOffset(delta: Int) = updateMeta { m ->
        m.copy(barOffset = (m.barOffset + delta).coerceIn(-StudioScoreMeta.BAR_OFFSET_LIMIT, StudioScoreMeta.BAR_OFFSET_LIMIT))
    }
    fun nudgeFineOffset(delta: Int) = updateMeta { m ->
        m.copy(fineOffsetMs = (m.fineOffsetMs + delta).coerceIn(-StudioScoreMeta.FINE_OFFSET_LIMIT_MS, StudioScoreMeta.FINE_OFFSET_LIMIT_MS))
    }
    // V7.5 (S25 G5): volta ao deslocamento de nascença (anacruse −1), não a 0
    fun resetOffsets() = updateMeta { it.withOffsetsReset() }
    fun nudgeVisualOffset(delta: Int) {
        val next = (visualOffsetMs + delta).coerceIn(-StudioPrefs.VISUAL_OFFSET_LIMIT_MS, StudioPrefs.VISUAL_OFFSET_LIMIT_MS)
        visualOffsetMs = next
        StudioPrefs.setVisualOffsetMs(context, next)
    }

    // ---------------- transporte / estudo ----------------
    fun onAudioMode(mode: StudioAudioMode, env: StudioEnv) {
        when {
            mode.usesSynth && !synthReady -> onStatusMessage("Sintetizador indisponível neste aparelho.")
            !mode.usesSynth && !env.hasStageAudio ->
                onStatusMessage("Esta música não tem VS vinculado: use SYNTH ou vincule um VS no Setlist.")
            else -> updateMeta { it.copy(audioMode = mode) }
        }
    }

    fun playPause(env: StudioEnv) {
        val canStart = env.hasStageAudio || silentActive
        val playing = env.isVsPlaying
        when {
            // v7.2.2: count-in de 1 compasso — o VS fica parado no ponto de Play enquanto o clique conta
            !playing && countInOn && canStart -> {
                val payload = env.beatPayload
                val q = StudyTools.quarterSecAt(env.beatGrid?.frames, env.beatGrid?.quarterPos, vsPosNow.toDouble(),
                    (payload?.bpm ?: 120f).toDouble())
                val plan = StudyTools.countInPlan(q, payload?.timeSigNumerator ?: 4, payload?.timeSigDenominator ?: 4, effectiveRate)
                StudioNativeBridge.armCountIn(plan.beats, plan.beatSec)
                countInLeft = plan.beats
                NativeAudioBridge.setVsPlaying(true)
            }
            playing && countInLeft > 0 -> {
                StudioNativeBridge.armCountIn(0, 0.5)
                countInLeft = 0
                NativeAudioBridge.setVsPlaying(false)
            }
            env.hasStageAudio -> env.onToggleVsPlay()
            silentActive -> NativeAudioBridge.setVsPlaying(!playing)
            else -> onStatusMessage("Sem VS vinculado: escolha SYNTH para tocar só a partitura.")
        }
        StageTransportPoller.kick()
    }

    fun toggleLoop() {
        val cur = currentBarIdx(vsPosNow)
        loopState = when (loopState) {
            StudioLoopState.OFF -> {
                loopA = cur
                loopB = cur
                StudioLoopState.A_SET
            }
            StudioLoopState.A_SET -> {
                if (cur >= loopA) loopB = cur
                else { loopB = loopA; loopA = cur }
                StudioLoopState.ACTIVE
            }
            StudioLoopState.ACTIVE -> StudioLoopState.OFF
        }
    }
    fun nudgeLoopStart(delta: Int) { loopA = (loopA + delta).coerceIn(0, loopB) }
    fun nudgeLoopEnd(delta: Int) { loopB = (loopB + delta).coerceIn(loopA, maxOf(loopA, bars.lastIndex)) }

    private fun resetTrainer() {
        trainer = StudyTools.SpeedTrainer(trainerStart, trainerCeil)
        trainerPct = trainer.pct
    }
    fun toggleTrainer() {
        trainerOn = !trainerOn
        resetTrainer()
        if (trainerOn && loopState != StudioLoopState.ACTIVE) onStatusMessage("Speed Trainer: marque o loop A–B para começar.")
    }
    fun nudgeTrainerStart(delta: Int) {
        trainerStart = (trainerStart + delta).coerceIn(StudyTools.SpeedTrainer.MIN_PCT, trainerCeil)
        resetTrainer()
    }
    fun nudgeTrainerCeil(delta: Int) {
        trainerCeil = (trainerCeil + delta).coerceIn(trainerStart, StudyTools.SpeedTrainer.MAX_PCT)
        resetTrainer()
    }
    /** v7.2.2: Speed Trainer — cada volta B → A sobe +5% até o teto. */
    fun onPositionTick(prev: Float, now: Float, playing: Boolean) {
        if (!(trainerRunning && playing && StudyTools.loopWrapped(prev, now, loopSecA, loopSecB))) return
        val t = trainer
        if (!t.atCeiling) {
            trainerPct = t.onLap()
            if (t.atCeiling) onStatusMessage("Speed Trainer: teto de ${t.ceilPct}% alcançado.")
        }
    }

    // ---------------- transcrição / stems (fila única em segundo plano) ----------------
    fun startTranscription(choice: StudioTranscribeChoice, env: StudioEnv) {
        StudioVsGuard.block(env.activeSong.vsTrackId, env.activeVsTrack?.id)?.let { onStatusMessage(it); return }
        if (txState.running || TranscriptionJobs.isRunning) {
            if (TranscriptionJobs.isRunning && TranscriptionJobs.state.value?.songId != songId)
                onStatusMessage("Já existe uma transcrição em andamento em outra música.")
            return
        }
        val request = StudioTranscriber.Request(
            songId = songId,
            // v7.5.1: título completo da faixa (o nome curto do Setlist, ex. "nothing", virava o título do relatório)
            title = TxTitle.full(env.activeSong.title, env.activeVsTrack?.title),
            artist = env.activeSong.artist,
            vsPcmPath = env.vsPcmPath,
            beatMapJson = env.activeVsTrack?.beatMapPayload,
            source = choice.source,
            parts = choice.parts,
            stems = choice.stems,
            accel = choice.accel,
            reuseSeparatedStems = choice.reuseStems,
            neuralGrid = choice.neuralGrid,
            engines = choice.engines,
            muVariant = choice.muVariant,
            soloBars = choice.soloBars,
            calib = calibUi.settings,
            vsTitle = env.activeVsTrack?.title
        )
        txState.reset()
        txState.running = true
        txState.phase = "Preparando…"
        if (!TranscriptionJobs.start(context, request, "Transcrição · ${choice.source.label}")) txState.reset()
    }

    fun generateStems(pack: StudioModelStore.Pack, env: StudioEnv) {
        StudioVsGuard.block(env.activeSong.vsTrackId, env.activeVsTrack?.id)?.let { onStatusMessage(it); return }
        val pcm = env.vsPcmPath ?: return
        // v7.3: gerenciador de processo + ForegroundService; uma tarefa pesada por vez (RAM e calor)
        if (TranscriptionJobs.isRunning || txState.running) {
            onStatusMessage(if (env.stemsGenerating) "A separação já está em andamento." else "Aguarde a transcrição terminar para gerar os stems.")
            return
        }
        stemsError = null
        stemsProgress = 0f
        stemsPhase = "Preparando…"
        if (!TranscriptionJobs.startStems(context, songId, env.activeSong.title, pcm, pack)) onStatusMessage("Já existe um processamento em andamento.")
    }

    /** Progresso/resultado do job em segundo plano desta música (transcrição ou stems). */
    fun onJobState(j: TranscriptionJobs.State) {
        if (j.songId != songId) return
        if (j.kind == TranscriptionJobs.Kind.STEMS) {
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
            return
        }
        // v7.6.5: stems de reprodução publicados ao fim da transcrição (mesma separação) acendem a pílula na hora
        j.stems?.let { r -> if (j.finished && stemsReady == null) { stemsReady = r; stemsMix = StudioStems.Mix.unity(r.names.size) } }
        txState.songId = j.songId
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

    fun setStemsMix(m: StudioStems.Mix, final: Boolean) {
        stemsMix = m
        if (!stemsOn) stemsOn = true
        if (final) StudioStems.saveMix(context, songId, m)
    }

    fun deleteSongStems() {
        abSide = StudyTools.AbSide.OFF
        stemsOn = false
        stemsReady = null
        StudioNativeBridge.stemsClear()
        scope.launch { withContext(Dispatchers.IO) { StudioStems.dir(context, songId).deleteRecursively(); StemCache.deleteSong(context, songId) } }
    }

    fun setSynthVolumeAndSave(v: Float) {
        synthVolume = v
        StudioPrefs.setSynthVolume(context, v)
    }

    // ---------------- edição ----------------
    fun applyEdit(op: (Score) -> StudioEditor.BeatRef?) {
        val bytes = scoreBytes ?: return
        if (meta == null || editBusy) return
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
                pushUndo(bytes)
                scoreBytes = gp
                score = newScore
                if (newRef != null) selection = newRef
                saveEdited(gp)
            }.onFailure { onStatusMessage("Edição não aplicada: ${it.message ?: "erro"}") }
            editBusy = false
        }
    }

    fun restore(from: MutableList<ByteArray>, to: MutableList<ByteArray>) {
        if (editBusy) return
        val target = from.removeLastOrNull() ?: return
        val current = scoreBytes
        if (current == null || meta == null) { from.add(target); return }
        editBusy = true
        scope.launch {
            val parsed = withContext(Dispatchers.Default) { runCatching { ScoreStorage.parseScore(target) } }
            parsed.onSuccess {
                to.add(current)
                scoreBytes = target
                score = it
                saveEdited(target)
            }.onFailure {
                from.add(target)
                onStatusMessage("Não foi possível desfazer: ${it.message ?: "erro"}")
            }
            editBusy = false
        }
    }

    private inline fun onSel(block: (StudioEditor.BeatRef) -> Unit) {
        selectedRef?.let(block)
    }

    /** Ações do painel de edição — leem a seleção e a partitura no momento do toque. */
    val editActions: StudioEditActions by lazy {
        StudioEditActions(
            onPrev = { onSel { r -> score?.let { s -> selection = StudioEditor.step(s, r, -1) } } },
            onNext = { onSel { r -> score?.let { s -> selection = StudioEditor.step(s, r, +1) } } },
            onUndo = { restore(undoStack, redoStack) },
            onRedo = { restore(redoStack, undoStack) },
            onDone = { editing = false },
            onDuration = { v -> onSel { r -> applyEdit { s -> StudioEditor.setDuration(s, r, v); r } } },
            onDot = { onSel { r -> applyEdit { s -> StudioEditor.toggleDot(s, r); r } } },
            onTriplet = { onSel { r -> applyEdit { s -> StudioEditor.toggleTriplet(s, r); r } } },
            onRest = { onSel { r -> applyEdit { s -> StudioEditor.makeRest(s, r); r } } },
            onInsert = { onSel { r -> applyEdit { s -> StudioEditor.insertAfter(s, r) } } },
            onDelete = { onSel { r -> applyEdit { s -> StudioEditor.deleteBeat(s, r) } } },
            onFret = { string, fret -> onSel { r -> applyEdit { s -> StudioEditor.toggleFret(s, r, string, fret); r } } },
            onDrum = { gm -> onSel { r -> applyEdit { s -> StudioEditor.toggleDrum(s, r, gm); r } } },
            onChord = { name -> onSel { r -> applyEdit { s -> StudioEditor.setChord(s, r, name); r } } },
            onLyric = { text -> onSel { r -> applyEdit { s -> lyricAndAdvance(s, r, text) } } },
            onDistributeLyrics = { text -> onSel { r -> applyEdit { s -> StudioEditor.distributeLyrics(s, r, text) } } },
            onCopyBar = { onSel { r -> copyBar(r) } },
            onCopyNote = { onSel { r -> copyNote(r) } },
            onPaste = { onSel { r -> paste(r) } }
        )
    }

    private fun copyBar(r: StudioEditor.BeatRef) {
        val s = score ?: return
        val bytes = scoreBytes ?: return
        runCatching { StudioScoreEditorBars.copy(bytes, s, r) }
            .onSuccess { barClip = it; noteClip = null; onStatusMessage("Compasso ${it.barNumber} copiado. Toque no compasso de destino e em Colar.") }
            .onFailure { onStatusMessage("Não copiado: ${it.message ?: "erro"}") }
    }

    private fun copyNote(r: StudioEditor.BeatRef) {
        val s = score ?: return
        runCatching { StudioNoteClip.copy(s, r) }
            .onSuccess { noteClip = it; barClip = null; onStatusMessage("Copiado: ${it.label}. Toque na batida de destino e em Colar.") }
            .onFailure { onStatusMessage("Não copiado: ${it.message ?: "erro"}") }
    }

    private fun paste(r: StudioEditor.BeatRef) {
        val note = noteClip
        val bar = barClip
        if (note != null) applyEdit { s -> StudioNoteClip.paste(s, r, note); r }
        else if (bar != null) applyEdit { s -> StudioScoreEditorBars.paste(s, r, bar) }
    }

    /** Grava a sílaba e avança para a próxima batida com nota. */
    private fun lyricAndAdvance(s: Score, r: StudioEditor.BeatRef, text: String): StudioEditor.BeatRef {
        StudioEditor.setLyric(s, r, text)
        var next = StudioEditor.step(s, r, 1)
        var guard = 0
        while (guard++ < 64 && next != r && (StudioEditor.beatAt(s, next)?.notes?.length ?: 0.0) <= 0.0) {
            val n2 = StudioEditor.step(s, next, 1)
            if (n2 == next) break
            next = n2
        }
        return next
    }

    /** Toque numa batida do alphaTab: seleciona (edição) ou abre o editor rápido da TAB (v7.2.2). */
    val onBeatTapped: (Beat) -> Unit = { beat -> beatTapped(beat) }

    private fun beatTapped(beat: Beat) {
        val s = score ?: return
        val ref = StudioEditor.refOf(beat)
        val dt = displayedTrack
        if (editing) {
            if (ref.track == dt) selection = ref
        } else if (quickTabOn && ref.track == dt && !StudioEditor.isPercussion(s, dt) &&
            StudioEditor.fingeringsAt(s, ref).isNotEmpty()) {
            quickTabRef = ref
        } else if (ref.track == dt) {
            // v7.8e: com a música parada, o toque também escolhe a batida para a barra Copiar | Colar | Desfazer
            selection = ref
        }
    }

    // ---------------- Central de Faixas & Mixer ----------------
    fun centralUi(env: StudioEnv, s: Score, tracks: List<CentralTrack>, packs: List<StudioModelStore.Pack>): StudioCentralUi {
        val ready = stemsReady
        val m = meta
        return StudioCentralUi(
            tracks = tracks, displayed = displayedTrack, playing = env.isVsPlaying, viewModes = viewModes, viewMode = viewMode,
            percussion = StudioEditor.isPercussion(s, displayedTrack), quickTabOn = quickTabOn,
            audioMode = m?.audioMode ?: StudioAudioMode.SYNTH, synthVolume = synthVolume,
            soundFontName = soundFontName, stemNames = ready?.names, stemsMix = if (ready != null) stemsMix else null,
            stemsOn = stemsOn, stemsGenerating = env.stemsGenerating, stemsProgress = stemsProgress, stemsPhase = stemsPhase,
            stemsError = stemsError, packs = packs, canSeparate = env.hasStageAudio && env.vsPcmPath != null
        )
    }

    fun selectTrack(idx: Int) {
        if (idx == displayedTrack) return
        selection = null
        quickTabRef = null
        updateMeta { it.copy(displayedTrackIndex = idx) }
    }

    fun setViewMode(v: StudioViewMode) {
        when (v) {
            StudioViewMode.CIFRA -> { showCifra = true; editing = false }
            else -> { showCifra = false; staveMode = v }
        }
    }

    fun setTrackVolume(idx: Int, v: Float, final: Boolean, throttle: FaderThrottle) {
        // arrasto: ganho direto no synth (o fader já limita a 40 ms); soltar: salva na partitura
        if (final) {
            updateMeta { m -> m.copy(trackVolumes = m.trackVolumes + (idx to v)) }
            return
        }
        val s = score ?: return
        val m = meta ?: return
        if (throttle.shouldSend(SystemClock.uptimeMillis())) {
            StudioNativeBridge.setChannelGains(studioChannelGains(s, m.copy(trackVolumes = m.trackVolumes + (idx to v))))
        }
    }

    fun toggleTrackMute(idx: Int) = updateMeta { m ->
        m.copy(mutedTracks = if (idx in m.mutedTracks) m.mutedTracks - idx else m.mutedTracks + idx)
    }
    fun toggleTrackSolo(idx: Int) = updateMeta { m ->
        m.copy(soloTracks = if (idx in m.soloTracks) m.soloTracks - idx else m.soloTracks + idx)
    }

    fun centralActions(env: StudioEnv, throttle: FaderThrottle): StudioCentralActions = StudioCentralActions(
        onSelectTrack = { selectTrack(it) },
        onViewMode = { setViewMode(it) },
        onQuickTab = { quickTabOn = !quickTabOn; if (!quickTabOn) quickTabRef = null },
        onTrackVolume = { idx, v, final -> setTrackVolume(idx, v, final, throttle) },
        onTrackMute = { toggleTrackMute(it) },
        onTrackSolo = { toggleTrackSolo(it) },
        onSynthVolume = { setSynthVolumeAndSave(it) },
        onStemsMix = { m, final -> setStemsMix(m, final) },
        onStemsOn = { stemsOn = it },
        onSeparate = { generateStems(it, env) },
        onCancelSeparate = { TranscriptionJobs.cancel() },
        onOpenSoundFonts = { showSoundFontBank = true },
        onDismiss = { showTrackSheet = false },
        onAddTrack = { addManualTrack(it) },
        onDeleteTrack = { deleteManualTrack(it) }
    )

    // ---------------- v7.3: + Nova Pista ----------------
    /** Pista manual vazia nos compassos atuais: salva no .gp e abre o editor de TAB na 1ª batida dela. */
    fun addManualTrack(kind: StudioNewTrack.Kind) = editTracks(
        op = { s -> StudioNewTrack.add(s, kind) },
        metaOp = { m, idx -> m.copy(manualTracks = m.manualTracks + idx, displayedTrackIndex = idx) },
        after = { idx ->
            showTrackSheet = false
            showCifra = false
            openCategory = null
            quickTabRef = null
            editing = true
            selection = StudioEditor.BeatRef(track = idx, bar = 0, beat = 0)
            onStatusMessage("Nova pista: ${kind.label}. Toque nas batidas para escrever as notas.")
        }
    )

    /** Exclui uma pista criada pelo "+ Nova Pista" (a partitura fica com pelo menos 1 pista). */
    fun deleteManualTrack(index: Int) {
        val m = meta ?: return
        if (index !in m.manualTracks || ShowMode.blocks("excluir uma pista")) return
        editTracks(
            op = { s -> if (StudioNewTrack.remove(s, index)) index else null },
            metaOp = { mm, idx -> StudioNewTrack.metaAfterRemove(mm, idx) },
            after = {
                selection = null
                quickTabRef = null
                onStatusMessage("Pista removida.")
            }
        )
    }

    /** Edição de pistas (como [applyEdit], com o mixer/visor ajustados no mesmo passo e Desfazer). */
    private fun editTracks(op: (Score) -> Int?, metaOp: (StudioScoreMeta, Int) -> StudioScoreMeta, after: (Int) -> Unit) {
        val bytes = scoreBytes ?: return
        if (meta == null || editBusy) return
        editBusy = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    var idx: Int? = null
                    val (gp, newScore) = StudioEditor.edit(bytes) { copy -> idx = op(copy) }
                    Triple(gp, newScore, idx)
                }
            }
            result.onSuccess { (gp, newScore, idx) ->
                if (idx == null) {
                    onStatusMessage("Não foi possível mudar as pistas.")
                } else {
                    pushUndo(bytes)
                    scoreBytes = gp
                    score = newScore
                    saveEdited(gp) { metaOp(it, idx) }
                    after(idx)
                }
            }.onFailure { onStatusMessage("Pista não alterada: ${it.message ?: "erro"}") }
            editBusy = false
        }
    }
}

/**
 * v7.6.7 — isolamento entre músicas no Estúdio. Tudo do Estúdio (partitura, relatório, cache da transcrição, stems)
 * fica na pasta da MÚSICA do Setlist. O VS escolhido direto na biblioteca do Palco ("override", sem vínculo) tocava
 * no lugar do VS da música e era transcrito/separado como se fosse dela: *When the Lights Are Down* saiu com as
 * contagens exatas de *Abandoned* (MuScriptor 1895, ADTOF 289, Transkun 1021, RMVPE 322 — motores determinísticos
 * sobre o MESMO áudio). Agora transcrição e stems só rodam com o VS vinculado à música, e o relatório abre com a
 * identidade do áudio transcrito.
 */
internal object StudioVsGuard {
    /** Mensagem de bloqueio (null = liberado): o VS ativo precisa ser o vinculado à música. */
    fun block(songVsTrackId: String?, activeVsTrackId: String?): String? = when {
        activeVsTrackId == null -> null
        songVsTrackId == null -> "Este VS foi escolhido na biblioteca do Palco e não está vinculado a esta música. " +
            "Vincule-o à música (Setlist → Vincular VS) antes de transcrever ou separar."
        activeVsTrackId != songVsTrackId -> "O VS tocando no Palco não é o vinculado a esta música. Volte ao VS da música " +
            "(ou vincule este) antes de transcrever ou separar — senão o resultado de outra faixa seria salvo aqui."
        else -> null
    }

    /** Primeira linha do relatório: qual áudio foi de fato transcrito (nome + duração + impressão digital). */
    fun reportLine(vsTitle: String?, vsPcmPath: String?): String {
        val f = vsPcmPath?.let { java.io.File(it) }?.takeIf { it.isFile } ?: return "VS transcrito: nenhum (fonte sem VS)."
        val sec = f.length() / 4 / 48_000.0
        val fp = runCatching { VsTrackFingerprint.compute(f) }.getOrNull() ?: "?"
        // V7.5: aparelho/interface/mesa do cadastro universal na mesma linha (nunca nomes genéricos)
        return identity(vsTitle ?: f.name, sec, fp) + StageRegistry.reportEquipment()
    }

    fun identity(title: String, seconds: Double, fingerprint: String): String =
        String.format(java.util.Locale.US, "VS transcrito: %s · %d:%02d · %s", title, (seconds / 60).toInt(),
            (seconds % 60).toInt(), fingerprint)
}
