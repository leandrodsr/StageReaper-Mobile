package com.stagereaper.console

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File
import java.io.RandomAccessFile
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

// ============================================================================
// PALETA DE CORES & TEMA COMPARTILHADO DO CONSOLE
// ============================================================================

// Etapa 5.2: as cores vêm da skin ativa (StageSkins.kt). Os nomes continuam os mesmos em todo o app;
// ler a cor dentro de um Composable faz a tela recompor quando a skin muda.
internal val BgDark: Color get() = StageSkinState.palette.bgDark
internal val CardDark: Color get() = StageSkinState.palette.cardDark
internal val CardElevated: Color get() = StageSkinState.palette.cardElevated
internal val AccentCyan: Color get() = StageSkinState.palette.accentCyan
internal val AccentGreen: Color get() = StageSkinState.palette.accentGreen
internal val AccentAmber: Color get() = StageSkinState.palette.accentAmber
internal val AccentRed: Color get() = StageSkinState.palette.accentRed
internal val TextPrimary: Color get() = StageSkinState.palette.textPrimary
internal val TextSecondary: Color get() = StageSkinState.palette.textSecondary
internal val BorderSubtle: Color get() = StageSkinState.palette.borderSubtle

// ============================================================================
// HELPERS COMPARTILHADOS DE ROTEAMENTO, SPOTIFY, SIMILARIDADE E WAV
// ============================================================================

internal fun isSpotifyCollectionUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim().lowercase(Locale.US)
    return trimmed.contains("/playlist/") ||
            trimmed.contains("/album/") ||
            trimmed.startsWith("spotify:playlist:") ||
            trimmed.startsWith("spotify:album:") ||
            trimmed.contains("spotify.link") ||
            trimmed.contains("spoti.fi")
}

internal fun openSpotifyInApp(context: Context, rawUrl: String) {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return
    val nativeUri = StageStudioExtensions.toSpotifyNativeUri(trimmed)
    if (nativeUri != null) {
        try {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(nativeUri)).apply {
                setPackage("com.spotify.music")
            }
            context.startActivity(appIntent)
            return
        } catch (_: Exception) {
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(nativeUri)))
            return
        } catch (_: Exception) {
        }
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
    } catch (_: Exception) {
    }
}

internal fun routeShortLabel(mode: Int): String = when (mode) {
    NativeAudioBridge.ROUTE_L -> "L"
    NativeAudioBridge.ROUTE_R -> "R"
    NativeAudioBridge.ROUTE_LR -> "L+R"
    else -> "Mudo"
}

internal fun autoSyncBandShortLabel(mode: Int): String = when (mode) {
    1 -> "Graves"
    2 -> "Médios"
    3 -> "Agudos"
    else -> "Full"
}

private fun normalizeMatchToken(raw: String): String {
    val noExtension = raw.substringBeforeLast('.')
    val decomposed = Normalizer.normalize(noExtension, Normalizer.Form.NFD)
    val ascii = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    return ascii
        .lowercase(Locale.US)
        .replace(Regex("\\b(vs|click|playback|backing|track|guia|ensaio|ao vivo|live|oficial|official)\\b"), " ")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}

internal fun computeTitleSimilarity(aRaw: String, bRaw: String): Float {
    val a = normalizeMatchToken(aRaw)
    val b = normalizeMatchToken(bRaw)
    if (a.isBlank() || b.isBlank()) return 0f
    if (a == b) return 1f
    if (a.length >= 4 && b.contains(a)) return 0.92f
    if (b.length >= 4 && a.contains(b)) return 0.92f

    val maxLen = maxOf(a.length, b.length)
    val prev = IntArray(b.length + 1) { it }
    val curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
        curr[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(
                curr[j - 1] + 1,
                prev[j] + 1,
                prev[j - 1] + cost
            )
        }
        for (j in 0..b.length) prev[j] = curr[j]
    }
    return (1f - (prev[b.length].toFloat() / maxLen.toFloat())).coerceIn(0f, 1f)
}

internal fun estimateWavDurationMs(file: File): Int {
    if (!file.exists() || file.length() <= 44L) return 0
    return try {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(44)
            if (raf.read(header) < 44) return 0
            val byteRate = ((header[31].toInt() and 0xFF) shl 24) or
                ((header[30].toInt() and 0xFF) shl 16) or
                ((header[29].toInt() and 0xFF) shl 8) or
                (header[28].toInt() and 0xFF)
            val dataBytes = (file.length() - 44L).coerceAtLeast(0L)
            if (byteRate > 0) ((dataBytes * 1000L) / byteRate.toLong()).toInt() else 0
        }
    } catch (_: Exception) {
        0
    }
}

// ============================================================================
// ABA 0: PALCO (METRÔNOMO, VS E KARAOKÊ) — V7.7: a referência do Spotify foi para o Setlist
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun PalcoTab(
    isLandscape: Boolean,
    activeBand: BandProfile?,
    activeSong: SetlistSong?,
    activeVsTrack: VsTrackItem?,
    activeStageAudioTitle: String?,
    hasStageAudio: Boolean,
    vsLibrary: List<VsTrackItem>,
    syncLinkEnabled: Boolean,
    autoSyncBpmEnabled: Boolean,
    detectedBpm: Float,
    detectedBeatCounter: Int,
    isMetronomePlaying: Boolean,
    bpm: Float,
    timeSigNum: Int,
    timeSigDen: Int,
    accentFirstBeat: Boolean,
    currentBeat: Int,
    clickVolume: Float,
    clickRouting: Int,
    isVsPlaying: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    vsVolume: Float,
    vsRouting: Int,
    vsRate: Float,
    countInEnabled: Boolean,
    countInRemaining: Int,
    loopEnabled: Boolean,
    loopStartSec: Float,
    loopEndSec: Float,
    onToggleAutoSyncBpm: () -> Unit,
    onToggleSyncLink: () -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleAccentFirstBeat: () -> Unit,
    onChangeBpm: (Float) -> Unit,
    // Trava manual imediata (TAP já no 1º toque): desliga o Auto-Sync antes de haver BPM calculado.
    onManualTempoLock: () -> Unit = {},
    onChangeTimeSig: (Int, Int) -> Unit,
    onChangeClickVolume: (Float) -> Unit,
    onChangeClickRouting: (Int) -> Unit,
    onToggleVsPlay: () -> Unit,
    onSeekVs: (Float) -> Unit,
    onNotifyNoVsForLyricJump: () -> Unit,
    onToggleCountIn: () -> Unit,
    onToggleLoop: () -> Unit,
    onChangeVsRouting: (Int) -> Unit,
    onChangeVsRate: (Float) -> Unit,
    onChangeVsVolume: (Float) -> Unit,
    onImportVs: () -> Unit,
    onSelectVsFromLibrary: (VsTrackItem) -> Unit,
    onRenameVsTrack: (String, String) -> Unit,
    onDeleteVsTrack: (VsTrackItem) -> Unit,
    onGoToSetlist: () -> Unit,
    clickSubdivision: Int = 1,
    autoSyncBandMode: Int = 0,
    onChangeClickSubdivision: (Int) -> Unit = {},
    onChangeAutoSyncBandMode: (Int) -> Unit = {},
    // Etapa 3: revisão do mapa do VS (candidatos de BPM + Tempo 1). Opcionais para não quebrar chamadas antigas.
    beatMapReview: BeatMapReviewUiState? = null,
    // v7.5: candidato, BPM digitado, Fixo × Variável e compasso (revisão manual soberana)
    onMapEdit: (StageMapEdit) -> Unit = {},
    onSaveBeatMapDownbeat: (Long) -> Unit = {},
    onResetBeatMapToAuto: () -> Unit = {}
) {
    // V7.5: o arranjo (Modo A / B / C) sai do espaço real que o Palco recebe — PalcoAdaptiveLayout.kt. A assinatura do
    // PalcoTab fica igual (isLandscape incluso) para o StageReaperApp não mudar no DEX.
    // (dex-guard: chamada plana, na mesma ordem da v7.6.8 — construtores aninhados levavam o PalcoTab a 162 registradores)
    PalcoAdaptiveScreen(
        MetronomeUi(
            autoSync = autoSyncBpmEnabled, detectedBpm = detectedBpm, detectedBeatCounter = detectedBeatCounter,
            playing = isMetronomePlaying, bpm = bpm, timeSigNum = timeSigNum, timeSigDen = timeSigDen,
            accentFirstBeat = accentFirstBeat, currentBeat = currentBeat, clickVolume = clickVolume, clickRouting = clickRouting,
            clickSubdivision = clickSubdivision.coerceIn(1, 4), autoSyncBandMode = autoSyncBandMode.coerceIn(0, 3), vsPlaying = isVsPlaying
        ),
        MetronomeActions(
            onToggleAutoSync = onToggleAutoSyncBpm, onToggleMetronome = onToggleMetronome, onToggleAccent = onToggleAccentFirstBeat,
            onChangeBpm = onChangeBpm, onManualLock = onManualTempoLock, onChangeTimeSig = onChangeTimeSig,
            onChangeClickVolume = onChangeClickVolume, onChangeClickRouting = onChangeClickRouting,
            onChangeClickSubdivision = onChangeClickSubdivision, onChangeAutoSyncBand = onChangeAutoSyncBandMode
        ),
        PalcoVsUi(
            activeVsTrack, activeStageAudioTitle, hasStageAudio, vsLibrary, isVsPlaying, vsPosSec, vsDurSec, vsVolume, vsRouting,
            vsRate, countInEnabled, countInRemaining, loopEnabled, loopStartSec, loopEndSec, syncLinkEnabled, beatMapReview
        ),
        PalcoVsActions(
            onToggleVsPlay, onSeekVs, onToggleCountIn, onToggleLoop, onChangeVsRouting, onChangeVsRate, onChangeVsVolume, onImportVs,
            onSelectVsFromLibrary, onRenameVsTrack, onDeleteVsTrack, onToggleSyncLink, onMapEdit, onSaveBeatMapDownbeat, onResetBeatMapToAuto
        ),
        PalcoSongUi(activeBand, activeSong, onGoToSetlist,
            onNotifyNoVsForLyricJump)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClickSubdivisionSubmenuBox(
    selectedSubdivision: Int,
    onSelectSubdivision: (Int) -> Unit
) {
    val options = listOf(
        1 to "1x (Semínima)",
        2 to "2x (Colcheia)",
        3 to "3x (Tercina)",
        4 to "4x (Semicolcheia)"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B1115))
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Subdivisão do Click", color = AccentAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (sub, label) ->
                val selected = selectedSubdivision == sub
                Surface(
                    onClick = { onSelectSubdivision(sub) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentAmber else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentAmber else BorderSubtle)
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutoSyncBandSubmenuBox(
    selectedBand: Int,
    onSelectBand: (Int) -> Unit
) {
    val bands = listOf(
        0 to "Full (Espectro Total)",
        1 to "Graves (40–150 Hz)",
        2 to "Médios (250 Hz–1.5 kHz)",
        3 to "Agudos (3–8 kHz)"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B1115))
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Filtro de Frequência do Auto-Sync", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            bands.forEach { (mode, label) ->
                val selected = selectedBand == mode
                Surface(
                    onClick = { onSelectBand(mode) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentCyan else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimeSignatureSubmenuBox(
    timeSigNum: Int,
    timeSigDen: Int,
    onSelect: (Int, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B1115))
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Compassos Simples", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 7 to 4).forEach { (n, d) ->
                val selected = timeSigNum == n && timeSigDen == d
                Surface(
                    onClick = { onSelect(n, d) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentCyan else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                ) {
                    Text(
                        text = "$n/$d",
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Text("Compassos Compostos & Ímpares", color = AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(6 to 8, 9 to 8, 12 to 8, 5 to 8, 7 to 8).forEach { (n, d) ->
                val selected = timeSigNum == n && timeSigDen == d
                Surface(
                    onClick = { onSelect(n, d) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentGreen else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                ) {
                    Text(
                        text = "$n/$d",
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// COMPONENTES REUTILIZÁVEIS DE INTERFACE (COMPARTILHADOS NO PACOTE)
// ============================================================================

@Composable
internal fun rememberDebouncedAction(cooldownMs: Long = 350L, onClick: () -> Unit): () -> Unit {
    val latestOnClick by rememberUpdatedState(onClick)
    var lastClickMs by remember { mutableLongStateOf(0L) }
    return remember(cooldownMs) {
        {
            val now = System.currentTimeMillis()
            if (now - lastClickMs >= cooldownMs) {
                lastClickMs = now
                latestOnClick()
            }
        }
    }
}

@Composable
internal fun ConsoleCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = stageShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            content = content
        )
    }
}

@Composable
internal fun SubmenuPill(
    text: String,
    active: Boolean,
    activeColor: Color,
    showArrow: Boolean = false,
    onClick: () -> Unit
) {
    // Etapa 4 (UI): cor e seta animadas para o estado aberto/fechado ficar claro ao toque.
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.22f) else CardElevated,
        animationSpec = tween(180),
        label = "pill_bg"
    )
    val stroke by animateColorAsState(
        targetValue = if (active) activeColor else BorderSubtle,
        animationSpec = tween(180),
        label = "pill_border"
    )
    // v7.2.3: seta gira 180° em 160 ms (0 ms se o sistema pediu menos animação); borda mais grossa quando aberto
    val animMs = StageUi.animMs(StageUi.ANIM_MS, rememberAnimScale())
    val arrowRotation by animateFloatAsState(
        targetValue = if (active) 180f else 0f,
        animationSpec = tween(animMs),
        label = "pill_arrow"
    )
    Surface(
        onClick = onClick,
        shape = stageShape(6.dp),
        color = bg,
        border = BorderStroke(if (active) 2.dp else 1.dp, stroke),
        interactionSource = interaction,
        modifier = Modifier.pressScale(interaction, 0.94f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Text(
                text = text,
                color = if (active) activeColor else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            if (showArrow) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (active) activeColor else TextSecondary,
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(arrowRotation)
                )
            }
        }
    }
}

// ============================================================================
// ETAPA 4 (UI): LAYOUT ADAPTATIVO, SUBMENUS ANIMADOS E FEEDBACK DE TOQUE
// ============================================================================

/** Largura mínima útil para dividir a tela em 2 painéis (celular deitado ≈ 640–900 dp). */
internal val TWO_PANE_MIN_WIDTH = 560.dp

/**
 * V7.7.4b — true dentro das duas colunas do [AdaptivePaneLayout]. O Afinador decidia "deitado" por
 * StageLayout.mixerTwoColumns (largura estimada ≥ 600 dp), mas o painel abre com a largura REAL ≥ 560 dp: no S25 deitado
 * as duas colunas abriam e o cartão do arco seguia no layout de pé (nota sozinha + cents sobre Hz).
 */
internal val LocalPaneTwoColumns = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Retrato: uma coluna rolável com [single] (ou [left] + [right]).
 * Paisagem (orientação deitada ou janela larga): 2 painéis lado a lado, cada um com rolagem própria,
 * para nenhum controle ficar cortado na altura curta do celular deitado.
 */
@Composable
internal fun AdaptivePaneLayout(
    landscapeHint: Boolean? = null,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
    single: (@Composable ColumnScope.() -> Unit)? = null
) {
    // v7.2.3: classe da janela (LocalStageWindow) — tablet/dobrável aberto em pé também ganha duas colunas
    val stageWindow = LocalStageWindow.current
    val isLandscapeConfig = landscapeHint ?: stageWindow.landscape
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = StageLayout.adaptiveTwoPane(maxWidth.value, maxHeight.value, isLandscapeConfig,
            stageWindow.width == StageSizeClass.EXPANDED)
        if (twoPane) androidx.compose.runtime.CompositionLocalProvider(LocalPaneTwoColumns provides true) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val leftScroll = rememberScrollState()
                val rightScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(leftWeight)
                        .fillMaxHeight()
                        .scrollHint(leftScroll)
                        .verticalScroll(leftScroll)
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = left
                )
                Column(
                    modifier = Modifier
                        .weight(rightWeight)
                        .fillMaxHeight()
                        .scrollHint(rightScroll)
                        .verticalScroll(rightScroll)
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = right
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (single != null) {
                    single()
                } else {
                    left()
                    right()
                }
            }
        }
    }
}

/** Submenu recolhível com expansão vertical + fade (abre logo abaixo de quem o controla). */
@Composable
internal fun StageSubmenuReveal(
    visible: Boolean,
    topSpacing: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    // v7.2.3: 120–180 ms e nada de animação quando o sistema pede (Acessibilidade → remover animações)
    val scale = rememberAnimScale()
    val inMs = StageUi.animMs(180, scale)
    val outMs = StageUi.animMs(StageUi.ANIM_FAST_MS, scale)
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(inMs), expandFrom = Alignment.Top) + fadeIn(tween(inMs)),
        exit = shrinkVertically(animationSpec = tween(outMs), shrinkTowards = Alignment.Top) + fadeOut(tween(outMs))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topSpacing),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

/** Cabeçalho de seção sanfonada: título, resumo do estado atual e seta girando. */
@Composable
internal fun StageSectionToggle(
    title: String,
    summary: String,
    expanded: Boolean,
    accent: Color,
    onToggle: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (expanded) accent.copy(alpha = 0.12f) else Color(0xFF0B1115),
        animationSpec = tween(160),
        label = "section_bg"
    )
    val stroke by animateColorAsState(
        targetValue = if (expanded) accent.copy(alpha = 0.8f) else BorderSubtle,
        animationSpec = tween(160),
        label = "section_border"
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(StageUi.animMs(StageUi.ANIM_MS, rememberAnimScale())),
        label = "section_arrow"
    )
    Surface(
        onClick = onToggle,
        shape = stageShape(10.dp),
        color = bg,
        border = BorderStroke(if (expanded) 2.dp else 1.dp, stroke),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.98f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = if (expanded) accent else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1
            )
            Text(
                text = summary,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Recolher" else "Expandir",
                tint = if (expanded) accent else TextSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(arrowRotation)
            )
        }
    }
}

/** Encolhe levemente o componente enquanto está pressionado (mola amortecida). */
@Composable
internal fun Modifier.pressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.92f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** LED/pad de tempo do metrônomo com pulso animado no tempo ativo (visual apenas, sem tocar no relógio). */
@Composable
internal fun BeatLedPad(beat: Int, active: Boolean, accented: Boolean, padSize: Dp) {
    val ledColor by animateColorAsState(
        targetValue = when {
            active && accented -> AccentAmber
            active -> AccentGreen
            else -> CardElevated
        },
        animationSpec = tween(if (active) 40 else 160),
        label = "led_color"
    )
    val scale by animateFloatAsState(
        targetValue = if (active) 1.18f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 900f),
        label = "led_scale"
    )
    Box(
        modifier = Modifier
            .size(padSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(ledColor)
            .border(
                1.5.dp,
                if (accented) AccentAmber.copy(alpha = 0.7f) else BorderSubtle,
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$beat",
            color = if (active) Color.Black else TextSecondary,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

/** Medidas da linha de canal (testadas na JVM): rótulo de largura fixa e 4 botões iguais, sempre numa linha só. */
internal object RoutingRow {
    const val LABEL_DP = 76
    const val BUTTON_DP = 40
    const val GAP_DP = 6
    val OPTIONS = listOf(
        NativeAudioBridge.ROUTE_L to "L", NativeAudioBridge.ROUTE_R to "R",
        NativeAudioBridge.ROUTE_LR to "L+R", NativeAudioBridge.ROUTE_MUTE to "Mudo"
    )

    /** Largura de cada botão num painel de [widthDp]. */
    fun buttonWidthDp(widthDp: Float): Float = (widthDp - LABEL_DP - OPTIONS.size * GAP_DP) / OPTIONS.size
}

/** v7.8c-ui: "Canal VS" e "Canal Click" alinhados; antes a largura do rótulo empurrava só o "Mudo" do Click para a 2ª linha. */
@Composable
internal fun RoutingSelectorRow(label: String, selectedMode: Int, onSelectMode: (Int) -> Unit) =
    RoutingSelectorRow(label, selectedMode, RoutingRow.BUTTON_DP + 6, onSelectMode)

/** [rowDp] = altura da linha inteira; o botão fica com 3 dp de folga em cima e embaixo. */
@Composable
internal fun RoutingSelectorRow(label: String, selectedMode: Int, rowDp: Int, onSelectMode: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(rowDp.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RoutingRow.GAP_DP.dp)) {
        Text(label, color = TextSecondary, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false,
            modifier = Modifier.widthIn(min = RoutingRow.LABEL_DP.dp))
        for ((mode, text) in RoutingRow.OPTIONS) RoutingButton(text, selectedMode == mode, mode == NativeAudioBridge.ROUTE_MUTE,
            Modifier.weight(1f)) { onSelectMode(mode) }
    }
}

@Composable
private fun RoutingButton(text: String, on: Boolean, mute: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accent = if (mute) AccentRed else AccentCyan
    val shape = stageShape(8.dp)
    Box(modifier.fillMaxHeight().clip(shape).background(if (on) accent else CardElevated)
        .border(1.dp, if (on) accent else BorderSubtle, shape).stagePress(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = if (on) Color.Black else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp,
            maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun MixerSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = TextPrimary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(text = valueText, color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@Composable
internal fun DynamicsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, color = if (checked) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(text = subtitle, color = TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AccentGreen)
        )
    }
}

@Composable
internal fun SmallSquareButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val stroke by animateColorAsState(
        targetValue = if (pressed) AccentCyan else BorderSubtle,
        animationSpec = tween(120),
        label = "square_border"
    )
    Surface(
        onClick = onClick,
        shape = stageShape(8.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, stroke),
        interactionSource = interaction,
        modifier = Modifier.pressScale(interaction, 0.9f)
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
internal fun BadgePill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun StageTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, color = TextSecondary.copy(alpha = 0.6f), fontSize = 13.sp) },
        singleLine = singleLine,
        minLines = minLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentGreen,
            unfocusedBorderColor = BorderSubtle,
            focusedLabelColor = AccentGreen,
            unfocusedLabelColor = TextSecondary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    )
}

// ============================================================================
// ETAPA 3: REVISÃO DO MAPA DO VS (CANDIDATOS DE BPM + LINHA DO TEMPO DO TEMPO 1)
// ============================================================================

/**
 * Estado consolidado da revisão do mapa da faixa ativa, montado a partir do [VsTrackItem]
 * (auto x manual vinculado ao fingerprint). Só leitura: as edições passam pela MainActivity.
 */
internal data class BeatMapReviewUiState(
    val trackId: String,
    val trackTitle: String,
    /** Mapa efetivo: revisão manual válida para este áudio, senão a detecção automática. */
    val effective: BeatMapPayload?,
    /** Detecção automática original (nunca sobrescrita pela revisão). */
    val auto: BeatMapPayload?,
    val isManualActive: Boolean,
    /** Havia revisão manual, mas de outro áudio (fingerprint diferente): foi ignorada. */
    val manualDiscarded: Boolean,
    val candidates: List<BeatMapTempoCandidate>,
    val lowConfidence: Boolean,
    /** Aviso de segurança (mudança REAL de andamento). Informativo: nunca trava o uso ao vivo. */
    val safetyWarning: String?,
    /** v7.5: confiança única (topo = card do candidato escolhido) + explicação. */
    val trust: BeatMapTrust.View,
    /** v7.5: mapa da grade unificada (Beat This! + ADTOF), o mesmo do Estúdio. */
    val unified: Boolean = false,
    /** v7.5: "4/4", "4/4 + 12/8 (c. 80–101)", "12/8"… */
    val meterLabel: String = "4/4",
    /** v7.5: compasso composto por seção — informação (não é mudança de andamento). */
    val meterInfo: String? = null,
    /** v7.5: seletor de compasso (0 Auto, 1 4/4, 2 3/4, 3 6/8, 4 12/8). */
    val meterChoice: Int = 0,
    /** v7.5.1: áudio do VS (Recalcular grade / auto-cura). */
    val filePath: String = "",
    /** v7.5.1: o automático guardado é o mapa corrompido (metades concordam, BPM principal fora delas). */
    val corruptedAuto: Boolean = false
) {
    val hasMap: Boolean get() = effective != null
    val needsAttention: Boolean get() = lowConfidence || safetyWarning != null || manualDiscarded
}

/** Variação relativa entre 1ª e 2ª metade a partir da qual a mudança de BPM é considerada grande. */
private const val BIG_TEMPO_CHANGE_RATIO = 0.04f

/** "c. 80–101, 120–124" a partir dos compassos (0-based) compostos. */
internal fun compoundBarsLabel(bars: Set<Int>): String {
    if (bars.isEmpty()) return ""
    val sorted = bars.sorted()
    val parts = ArrayList<String>()
    var a = sorted[0]
    var b = a
    for (k in 1 until sorted.size) {
        if (sorted[k] == b + 1) b = sorted[k] else { parts += "${a + 1}–${b + 1}"; a = sorted[k]; b = a }
    }
    parts += "${a + 1}–${b + 1}"
    return "c. " + parts.joinToString(", ")
}

internal fun buildBeatMapReviewUiState(track: VsTrackItem, currentFingerprint: String): BeatMapReviewUiState {
    val fp = currentFingerprint.ifBlank { track.audioFingerprint }
    val auto = track.autoBeatMap
    val manual = track.manualBeatMap
    val manualValid = manual != null && track.isManualBeatMapValidFor(fp)
    val effective = if (manualValid) manual else auto ?: BeatMapPayload.parse(track.resolveEffectiveBeatMapPayload(fp))

    val rawCandidates = effective?.candidates.orEmpty().ifEmpty { auto?.candidates.orEmpty() }
    val candidates = rawCandidates
        .map { c -> c.copy(selected = effective != null && abs(c.bpm - effective.bpm) < 0.05f) }
        .sortedWith(compareByDescending<BeatMapTempoCandidate> { it.scorePct }.thenByDescending { it.confidencePct })

    // v7.5: compasso composto por seção é informação; só mudança REAL de andamento (pulso) vira aviso.
    val compound = effective?.let { BeatMapJson.compoundBars(it.rawJson, it.downbeatSample) }.orEmpty()
    val reference = auto ?: effective
    val corrupted = StageGridHeal.isCorrupted(auto)
    val safety = if (corrupted && auto != null) String.format(Locale.US,
        "Mapa automático antigo inválido: BPM principal %.2f, mas as duas metades medem %.1f / %.1f. Toque em Recalcular grade.",
        auto.bpm, auto.firstHalfBpm, auto.secondHalfBpm) else reference?.let { ref ->
        val f = ref.firstHalfBpm
        val s = ref.secondHalfBpm
        val bigChange = f > 0f && s > 0f && abs(f - s) / minOf(f, s) >= BIG_TEMPO_CHANGE_RATIO
        val text = when {
            bigChange -> String.format(Locale.US, "BPM muda de %.1f (1ª metade) para %.1f (2ª metade)", f, s)
            ref.tempoChangeCount > 0 -> "${ref.tempoChangeCount} mudança(s) real(is) de andamento"
            else -> null
        }
        text?.let {
            if (effective?.lockMode == NativeAudioBridge.MAP_MODE_VARIABLE_MAP) "$it: Mapa Variável ativo, o Click segue as batidas reais."
            else "$it: com Andamento Fixo o Click pode se afastar do VS nesses trechos — use Mapa Variável."
        }
    }
    val unified = runCatching { org.json.JSONObject(effective?.rawJson ?: "").optString("gridEngine") }.getOrDefault("").isNotBlank() ||
        (effective != null && (compound.isNotEmpty() || effective.candidates.any {
            it.ratio == 1f && it.firstHalfBpm == it.bpm && it.secondHalfBpm == it.bpm && it.bpm > 0f
        }))
    val meterLabel = when {
        effective == null -> "4/4"
        compound.isNotEmpty() && effective.timeSigDenominator == 4 -> "${effective.timeSigNumerator}/4 + 12/8 (${compoundBarsLabel(compound)})"
        else -> "${effective.timeSigNumerator}/${effective.timeSigDenominator}"
    }
    val meterInfo = if (compound.isNotEmpty() && effective != null) {
        String.format(Locale.US, "Compasso composto em %s: andamento fixo (%.1f BPM), só a fórmula e a acentuação do Click viram 12/8.",
            compoundBarsLabel(compound), StageMapEdits.pulseBpm(effective))
    } else null
    val meterChoice = when {
        effective == null || compound.isNotEmpty() || !manualValid -> 0
        effective.timeSigDenominator == 8 && effective.timeSigNumerator == 6 -> 3
        effective.timeSigDenominator == 8 && effective.timeSigNumerator == 12 -> 4
        effective.timeSigNumerator == 3 -> 2
        else -> 1
    }
    val trust = if (effective != null) BeatMapTrust.of(effective, candidates) else
        BeatMapTrust.View(0f, 0f, 0f, null, needsReview = false)

    return BeatMapReviewUiState(
        trackId = track.id,
        trackTitle = track.title,
        effective = effective,
        auto = auto,
        isManualActive = manualValid,
        manualDiscarded = manual != null && !manualValid,
        candidates = candidates,
        lowConfidence = effective != null && trust.needsReview,
        safetyWarning = safety,
        trust = trust,
        unified = unified,
        meterLabel = meterLabel,
        meterInfo = meterInfo,
        meterChoice = meterChoice,
        filePath = track.filePath,
        corruptedAuto = corrupted
    )
}

internal fun formatSecWithMs(sec: Float): String {
    val safe = if (sec.isFinite()) sec.coerceAtLeast(0f) else 0f
    val totalMs = Math.round(safe * 1000.0)
    val m = totalMs / 60_000L
    val s = (totalMs / 1000L) % 60L
    val ms = totalMs % 1000L
    return String.format(Locale.US, "%d:%02d.%03d", m, s, ms)
}

/** Faixa compacta mostrada no card do VS quando a revisão precisa de atenção. Não bloqueia nada. */
@Composable
internal fun BeatMapAttentionStrip(review: BeatMapReviewUiState, onOpenReview: () -> Unit) {
    val text: String? = when {
        review.manualDiscarded -> "O áudio da faixa mudou: a revisão manual anterior foi ignorada. Toque para revisar."
        review.lowConfidence -> {
            val conf = review.trust.confidencePct
            "Confiança baixa no mapa (${conf.toInt()}%). Uso ao vivo liberado — toque para escolher o BPM e o Tempo 1."
        }
        else -> review.safetyWarning
    }
    if (text != null) {
        Surface(
            onClick = onOpenReview,
            shape = RoundedCornerShape(8.dp),
            color = AccentAmber.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "⚠ $text",
                color = AccentAmber,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
