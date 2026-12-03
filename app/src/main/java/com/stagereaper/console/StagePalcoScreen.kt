package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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

internal val BgDark = Color(0xFF0A0F12)
internal val CardDark = Color(0xFF121A1F)
internal val CardElevated = Color(0xFF18232A)
internal val AccentCyan = Color(0xFF00E5FF)
internal val AccentGreen = Color(0xFF1DB954)
internal val AccentAmber = Color(0xFFFFB300)
internal val AccentRed = Color(0xFFFF453A)
internal val TextPrimary = Color(0xFFF2F6F8)
internal val TextSecondary = Color(0xFF8FA3B0)
internal val BorderSubtle = Color(0xFF23323C)

internal val StageColorScheme = darkColorScheme(
    primary = AccentCyan,
    secondary = AccentGreen,
    background = BgDark,
    surface = CardDark,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary
)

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

private fun computeTitleSimilarity(aRaw: String, bRaw: String): Float {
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
// ABA 0: PALCO (METRÔNOMO, VS, SPOTIFY REFERÊNCIA E KARAOKÊ)
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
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
    spotifyPlayerExpanded: Boolean,
    onToggleSpotifyPlayerExpanded: () -> Unit,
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
    onLinkVsToSong: (String, String) -> Unit,
    onDeleteVsTrack: (VsTrackItem) -> Unit,
    onSaveSpotifyUrl: (String) -> Unit,
    onGoToSetlist: () -> Unit,
    clickSubdivision: Int = 1,
    autoSyncBandMode: Int = 0,
    onChangeClickSubdivision: (Int) -> Unit = {},
    onChangeAutoSyncBandMode: (Int) -> Unit = {}
) {
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }
    var karaokeMode by remember { mutableStateOf(true) }
    var showTimeSigSubmenu by remember { mutableStateOf(false) }
    var showClickRouteSubmenu by remember { mutableStateOf(false) }
    var showSubdivisionSubmenu by remember { mutableStateOf(false) }
    var showAutoSyncBandSubmenu by remember { mutableStateOf(false) }

    var localSubdivision by remember(clickSubdivision) {
        mutableIntStateOf(clickSubdivision.coerceIn(1, 4))
    }
    var localAutoSyncBandMode by remember(autoSyncBandMode) {
        mutableIntStateOf(autoSyncBandMode.coerceIn(0, 3))
    }

    var showVsManagerSubmenu by remember { mutableStateOf(false) }
    var showVsOptionsSubmenu by remember { mutableStateOf(false) }
    var renamingVsId by remember { mutableStateOf<String?>(null) }
    var renameVsDraft by remember { mutableStateOf("") }
    var linkingVsId by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()

    val effectiveSpotifyUrl = activeSong?.spotifyUrl?.takeIf { it.isNotBlank() }
        ?: activeBand?.spotifyPlaylistUrl?.takeIf { it.isNotBlank() }
        ?: ""
    val spotifySourceLabel = when {
        !activeSong?.spotifyUrl.isNullOrBlank() -> "Música: ${activeSong?.title}"
        !activeBand?.spotifyPlaylistUrl.isNullOrBlank() -> "Playlist da Banda: ${activeBand?.name}"
        else -> "Cole um link de música ou playlist do Spotify"
    }

    val isKaraokeEligible = activeSong != null && activeSong.syncedLines.isNotEmpty() && hasStageAudio
    val safeToggleMetronome = rememberDebouncedAction(350L, onToggleMetronome)
    val safeToggleVsPlay = rememberDebouncedAction(350L, onToggleVsPlay)

    val sortedVsLibrary = remember(vsLibrary, activeSong?.id, activeSong?.title, activeSong?.vsTrackId) {
        if (activeSong == null) {
            vsLibrary
        } else {
            vsLibrary.sortedWith(
                compareByDescending<VsTrackItem> {
                    it.id == activeSong.vsTrackId
                }.thenByDescending {
                    val sim = computeTitleSimilarity(it.title, activeSong.title)
                    if (sim >= 0.80f) sim else -1f
                }
            )
        }
    }

    val closeMetronomeSubmenus = {
        showTimeSigSubmenu = false
        showClickRouteSubmenu = false
        showSubdivisionSubmenu = false
        showAutoSyncBandSubmenu = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1.1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (b in 1..timeSigNum) {
                                val active = isMetronomePlaying && currentBeat == b
                                val isAccentedBeat1 = b == 1 && accentFirstBeat
                                val ledColor = when {
                                    active && isAccentedBeat1 -> AccentAmber
                                    active -> AccentGreen
                                    else -> CardElevated
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(ledColor)
                                        .border(
                                            1.5.dp,
                                            if (isAccentedBeat1) AccentAmber.copy(alpha = 0.7f) else BorderSubtle,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$b",
                                        color = if (active) Color.Black else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SmallSquareButton("÷2") {
                                tapTimes = emptyList()
                                onChangeBpm((bpm * 0.5f).coerceAtLeast(30f))
                            }
                            SmallSquareButton("-1") {
                                tapTimes = emptyList()
                                onChangeBpm(bpm - 1f)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.0f", bpm),
                                    color = TextPrimary,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (localSubdivision > 1) "BPM • ${localSubdivision}x" else "BPM",
                                    color = if (localSubdivision > 1) AccentCyan else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = if (localSubdivision > 1) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            SmallSquareButton("+1") {
                                tapTimes = emptyList()
                                onChangeBpm(bpm + 1f)
                            }
                            SmallSquareButton("×2") {
                                tapTimes = emptyList()
                                onChangeBpm((bpm * 2f).coerceAtMost(300f))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onManualTempoLock()
                                    val now = System.currentTimeMillis()
                                    val recent = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                                    tapTimes = recent
                                    if (recent.size >= 2) {
                                        val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                                        if (avgMs > 180f) onChangeBpm(60000f / avgMs)
                                    }
                                },
                                border = BorderStroke(1.dp, AccentCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("TAP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }

                            Button(
                                onClick = safeToggleMetronome,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isMetronomePlaying) AccentRed else AccentGreen,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Text(
                                    text = if (isMetronomePlaying) "PARAR" else "CLICK",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubmenuPill(
                                text = if (autoSyncBpmEnabled) "Auto-Sync: ON" else "Auto-Sync",
                                active = autoSyncBpmEnabled,
                                activeColor = AccentCyan,
                                onClick = onToggleAutoSyncBpm
                            )
                            SubmenuPill(
                                text = "Banda: ${autoSyncBandShortLabel(localAutoSyncBandMode)}",
                                active = showAutoSyncBandSubmenu || localAutoSyncBandMode != 0,
                                activeColor = AccentCyan,
                                showArrow = true,
                                onClick = {
                                    val next = !showAutoSyncBandSubmenu
                                    closeMetronomeSubmenus()
                                    showAutoSyncBandSubmenu = next
                                }
                            )
                            if (detectedBpm >= 45f) {
                                val beatPulse = (detectedBeatCounter % 2) == 1
                                SubmenuPill(
                                    text = String.format(Locale.US, "Det: %.0f", detectedBpm),
                                    active = beatPulse || autoSyncBpmEnabled,
                                    activeColor = AccentGreen,
                                    onClick = { onChangeBpm(detectedBpm) }
                                )
                            }
                            SubmenuPill(
                                text = "Sub: ${localSubdivision}x",
                                active = showSubdivisionSubmenu || localSubdivision > 1,
                                activeColor = AccentAmber,
                                showArrow = true,
                                onClick = {
                                    val next = !showSubdivisionSubmenu
                                    closeMetronomeSubmenus()
                                    showSubdivisionSubmenu = next
                                }
                            )
                            SubmenuPill(
                                text = if (accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF",
                                active = accentFirstBeat,
                                activeColor = AccentAmber,
                                onClick = onToggleAccentFirstBeat
                            )
                            SubmenuPill(
                                text = "Compasso: $timeSigNum/$timeSigDen",
                                active = showTimeSigSubmenu,
                                activeColor = AccentCyan,
                                showArrow = true,
                                onClick = {
                                    val next = !showTimeSigSubmenu
                                    closeMetronomeSubmenus()
                                    showTimeSigSubmenu = next
                                }
                            )
                            SubmenuPill(
                                text = "Saída: ${routeShortLabel(clickRouting)}",
                                active = showClickRouteSubmenu,
                                activeColor = AccentGreen,
                                showArrow = true,
                                onClick = {
                                    val next = !showClickRouteSubmenu
                                    closeMetronomeSubmenus()
                                    showClickRouteSubmenu = next
                                }
                            )
                        }

                        if (showAutoSyncBandSubmenu) {
                            AutoSyncBandSubmenuBox(
                                selectedBand = localAutoSyncBandMode,
                                onSelectBand = { mode ->
                                    localAutoSyncBandMode = mode
                                    onChangeAutoSyncBandMode(mode)
                                    showAutoSyncBandSubmenu = false
                                }
                            )
                        }

                        if (showSubdivisionSubmenu) {
                            ClickSubdivisionSubmenuBox(
                                selectedSubdivision = localSubdivision,
                                onSelectSubdivision = { sub ->
                                    localSubdivision = sub
                                    runCatching { NativeAudioBridge.setManualSubdivision(sub) }
                                    onChangeClickSubdivision(sub)
                                    showSubdivisionSubmenu = false
                                }
                            )
                        }

                        if (showTimeSigSubmenu) {
                            TimeSignatureSubmenuBox(
                                timeSigNum = timeSigNum,
                                timeSigDen = timeSigDen,
                                onSelect = { n, d ->
                                    onChangeTimeSig(n, d)
                                    showTimeSigSubmenu = false
                                }
                            )
                        }

                        if (showClickRouteSubmenu) {
                            RoutingSelectorRow(
                                label = "Canal:",
                                selectedMode = clickRouting,
                                onSelectMode = {
                                    onChangeClickRouting(it)
                                    showClickRouteSubmenu = false
                                }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Vol", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(30.dp))
                            Slider(
                                value = clickVolume,
                                onValueChange = onChangeClickVolume,
                                valueRange = 0f..1.3f,
                                colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(clickVolume * 100).toInt()}%",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "METRÔNOMO",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SubmenuPill(
                            text = if (autoSyncBpmEnabled) "Auto-Sync: ON" else "Auto-Sync",
                            active = autoSyncBpmEnabled,
                            activeColor = AccentCyan,
                            onClick = onToggleAutoSyncBpm
                        )
                        SubmenuPill(
                            text = "Banda: ${autoSyncBandShortLabel(localAutoSyncBandMode)}",
                            active = showAutoSyncBandSubmenu || localAutoSyncBandMode != 0,
                            activeColor = AccentCyan,
                            showArrow = true,
                            onClick = {
                                val next = !showAutoSyncBandSubmenu
                                closeMetronomeSubmenus()
                                showAutoSyncBandSubmenu = next
                            }
                        )
                        if (detectedBpm >= 45f) {
                            val beatPulse = (detectedBeatCounter % 2) == 1
                            SubmenuPill(
                                text = String.format(Locale.US, "Det: %.0f", detectedBpm),
                                active = beatPulse || autoSyncBpmEnabled,
                                activeColor = AccentGreen,
                                onClick = { onChangeBpm(detectedBpm) }
                            )
                        }
                        SubmenuPill(
                            text = "Sub: ${localSubdivision}x",
                            active = showSubdivisionSubmenu || localSubdivision > 1,
                            activeColor = AccentAmber,
                            showArrow = true,
                            onClick = {
                                val next = !showSubdivisionSubmenu
                                closeMetronomeSubmenus()
                                showSubdivisionSubmenu = next
                            }
                        )
                        SubmenuPill(
                            text = if (accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF",
                            active = accentFirstBeat,
                            activeColor = AccentAmber,
                            onClick = onToggleAccentFirstBeat
                        )
                        SubmenuPill(
                            text = "$timeSigNum/$timeSigDen",
                            active = showTimeSigSubmenu,
                            activeColor = AccentCyan,
                            showArrow = true,
                            onClick = {
                                val next = !showTimeSigSubmenu
                                closeMetronomeSubmenus()
                                showTimeSigSubmenu = next
                            }
                        )
                        SubmenuPill(
                            text = "Saída: ${routeShortLabel(clickRouting)}",
                            active = showClickRouteSubmenu,
                            activeColor = AccentGreen,
                            showArrow = true,
                            onClick = {
                                val next = !showClickRouteSubmenu
                                closeMetronomeSubmenus()
                                showClickRouteSubmenu = next
                            }
                        )
                    }
                }

                if (showAutoSyncBandSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    AutoSyncBandSubmenuBox(
                        selectedBand = localAutoSyncBandMode,
                        onSelectBand = { mode ->
                            localAutoSyncBandMode = mode
                            onChangeAutoSyncBandMode(mode)
                            showAutoSyncBandSubmenu = false
                        }
                    )
                }

                if (showSubdivisionSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ClickSubdivisionSubmenuBox(
                        selectedSubdivision = localSubdivision,
                        onSelectSubdivision = { sub ->
                            localSubdivision = sub
                            runCatching { NativeAudioBridge.setManualSubdivision(sub) }
                            onChangeClickSubdivision(sub)
                            showSubdivisionSubmenu = false
                        }
                    )
                }

                if (showTimeSigSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TimeSignatureSubmenuBox(
                        timeSigNum = timeSigNum,
                        timeSigDen = timeSigDen,
                        onSelect = { n, d ->
                            onChangeTimeSig(n, d)
                            showTimeSigSubmenu = false
                        }
                    )
                }

                if (showClickRouteSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    RoutingSelectorRow(
                        label = "Saída Click:",
                        selectedMode = clickRouting,
                        onSelectMode = {
                            onChangeClickRouting(it)
                            showClickRouteSubmenu = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (b in 1..timeSigNum) {
                        val active = isMetronomePlaying && currentBeat == b
                        val isAccentedBeat1 = b == 1 && accentFirstBeat
                        val ledColor = when {
                            active && isAccentedBeat1 -> AccentAmber
                            active -> AccentGreen
                            else -> CardElevated
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(ledColor)
                                .border(
                                    1.5.dp,
                                    if (isAccentedBeat1) AccentAmber.copy(alpha = 0.7f) else BorderSubtle,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$b",
                                color = if (active) Color.Black else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallSquareButton("÷2") {
                            tapTimes = emptyList()
                            onChangeBpm((bpm * 0.5f).coerceAtLeast(30f))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        SmallSquareButton("-1") {
                            tapTimes = emptyList()
                            onChangeBpm(bpm - 1f)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = String.format(Locale.US, "%.0f", bpm),
                                color = TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (localSubdivision > 1) "BPM • ${localSubdivision}x" else "BPM",
                                color = if (localSubdivision > 1) AccentCyan else TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = if (localSubdivision > 1) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        SmallSquareButton("+1") {
                            tapTimes = emptyList()
                            onChangeBpm(bpm + 1f)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        SmallSquareButton("×2") {
                            tapTimes = emptyList()
                            onChangeBpm((bpm * 2f).coerceAtMost(300f))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                onManualTempoLock()
                                val now = System.currentTimeMillis()
                                val recent = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                                tapTimes = recent
                                if (recent.size >= 2) {
                                    val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                                    if (avgMs > 180f) onChangeBpm(60000f / avgMs)
                                }
                            },
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text("TAP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        Button(
                            onClick = safeToggleMetronome,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isMetronomePlaying) AccentRed else AccentGreen,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (isMetronomePlaying) "PARAR" else "CLICK",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vol. Click", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                    Slider(
                        value = clickVolume,
                        onValueChange = onChangeClickVolume,
                        valueRange = 0f..1.3f,
                        colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(clickVolume * 100).toInt()}%",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.width(42.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showVsManagerSubmenu = !showVsManagerSubmenu }
                ) {
                    Text(
                        text = if (activeVsTrack == null && hasStageAudio) {
                            "GRAVAÇÃO VINCULADA NO PALCO"
                        } else {
                            "BACKING TRACK / VS"
                        },
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = activeStageAudioTitle ?: if (vsLibrary.isNotEmpty()) {
                            "Toque para escolher na lista (${vsLibrary.size})"
                        } else {
                            "Nenhum VS importado"
                        },
                        color = if (hasStageAudio) TextPrimary else AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SubmenuPill(
                        text = "Lista (${vsLibrary.size})",
                        active = showVsManagerSubmenu,
                        activeColor = AccentGreen,
                        showArrow = true,
                        onClick = {
                            showVsManagerSubmenu = !showVsManagerSubmenu
                            showVsOptionsSubmenu = false
                        }
                    )
                    SubmenuPill(
                        text = "+ Importar",
                        active = false,
                        activeColor = AccentCyan,
                        onClick = onImportVs
                    )
                }
            }

            if (showVsManagerSubmenu) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1115))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Biblioteca de VS (${vsLibrary.size})",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Vínculo 100% manual",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    if (sortedVsLibrary.isEmpty()) {
                        Text(
                            text = "Nenhum áudio importado ainda. Toque em + Importar acima.",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        val songsList = activeBand?.songs ?: emptyList()
                        sortedVsLibrary.forEach { track ->
                            val isCurrent = track.id == activeVsTrack?.id
                            val isRenaming = renamingVsId == track.id
                            val isLinking = linkingVsId == track.id
                            val songSimilarity = activeSong?.let { computeTitleSimilarity(track.title, it.title) } ?: 0f
                            val isStrongSongMatch = activeSong != null &&
                                track.id != activeSong.vsTrackId &&
                                songSimilarity >= 0.80f

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isCurrent) AccentGreen.copy(alpha = 0.14f) else CardElevated)
                                    .border(1.dp, if (isCurrent) AccentGreen else BorderSubtle, RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                onSelectVsFromLibrary(track)
                                                showVsManagerSubmenu = false
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = track.title,
                                                color = if (isCurrent) AccentGreen else TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isStrongSongMatch) {
                                                BadgePill(
                                                    text = "Sugestão ${(songSimilarity * 100).toInt()}%",
                                                    color = AccentCyan
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${StageStudioExtensions.formatDuration(track.durationSec)} • ${track.formatInfo}",
                                            color = TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SubmenuPill(
                                            text = "Nome",
                                            active = isRenaming,
                                            activeColor = AccentCyan,
                                            onClick = {
                                                if (isRenaming) {
                                                    renamingVsId = null
                                                } else {
                                                    renamingVsId = track.id
                                                    renameVsDraft = track.title
                                                    linkingVsId = null
                                                }
                                            }
                                        )
                                        if (songsList.isNotEmpty()) {
                                            SubmenuPill(
                                                text = "Vincular",
                                                active = isLinking,
                                                activeColor = AccentAmber,
                                                onClick = {
                                                    linkingVsId = if (isLinking) null else track.id
                                                    renamingVsId = null
                                                }
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteVsTrack(track) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Excluir VS",
                                                tint = AccentRed,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                if (isRenaming) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = renameVsDraft,
                                            onValueChange = { renameVsDraft = it },
                                            singleLine = true,
                                            label = { Text("Novo nome do VS", fontSize = 11.sp) },
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = AccentCyan,
                                                unfocusedBorderColor = BorderSubtle,
                                                focusedTextColor = TextPrimary,
                                                unfocusedTextColor = TextPrimary
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = {
                                                onRenameVsTrack(track.id, renameVsDraft)
                                                renamingVsId = null
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text("OK", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }

                                if (isLinking) {
                                    val sortedSongsForTrack = remember(songsList, track.title) {
                                        songsList.sortedByDescending { s ->
                                            val sim = computeTitleSimilarity(track.title, s.title)
                                            if (sim >= 0.80f) sim else -1f
                                        }
                                    }
                                    Text("Vincular este VS a qual música?", color = AccentAmber, fontSize = 11.sp)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        sortedSongsForTrack.forEach { s ->
                                            val sim = computeTitleSimilarity(track.title, s.title)
                                            val highMatch = sim >= 0.80f
                                            Surface(
                                                onClick = {
                                                    onLinkVsToSong(track.id, s.id)
                                                    linkingVsId = null
                                                    showVsManagerSubmenu = false
                                                },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (highMatch) AccentGreen.copy(alpha = 0.16f) else CardDark,
                                                border = BorderStroke(1.dp, if (highMatch) AccentGreen else AccentAmber)
                                            ) {
                                                Text(
                                                    text = if (highMatch) "${s.title} (${(sim * 100).toInt()}%)" else s.title,
                                                    color = if (highMatch) AccentGreen else TextPrimary,
                                                    fontWeight = if (highMatch) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Slider(
                value = if (vsDurSec > 0f) vsPosSec.coerceIn(0f, vsDurSec) else 0f,
                onValueChange = { if (vsDurSec > 0f) onSeekVs(it) },
                valueRange = 0f..maxOf(1f, vsDurSec),
                enabled = hasStageAudio,
                colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(StageStudioExtensions.formatDuration(vsPosSec), color = TextSecondary, fontSize = 11.sp)
                if (countInRemaining > 0) {
                    Text(
                        text = "Contagem: $countInRemaining...",
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Text(StageStudioExtensions.formatDuration(vsDurSec), color = TextSecondary, fontSize = 11.sp)
            }

            Spacer(modifier = Modifier.height(6.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = safeToggleVsPlay,
                    enabled = hasStageAudio,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVsPlaying) AccentRed else AccentGreen,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isVsPlaying) "PAUSAR VS" else "TOCAR VS",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                SubmenuPill(
                    text = if (syncLinkEnabled) "Link Click: ON" else "Link Click: OFF",
                    active = syncLinkEnabled,
                    activeColor = AccentCyan,
                    onClick = onToggleSyncLink
                )

                SubmenuPill(
                    text = "Count-In",
                    active = countInEnabled,
                    activeColor = AccentGreen,
                    onClick = onToggleCountIn
                )

                SubmenuPill(
                    text = if (loopEnabled) {
                        "Loop ${StageStudioExtensions.formatDuration(loopStartSec)}-${StageStudioExtensions.formatDuration(loopEndSec)}"
                    } else {
                        "Loop A-B"
                    },
                    active = loopEnabled,
                    activeColor = AccentAmber,
                    onClick = { if (hasStageAudio) onToggleLoop() }
                )

                val rateTag = String.format(Locale.US, "%.2fx", vsRate).replace(".00x", ".0x")
                SubmenuPill(
                    text = "${routeShortLabel(vsRouting)} • $rateTag",
                    active = showVsOptionsSubmenu,
                    activeColor = AccentCyan,
                    showArrow = true,
                    onClick = {
                        showVsOptionsSubmenu = !showVsOptionsSubmenu
                        showVsManagerSubmenu = false
                    }
                )
            }

            if (showVsOptionsSubmenu) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1115))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RoutingSelectorRow(
                        label = "Saída VS:",
                        selectedMode = vsRouting,
                        onSelectMode = onChangeVsRouting
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Velocidade:", color = TextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.85f, 0.90f, 0.95f, 1.0f).forEach { r ->
                                val selected = abs(vsRate - r) < 0.01f
                                Surface(
                                    onClick = { onChangeVsRate(r) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (selected) AccentCyan else CardElevated,
                                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%.2fx", r).replace(".00x", ".0x"),
                                        color = if (selected) Color.Black else TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vol. VS", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                Slider(
                    value = vsVolume,
                    onValueChange = onChangeVsVolume,
                    valueRange = 0f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(vsVolume * 100).toInt()}%",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.width(42.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        SpotifyReferenceCard(
            spotifyUrl = effectiveSpotifyUrl,
            sourceLabel = spotifySourceLabel,
            playerExpanded = spotifyPlayerExpanded,
            onTogglePlayerExpanded = onToggleSpotifyPlayerExpanded,
            onSaveSpotifyUrl = onSaveSpotifyUrl
        )

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LETRA & DEIXAS NO PALCO",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = activeSong?.title ?: "Nenhuma música selecionada",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isKaraokeEligible) {
                    Surface(
                        onClick = { karaokeMode = !karaokeMode },
                        shape = RoundedCornerShape(8.dp),
                        color = if (karaokeMode) AccentGreen else CardElevated
                    ) {
                        Text(
                            text = if (karaokeMode) "Karaokê ON" else "Texto Livre",
                            color = if (karaokeMode) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (activeSong == null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onGoToSetlist,
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Abrir Setlist para escolher ou criar música", color = AccentCyan)
                }
            } else {
                val sections = remember(activeSong.lyricsAndChords) {
                    StageParsers.extractSections(activeSong.lyricsAndChords)
                }
                if (sections.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sections.forEach { sec ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = AccentCyan.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = sec.label,
                                    color = AccentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isKaraokeEligible && karaokeMode) {
                    val activeIdx = activeSong.syncedLines.indexOfLast { it.timeSec <= vsPosSec }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B1115))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Toque em qualquer verso para pular o áudio e o Click na hora:",
                            color = TextSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        activeSong.syncedLines.forEachIndexed { idx, line ->
                            val isCurrent = idx == activeIdx
                            Surface(
                                onClick = { onSeekVs(line.timeSec) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (isCurrent) AccentGreen.copy(alpha = 0.16f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = line.text,
                                        color = if (isCurrent) AccentGreen else TextPrimary.copy(alpha = 0.85f),
                                        fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Normal,
                                        fontSize = if (isCurrent) 16.sp else 14.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = StageStudioExtensions.formatDuration(line.timeSec),
                                        color = if (isCurrent) AccentGreen else TextSecondary.copy(alpha = 0.6f),
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val plainLines = remember(activeSong.lyricsAndChords) {
                        activeSong.lyricsAndChords.lines().filter { it.isNotBlank() }
                    }
                    if (plainLines.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B1115))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Sem letra cadastrada. Edite esta música no Setlist para buscar a letra online.",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B1115))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (hasStageAudio && vsDurSec > 1f) {
                                Text(
                                    text = "Toque em qualquer linha para pular proporcionalmente no áudio:",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            } else if (activeSong.syncedLines.isNotEmpty()) {
                                Text(
                                    text = "Vincule um VS ou gravação para ativar o Karaokê sincronizado:",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            plainLines.forEachIndexed { idx, lineText ->
                                val targetRatio = idx.toFloat() / maxOf(1, plainLines.size - 1).toFloat()
                                val targetSec = targetRatio * vsDurSec
                                Text(
                                    text = lineText,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable {
                                            if (hasStageAudio && vsDurSec > 1f) {
                                                onSeekVs(targetSec)
                                            } else {
                                                onNotifyNoVsForLyricJump()
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClickSubdivisionSubmenuBox(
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
private fun AutoSyncBandSubmenuBox(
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
private fun TimeSignatureSubmenuBox(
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SpotifyReferenceCard(
    spotifyUrl: String,
    sourceLabel: String,
    playerExpanded: Boolean,
    onTogglePlayerExpanded: () -> Unit,
    onSaveSpotifyUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val embedUrl = remember(spotifyUrl) { StageStudioExtensions.toSpotifyEmbedUrl(spotifyUrl) }
    var editingLink by remember { mutableStateOf(false) }
    var draftUrl by remember(spotifyUrl) { mutableStateOf(spotifyUrl) }

    ConsoleCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SPOTIFY REFERÊNCIA",
                    color = AccentGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = sourceLabel,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = { editingLink = !editingLink },
                    shape = RoundedCornerShape(8.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, AccentCyan)
                ) {
                    Text(
                        text = if (spotifyUrl.isBlank()) "+ Link" else "Link",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }

                if (embedUrl != null) {
                    Surface(
                        onClick = onTogglePlayerExpanded,
                        shape = RoundedCornerShape(8.dp),
                        color = if (playerExpanded) AccentRed.copy(alpha = 0.18f) else CardElevated,
                        border = BorderStroke(1.dp, if (playerExpanded) AccentRed else BorderSubtle)
                    ) {
                        Text(
                            text = if (playerExpanded) "Ocultar" else "Prévia",
                            color = if (playerExpanded) AccentRed else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }

                if (spotifyUrl.isNotBlank()) {
                    Surface(
                        onClick = { openSpotifyInApp(context, spotifyUrl) },
                        shape = RoundedCornerShape(8.dp),
                        color = AccentGreen
                    ) {
                        Text(
                            text = "Abrir Completo",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (editingLink) {
            Spacer(modifier = Modifier.height(10.dp))
            StageTextField(
                value = draftUrl,
                onValueChange = { draftUrl = it },
                label = "URL do Spotify (música, álbum ou playlist)",
                placeholder = "https://open.spotify.com/playlist/..."
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { editingLink = false }) {
                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = {
                        onSaveSpotifyUrl(draftUrl)
                        editingLink = false
                        if (!playerExpanded) onTogglePlayerExpanded()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("Salvar Link", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        if (playerExpanded && embedUrl != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF121212))
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#121212"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = WebViewClient()
                            webChromeClient = object : WebChromeClient() {
                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    request?.grant(request.resources)
                                }
                            }
                            loadUrl(embedUrl)
                        }
                    },
                    update = { webView ->
                        if (webView.url != embedUrl) {
                            webView.loadUrl(embedUrl)
                        }
                    },
                    onRelease = { webView ->
                        runCatching {
                            webView.stopLoading()
                            webView.loadUrl("about:blank")
                            webView.destroy()
                        }
                    },
                    modifier = Modifier.matchParentSize()
                )
            }
        }
    }
}

// ============================================================================
// ABA 4: GRAVAR (CABINE WAV & GERENCIAMENTO DE GRAVAÇÕES)
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GravarTab(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    inputLevelDb: Float,
    isRecording: Boolean,
    recElapsedSec: Int,
    recIncludeInput: Boolean,
    recIncludeVs: Boolean,
    recIncludeClick: Boolean,
    recStereo: Boolean,
    recordings: List<File>,
    recordingsMeta: List<RecordingMetadata>,
    bandSongs: List<SetlistSong>,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onPlaybackStateChanged: (String?, Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onSaveRecordingMeta: (RecordingMetadata) -> Unit,
    onPromoteRecordingToVs: (File, String) -> Unit,
    onOpenLinkedSongOnStage: (String) -> Unit,
    onDeleteRecording: (File) -> Unit
) {
    val context = LocalContext.current
    val player = remember { RecordingTimelinePlayer() }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var playingTitle by remember { mutableStateOf<String?>(null) }
    var isPlayerPlaying by remember { mutableStateOf(false) }
    var playerPosMs by remember { mutableIntStateOf(0) }
    var playerDurMs by remember { mutableIntStateOf(0) }

    var expandedEditFileName by remember { mutableStateOf<String?>(null) }
    var draftCustomTitle by remember { mutableStateOf("") }
    var draftNotes by remember { mutableStateOf("") }
    var draftLinkedSongId by remember { mutableStateOf<String?>(null) }

    val pulseTransition = rememberInfiniteTransition(label = "tally_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    val meterColor = when {
        !inputEnabled || !isInStreamActive -> TextSecondary.copy(alpha = 0.3f)
        inputLevelDb > -3f -> AccentRed
        inputLevelDb > -12f -> AccentAmber
        else -> AccentGreen
    }

    val hours = recElapsedSec / 3600
    val mins = (recElapsedSec % 3600) / 60
    val secs = recElapsedSec % 60
    val studioClock = String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player.stop() }
            onPlaybackStateChanged(null, false)
        }
    }

    LaunchedEffect(playingTitle, isPlayerPlaying) {
        onPlaybackStateChanged(playingTitle, isPlayerPlaying)
    }

    LaunchedEffect(playingPath, isPlayerPlaying) {
        while (playingPath != null && isPlayerPlaying) {
            playerPosMs = player.getCurrentMs()
            playerDurMs = player.getDurationMs()
            isPlayerPlaying = player.isPlaying()
            delay(100L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(
                width = if (isRecording) 2.dp else 1.dp,
                color = if (isRecording) AccentRed else BorderSubtle
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(if (isRecording) pulseAlpha else 0.4f)
                                .clip(CircleShape)
                                .background(if (isRecording) AccentRed else TextSecondary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRecording) "NO AR • GRAVANDO" else "CABINE PRONTA",
                            color = if (isRecording) AccentRed else AccentCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }

                    BadgePill(
                        text = "${hwStatus.inputLabel} • ${if (recStereo) "ESTÉREO" else "MONO"}",
                        color = if (isRecording) AccentRed else AccentGreen
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF080C0F))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = studioClock,
                        color = if (isRecording) AccentRed else TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 34.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("NÍVEL DE ENTRADA", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (inputEnabled && isInStreamActive) {
                                String.format(Locale.US, "%.1f dB", inputLevelDb)
                            } else "ENTRADA OFF",
                            color = meterColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(CardElevated)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (inputEnabled && isInStreamActive) normLevel else 0f)
                                .fillMaxHeight()
                                .background(meterColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(true to "Estéreo (L/R)", false to "Rascunho Mono").forEach { (st, label) ->
                        val selected = recStereo == st
                        Surface(
                            onClick = { if (!isRecording) onToggleStereo(st) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FONTES NA GRAVAÇÃO (COMBINE LIVREMENTE):",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeInput() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeInput) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeInput) AccentCyan else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeInput) "✓ Entrada" else "Entrada",
                                color = if (recIncludeInput) AccentCyan else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeVs() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeVs) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeVs) AccentGreen else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeVs) "✓ VS" else "VS",
                                color = if (recIncludeVs) AccentGreen else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeClick() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeClick) AccentAmber.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeClick) AccentAmber else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeClick) "✓ Click" else "Click",
                                color = if (recIncludeClick) AccentAmber else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                val safeToggleRecord = rememberDebouncedAction(400L, onToggleRecord)
                Surface(
                    onClick = safeToggleRecord,
                    shape = RoundedCornerShape(14.dp),
                    color = if (isRecording) AccentRed else AccentGreen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .alpha(if (isRecording) pulseAlpha else 1f)
                                .clip(if (isRecording) RoundedCornerShape(3.dp) else CircleShape)
                                .background(Color.Black)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isRecording) "PARAR E SALVAR WAV" else "GRAVAR AGORA (REC)",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }

        Text(
            text = "GRAVAÇÕES SALVAS (${recordings.size})",
            color = AccentCyan,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )

        if (recordings.isEmpty()) {
            ConsoleCard {
                Text(
                    text = "Nenhuma gravação salva ainda.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            recordings.forEach { file ->
                val isThisFile = playingPath == file.absolutePath
                val meta = recordingsMeta.firstOrNull { it.fileName == file.name }
                val displayTitle = meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                val linkedSong = bandSongs.firstOrNull { it.id == meta?.linkedSongId }
                val isEditingThis = expandedEditFileName == file.name

                ConsoleCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                color = if (isThisFile) AccentGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeMb = file.length() / (1024f * 1024f)
                            Text(
                                text = String.format(Locale.US, "WAV • %.2f MB", sizeMb),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Row {
                            IconButton(onClick = {
                                if (isEditingThis) {
                                    expandedEditFileName = null
                                } else {
                                    expandedEditFileName = file.name
                                    draftCustomTitle = meta?.customTitle?.ifBlank { file.nameWithoutExtension }
                                        ?: file.nameWithoutExtension
                                    draftNotes = meta?.qualityLabel ?: ""
                                    draftLinkedSongId = meta?.linkedSongId
                                }
                            }) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Editar informações",
                                    tint = if (isEditingThis) AccentAmber else AccentCyan
                                )
                            }

                            IconButton(onClick = {
                                try {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/wav"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartilhar áudio"))
                                } catch (_: Exception) {
                                }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = AccentCyan)
                            }

                            IconButton(onClick = {
                                if (isThisFile) {
                                    player.stop()
                                    playingPath = null
                                    playingTitle = null
                                    isPlayerPlaying = false
                                }
                                onDeleteRecording(file)
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = AccentRed)
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (linkedSong != null) {
                            Surface(
                                onClick = { onOpenLinkedSongOnStage(linkedSong.id) },
                                shape = RoundedCornerShape(6.dp),
                                color = AccentGreen.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, AccentGreen)
                            ) {
                                Text(
                                    text = "Abrir no Palco: ${linkedSong.title}",
                                    color = AccentGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (!meta?.linkedSongTitle.isNullOrBlank()) {
                            BadgePill("Música: ${meta!!.linkedSongTitle}", AccentGreen)
                        }

                        if (!meta?.qualityLabel.isNullOrBlank() && meta?.qualityLabel != "Estéreo 48 kHz") {
                            BadgePill(meta!!.qualityLabel, AccentAmber)
                        }

                        Surface(
                            onClick = { onPromoteRecordingToVs(file, displayTitle) },
                            shape = RoundedCornerShape(6.dp),
                            color = AccentCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AccentCyan)
                        ) {
                            Text(
                                text = "+ Usar como VS",
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isEditingThis) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B1115))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Editar Detalhes & Vínculos",
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )

                            StageTextField(
                                value = draftCustomTitle,
                                onValueChange = { draftCustomTitle = it },
                                label = "Nome da Gravação",
                                placeholder = "Ex: Ensaio Trinca - Primeiros Erros"
                            )

                            StageTextField(
                                value = draftNotes,
                                onValueChange = { draftNotes = it },
                                label = "Anotações / Deixas de Ensaio",
                                placeholder = "Ex: Virada no refrão + click em L"
                            )

                            if (bandSongs.isNotEmpty()) {
                                Text(
                                    text = "Vincular a uma Música / Letra do Setlist:",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        onClick = { draftLinkedSongId = null },
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (draftLinkedSongId == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                                        border = BorderStroke(1.dp, if (draftLinkedSongId == null) AccentCyan else BorderSubtle)
                                    ) {
                                        Text(
                                            text = "Sem vínculo",
                                            color = if (draftLinkedSongId == null) AccentCyan else TextSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }

                                    bandSongs.forEach { s ->
                                        val selected = draftLinkedSongId == s.id
                                        Surface(
                                            onClick = { draftLinkedSongId = s.id },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                                            border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                                        ) {
                                            Text(
                                                text = s.title,
                                                color = if (selected) AccentGreen else TextPrimary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { expandedEditFileName = null }) {
                                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = {
                                        val chosenSong = bandSongs.firstOrNull { it.id == draftLinkedSongId }
                                        onSaveRecordingMeta(
                                            RecordingMetadata(
                                                fileName = file.name,
                                                customTitle = draftCustomTitle.trim(),
                                                linkedSongId = chosenSong?.id,
                                                linkedSongTitle = chosenSong?.title ?: "",
                                                qualityLabel = draftNotes.trim()
                                            )
                                        )
                                        expandedEditFileName = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    val estimatedMs = remember(file.absolutePath, file.length()) {
                        estimateWavDurationMs(file)
                    }
                    val curMs = if (isThisFile) playerPosMs else 0
                    val durMs = when {
                        isThisFile && playerDurMs > 0 -> playerDurMs
                        estimatedMs > 0 -> estimatedMs
                        else -> 1
                    }

                    Slider(
                        value = curMs.toFloat().coerceIn(0f, durMs.toFloat()),
                        onValueChange = { targetMs ->
                            if (!isThisFile) {
                                player.playFile(file) {
                                    isPlayerPlaying = false
                                    playerPosMs = 0
                                }
                                playingPath = file.absolutePath
                                playingTitle = displayTitle
                                playerDurMs = player.getDurationMs().takeIf { it > 0 } ?: estimatedMs
                                isPlayerPlaying = true
                            }
                            player.seekToMs(targetMs.toInt())
                            playerPosMs = targetMs.toInt()
                        },
                        valueRange = 0f..durMs.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isThisFile) StageStudioExtensions.formatDurationMs(curMs) else "00:00",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (isThisFile) {
                                        player.skipByMs(-10_000)
                                        playerPosMs = player.getCurrentMs()
                                    }
                                },
                                border = BorderStroke(1.dp, BorderSubtle),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("-10s", color = TextPrimary, fontSize = 12.sp)
                            }

                            Button(
                                onClick = {
                                    if (isThisFile && isPlayerPlaying) {
                                        player.pause()
                                        isPlayerPlaying = false
                                    } else {
                                        player.playFile(file) {
                                            isPlayerPlaying = false
                                            playerPosMs = 0
                                        }
                                        playingPath = file.absolutePath
                                        playingTitle = displayTitle
                                        playerDurMs = player.getDurationMs().takeIf { it > 0 } ?: estimatedMs
                                        isPlayerPlaying = true
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isThisFile && isPlayerPlaying) AccentAmber else AccentGreen,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isThisFile && isPlayerPlaying) "Pausar" else "Ouvir",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isThisFile) {
                                        player.skipByMs(10_000)
                                        playerPosMs = player.getCurrentMs()
                                    }
                                },
                                border = BorderStroke(1.dp, BorderSubtle),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("+10s", color = TextPrimary, fontSize = 12.sp)
                            }
                        }

                        Text(
                            text = when {
                                isThisFile && playerDurMs > 0 -> StageStudioExtensions.formatDurationMs(playerDurMs)
                                estimatedMs > 0 -> StageStudioExtensions.formatDurationMs(estimatedMs)
                                else -> "--:--"
                            },
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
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
        shape = RoundedCornerShape(14.dp),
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
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = if (active) activeColor.copy(alpha = 0.22f) else CardElevated,
        border = BorderStroke(1.dp, if (active) activeColor else BorderSubtle)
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
                    imageVector = if (active) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (active) activeColor else TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun RoutingSelectorRow(
    label: String,
    selectedMode: Int,
    onSelectMode: (Int) -> Unit
) {
    val options = listOf(
        NativeAudioBridge.ROUTE_L to "L",
        NativeAudioBridge.ROUTE_R to "R",
        NativeAudioBridge.ROUTE_LR to "L+R",
        NativeAudioBridge.ROUTE_MUTE to "Mudo"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (mode, text) ->
                val selected = selectedMode == mode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        selected && mode == NativeAudioBridge.ROUTE_MUTE -> AccentRed
                        selected -> AccentCyan
                        else -> CardElevated
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            selected && mode == NativeAudioBridge.ROUTE_MUTE -> AccentRed
                            selected -> AccentCyan
                            else -> BorderSubtle
                        }
                    )
                ) {
                    Text(
                        text = text,
                        color = if (selected) Color.Black else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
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
            Text(text = label, color = TextPrimary, fontSize = 13.sp)
            Text(text = valueText, color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle)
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
