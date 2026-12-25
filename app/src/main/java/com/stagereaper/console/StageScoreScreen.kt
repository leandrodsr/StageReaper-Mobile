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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.key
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
internal const val UNDO_LIMIT = 40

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

// v7.4 (alphaTab 1.8): staveProfile ficou "deprecated" mas segue valendo no ScoreLayout — mesma tela aprovada da Aba 1
@Suppress("DEPRECATION")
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

internal fun trackOf(score: Score?, index: Int): Track? {
    val s = score ?: return null
    val count = s.tracks.length.toInt()
    if (count <= 0) return null
    return s.tracks[index.coerceIn(0, count - 1)]
}

/** Lê o estado da batida selecionada para o painel de edição. */
internal fun beatInfoOf(score: Score, ref: StudioEditor.BeatRef): StudioBeatInfo? {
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
    StageKeepScreen(isVsPlaying, ScreenOwners.ESTUDIO)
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
    // v7.3: estado da sessão (sobrevive à troca de música) e da música em classes próprias — o corpo deste método
    // passou de 272 registradores (VerifyError no S25) para um despachante curto; o CI mede com o dexdump.
    val session = remember { StudioSession(context) }
    LaunchedEffect(Unit) {
        // V7.7.3: marcos de tempo da carga (logcat "AlphaTabPerf"); o SoundFont roda em paralelo, fora da UI thread
        AlphaTabPerf.start()
        ScoreCache.register(context)
        session.synthReady = withContext(Dispatchers.IO) { StudioNativeBridge.ensureReady(context) }
        session.soundFontName = StudioNativeBridge.soundFontName
        AlphaTabPerf.mark(AlphaTabPerf.SOUNDFONT, "${session.soundFontName} ok=${session.synthReady}")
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
    val model = remember(songId) { StudioSongModel(session, songId, context, scope) }
    model.onStatusMessage = onStatusMessage
    model.vsPosNow = vsPosSec
    val vsFilePath = activeVsTrack?.filePath
    val vsPcmPath = remember(vsFilePath) { vsFilePath?.takeIf { java.io.File(it).isFile } }
    model.bindStemsSource(vsPcmPath)
    StudioLaunchers(model)
    val env = rememberStudioEnv(
        model, activeSong, activeVsTrack, hasStageAudio, isVsPlaying, vsDurSec, onToggleVsPlay, onApplyStemBeatMap,
        studioLayout, stageWindow, vsPcmPath
    )
    StudioSongEffects(model, env)
    StudioBody(model, env, vsPosSec)
}

/**
 * Visor alphaTab embutido. Alimentado a cada quadro de tela pela posição REAL do motor (frame do VS na
 * linha do tempo original, descontada a latência de saída enquanto toca). O alphaTab converte essa posição em
 * compasso/batida pelos sync points.
 */
@Composable
internal fun AlphaTabScoreView(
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
    // v7.4: troca de pista que deixou a tela vazia recria a view (o mesmo caminho de sair da aba e voltar)
    // V7.5 (S25): a vigia de tela vazia vale para QUALQUER renderização (não só troca de pista) e avisa se não recuperar
    var remount by remember { mutableIntStateOf(0) }
    var blankNotice by remember { mutableStateOf(false) }
    val rescue = remember { ScoreRescue(ScoreBlankWatch()) }
    rescue.onRemount = { remount++ }
    rescue.onNotice = { blankNotice = true }
    var rendered by remember { mutableStateOf(false) }
    rescue.onRendered = { rendered = true }
    Box(modifier) {
        key(remount) {
            AlphaTabScoreViewBody(Modifier.fillMaxSize(), score, trackIndex, landscape, staveMode, scale, vsDurSec, isVsPlaying,
                syncRevision, playbackSpeed, visualOffsetMs, editing, onBeatTapped, rescue)
        }
        if (!rendered) ScoreLoadingHint(Modifier.align(Alignment.TopCenter))
        if (blankNotice) ScoreBlankNotice(Modifier.align(Alignment.Center)) {
            blankNotice = false
            rescue.watch.userRetry()
            remount++
        }
    }
}

/** V7.5 (S25): ações da vigia de tela vazia (sobrevive à recriação da view). */
internal class ScoreRescue(val watch: ScoreBlankWatch) {
    var onRemount: () -> Unit = {}
    var onNotice: () -> Unit = {}
    /** V7.7.3: 1ª renderização pronta (tira o "Carregando partitura…"). */
    var onRendered: () -> Unit = {}
}

/** V7.7.3: aviso discreto enquanto o alphaTab desenha a 1ª vez (no lugar da tela vazia). */
@Composable
internal fun ScoreLoadingHint(modifier: Modifier) {
    androidx.compose.foundation.layout.Column(modifier.padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(AlphaTabPerf.LOADING_TEXT, color = TextSecondary, fontSize = 12.sp)
        androidx.compose.material3.LinearProgressIndicator(
            Modifier.padding(top = 6.dp).width(120.dp).height(2.dp), color = AccentCyan, trackColor = CockpitTone.Future
        )
    }
}

/** V7.5 (S25): a partitura não desenhou nem recriando a view — aviso visível no lugar da tela preta muda. */
@Composable
private fun ScoreBlankNotice(modifier: Modifier, onRetry: () -> Unit) {
    Surface(modifier.padding(16.dp).clickable(onClick = onRetry), color = CardDark, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, AccentAmber)) {
        Text("A partitura não desenhou nesta tela (o visor ficou vazio). Toque para recarregar — a pista, a posição e a " +
            "sincronia continuam as mesmas.", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
    }
}

/** V7.5 (S25): a cada 2 s com a partitura pronta, confere se o visor está vazio e aplica a ação da [ScoreBlankWatch]. */
@Composable
private fun ScoreBlankEffect(atView: AlphaTabView?, guard: AlphaTabGuard, bg: Int, rescue: ScoreRescue) {
    LaunchedEffect(atView) {
        val view = atView ?: return@LaunchedEffect
        while (isActive) {
            kotlinx.coroutines.delay(ScoreBlankWatch.CHECK_MS)
            if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) continue
            val ready = guard.gate.canControlPlayer
            val blank = ready && ScoreSurfaceKick.looksBlank(view, bg)
            when (rescue.watch.onCheck(ready, blank)) {
                ScoreBlankWatch.Action.KICK -> ScoreSurfaceKick.kick(view)
                ScoreBlankWatch.Action.REMOUNT -> { rescue.onRemount(); return@LaunchedEffect }
                ScoreBlankWatch.Action.NOTICE -> rescue.onNotice()
                ScoreBlankWatch.Action.NONE -> Unit
            }
        }
    }
}

@Composable
private fun AlphaTabScoreViewBody(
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
    onBeatTapped: (Beat) -> Unit,
    rescue: ScoreRescue
) {
    val watch = remember { TrackSwitchWatch() }
    val currentVisualOffset by rememberUpdatedState(visualOffsetMs)
    val currentSpeed by rememberUpdatedState(playbackSpeed)
    val currentEditing by rememberUpdatedState(editing)
    val currentOnBeat by rememberUpdatedState(onBeatTapped)
    var container by remember { mutableStateOf<TouchStampFrameLayout?>(null) }
    var atView by remember { mutableStateOf<AlphaTabView?>(null) }
    // Conta os "player pronto" do alphaTab: o espelho do Play é reaplicado quando a partitura termina de carregar
    var playerReadyCount by remember { mutableIntStateOf(0) }
    // v7.3: trava de ciclo de vida (renderização em voo × cursor) e geração "pronta" que reaplica Play/sync/velocidade
    val guard = remember { AlphaTabGuard() }
    var readyGen by remember { mutableIntStateOf(0) }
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
                StageTransportPoller.kick()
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
                AlphaTabPerf.mark(AlphaTabPerf.CREATE_VIEW, "AlphaTabView nativa")
                view.api.playerReady.on { playerReadyCount++; AlphaTabPerf.mark(AlphaTabPerf.READY) }
                view.api.renderFinished.on { _ -> frame.post { frame.unfreeze() } }
                view.api.renderStarted.on { _ -> guard.onRenderStarted(view, frame) }
                view.api.postRenderFinished.on {
                    frame.post { AlphaTabPerf.mark(AlphaTabPerf.RENDERED); rescue.onRendered() }
                    guard.onPostRenderFinished(view, frame) {
                        readyGen++
                        watch.onRendered()?.let { gen -> trackSwitchRescue(view, frame, watch, gen, bgColor) { rescue.onRemount() } }
                    }
                }
                view.api.beatMouseDown.on { beat -> frame.post { currentOnBeat(beat) } }
                container = frame
                atView = view
            }
        },
        onRelease = { frame ->
            // v7.3: pausa e trava o cursor ANTES do destroy da AlphaTabView (tarefas na fila ficam inofensivas)
            guard.release(atView)
            frame.unfreeze()
        }
    )

    ScoreBlankEffect(atView, guard, bgColor, rescue)

    // Orientação: só as configurações de layout mudam
    LaunchedEffect(atView, landscape, staveMode, scale) {
        val view = atView ?: return@LaunchedEffect
        guard.beforeReload(view)
        runCatching { view.settings = buildAlphaTabSettings(landscape, staveMode, scale) }
            .onFailure { guard.loadFailed(view, container ?: view) { readyGen++ } }
        guard.applyCursorPolicy(view)
    }

    // Partitura ou faixa nova: congela a imagem atual e redesenha já (renderTracks), sem passar por tela preta
    LaunchedEffect(atView, score, trackIndex) {
        val view = atView ?: return@LaunchedEffect
        val frame = container ?: return@LaunchedEffect
        val track = trackOf(score, trackIndex) ?: return@LaunchedEffect
        frame.freeze(view)
        guard.beforeReload(view)
        watch.onTracksRequested()
        runCatching { view.tracks = listOf(track) }
            .onFailure { frame.unfreeze(); guard.loadFailed(view, frame) { readyGen++ } }
    }

    // Sync points novos (deslocamento/grade) entram sem re-render
    LaunchedEffect(atView, syncRevision, readyGen) {
        val view = atView ?: return@LaunchedEffect
        if (!guard.gate.canControlPlayer) return@LaunchedEffect
        runCatching { view.api.updateSyncPoints() }
    }

    // Velocidade de estudo: o alphaTab recebe o tempo do VS (mídia) e só usa a velocidade para animar o cursor
    LaunchedEffect(atView, playbackSpeed, playerReadyCount, readyGen) {
        val view = atView ?: return@LaunchedEffect
        if (!guard.gate.canControlPlayer) return@LaunchedEffect
        runCatching { view.api.playbackSpeed = playbackSpeed }
    }

    // Espelha Play/Pause do motor (cursor animado entre as batidas enquanto toca)
    LaunchedEffect(atView, isVsPlaying, score, trackIndex, playerReadyCount, readyGen) {
        val view = atView ?: return@LaunchedEffect
        if (!isVsPlaying) {
            runCatching { view.api.pause() }
            return@LaunchedEffect
        }
        // v7.3: play() só com a partitura pronta (readyGen reaplica quando a renderização termina)
        if (guard.gate.canControlPlayer) runCatching { view.api.play() }
    }

    // Relógio: a cada quadro de tela, posição real do VS -> alphaTab
    LaunchedEffect(atView) {
        val view = atView ?: return@LaunchedEffect
        var lastSentMs = Double.NaN
        var outLatencyMs = 0.0
        var lastLatencyQueryNs = 0L
        var prevFrameNs = 0L
        var frameIntervalMs = 16.7
        val smoother = PlayheadSmoother()
        while (isActive) {
            val frameNs = withFrameNanos { it }
            if (prevFrameNs != 0L) {
                val dt = (frameNs - prevFrameNs) / 1_000_000.0
                // Média móvel do intervalo de quadro (120 Hz no S25 ≈ 8,3 ms); ignora pausas da tela
                if (dt in 4.0..34.0) frameIntervalMs += (dt - frameIntervalMs) * 0.1
            }
            prevFrameNs = frameNs
            // v7.3: nada de posição para o cursor com renderização em voo ou view desmontada
            val host = container
            if (host != null) guard.tick(view, host) { readyGen++ }
            if (!guard.gate.canFeedCursor) {
                lastSentMs = Double.NaN   // ao liberar, a posição atual é reenviada mesmo parado
                continue
            }
            val output = runCatching { view.api.player?.output as? IExternalMediaSynthOutput }.getOrNull()
                ?: continue
            if (output.handler !== handler) output.handler = handler
            if (frameNs - lastLatencyQueryNs > 500_000_000L) {
                lastLatencyQueryNs = frameNs
                val lat = NativeAudioBridge.getAudioClockInfo().outputLatencyMs.toDouble()
                outLatencyMs = if (lat.isFinite()) lat.coerceIn(0.0, 500.0) else 0.0
            }
            val playing = NativeAudioBridge.isVsPlaying()
            // v7.5: sem os degraus do bloco do callback (o cursor tremia até 1 bloco); deriva zero (preso ao motor)
            val rawMs = smoother.update(NativeAudioBridge.getVsPositionSec().toDouble() * 1000.0, frameNs, playing,
                currentSpeed.coerceIn(0.25, 2.0))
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

/** v7.4: depois da renderização de uma troca de pista — reavalia a área visível já; se seguir vazia, recria a view. */
private fun trackSwitchRescue(view: AlphaTabView, frame: View, watch: TrackSwitchWatch, gen: Int, bg: Int, remount: () -> Unit) {
    frame.post { if (view.isAttachedToWindow) ScoreSurfaceKick.kick(view) }
    frame.postDelayed({
        if (view.isAttachedToWindow && watch.shouldRemount(gen, ScoreSurfaceKick.looksBlank(view, bg))) remount()
    }, ScoreSurfaceKick.CHECK_DELAY_MS)
}

