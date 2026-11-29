package com.stagereaper.console

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MixerTab(
    inputGain: Float,
    onInputGainChange: (Float) -> Unit,
    vsVolume: Float,
    onVsVolumeChange: (Float) -> Unit,
    clickVolume: Float,
    onClickVolumeChange: (Float) -> Unit,
    masterVolume: Float,
    onMasterVolumeChange: (Float) -> Unit,
    inputMuted: Boolean,
    onToggleInputMute: () -> Unit,
    vsMuted: Boolean,
    onToggleVsMute: () -> Unit,
    clickMuted: Boolean,
    onToggleClickMute: () -> Unit,
    inputRoute: AudioRouteTarget,
    onInputRouteChange: (AudioRouteTarget) -> Unit,
    vsRoute: AudioRouteTarget,
    onVsRouteChange: (AudioRouteTarget) -> Unit,
    clickRoute: AudioRouteTarget,
    onClickRouteChange: (AudioRouteTarget) -> Unit,
    gateEnabled: Boolean,
    onToggleGate: (Boolean) -> Unit,
    gateThresholdDb: Float,
    onGateThresholdChange: (Float) -> Unit,
    compEnabled: Boolean,
    onToggleComp: (Boolean) -> Unit,
    compRatio: Float,
    onCompRatioChange: (Float) -> Unit,
    limiterEnabled: Boolean,
    onToggleLimiter: (Boolean) -> Unit,
    eqBandsDb: List<Float>,
    onEqBandChange: (Int, Float) -> Unit,
    onResetMixer: () -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) }
    val eqLabels = listOf("80 Hz", "250 Hz", "1 kHz", "4 kHz", "10 kHz")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CONSOLE MIXER & DSP",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Níveis, roteamento L/R e dinâmica em tempo real",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                OutlinedButton(
                    onClick = onResetMixer,
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Resetar", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SubmenuPill(
                    label = "Faders & Rotas",
                    selected = selectedSection == 0,
                    accent = AccentGreen,
                    onClick = { selectedSection = 0 },
                    modifier = Modifier.weight(1f)
                )
                SubmenuPill(
                    label = "Dinâmica & EQ",
                    selected = selectedSection == 1,
                    accent = AccentCyan,
                    onClick = { selectedSection = 1 },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (selectedSection == 0) {
            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CANAL 1 • ENTRADA (MIC / LINE)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Surface(
                                onClick = onToggleInputMute,
                                shape = RoundedCornerShape(6.dp),
                                color = if (inputMuted) AccentRed.copy(alpha = 0.25f) else CardElevated,
                                border = BorderStroke(1.dp, if (inputMuted) AccentRed else BorderSubtle)
                            ) {
                                Text(
                                    text = if (inputMuted) "MUTED" else "ON",
                                    color = if (inputMuted) AccentRed else AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        MixerSliderRow(
                            label = "Ganho Entrada",
                            value = inputGain,
                            valueRange = 0f..2.0f,
                            valueText = "${(inputGain * 100).toInt()}%",
                            accent = AccentCyan,
                            onValueChange = onInputGainChange
                        )

                        RoutingSelectorRow(
                            label = "Saída Entrada",
                            selected = inputRoute,
                            onSelect = onInputRouteChange
                        )
                    }
                }
            }

            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CANAL 2 • BACKING TRACK (VS)", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Surface(
                                onClick = onToggleVsMute,
                                shape = RoundedCornerShape(6.dp),
                                color = if (vsMuted) AccentRed.copy(alpha = 0.25f) else CardElevated,
                                border = BorderStroke(1.dp, if (vsMuted) AccentRed else BorderSubtle)
                            ) {
                                Text(
                                    text = if (vsMuted) "MUTED" else "ON",
                                    color = if (vsMuted) AccentRed else AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        MixerSliderRow(
                            label = "Volume VS",
                            value = vsVolume,
                            valueRange = 0f..1.5f,
                            valueText = "${(vsVolume * 100).toInt()}%",
                            accent = AccentGreen,
                            onValueChange = onVsVolumeChange
                        )

                        RoutingSelectorRow(
                            label = "Saída VS",
                            selected = vsRoute,
                            onSelect = onVsRouteChange
                        )
                    }
                }
            }

            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CANAL 3 • METRÔNOMO (CLICK)", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Surface(
                                onClick = onToggleClickMute,
                                shape = RoundedCornerShape(6.dp),
                                color = if (clickMuted) AccentRed.copy(alpha = 0.25f) else CardElevated,
                                border = BorderStroke(1.dp, if (clickMuted) AccentRed else BorderSubtle)
                            ) {
                                Text(
                                    text = if (clickMuted) "MUTED" else "ON",
                                    color = if (clickMuted) AccentRed else AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        MixerSliderRow(
                            label = "Volume Click",
                            value = clickVolume,
                            valueRange = 0f..1.5f,
                            valueText = "${(clickVolume * 100).toInt()}%",
                            accent = AccentAmber,
                            onValueChange = onClickVolumeChange
                        )

                        RoutingSelectorRow(
                            label = "Saída Click",
                            selected = clickRoute,
                            onSelect = onClickRouteChange
                        )
                    }
                }
            }

            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("MASTER BUS (SAÍDA PRINCIPAL)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        MixerSliderRow(
                            label = "Volume Master",
                            value = masterVolume,
                            valueRange = 0f..1.5f,
                            valueText = "${(masterVolume * 100).toInt()}%",
                            accent = AccentGreen,
                            onValueChange = onMasterVolumeChange
                        )
                    }
                }
            }
        } else {
            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PROCESSAMENTO DE DINÂMICA (ENTRADA)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)

                        DynamicsToggleRow(
                            title = "Noise Gate",
                            subtitle = "Corta vazamentos de palco abaixo do limiar",
                            checked = gateEnabled,
                            accent = AccentCyan,
                            onCheckedChange = onToggleGate
                        )
                        if (gateEnabled) {
                            MixerSliderRow(
                                label = "Threshold Gate",
                                value = gateThresholdDb,
                                valueRange = -70f..-15f,
                                valueText = "${gateThresholdDb.toInt()} dB",
                                accent = AccentCyan,
                                onValueChange = onGateThresholdChange
                            )
                        }

                        HorizontalDivider(color = BorderSubtle)

                        DynamicsToggleRow(
                            title = "Compressor",
                            subtitle = "Controla picos e mantém presença no fone",
                            checked = compEnabled,
                            accent = AccentGreen,
                            onCheckedChange = onToggleComp
                        )
                        if (compEnabled) {
                            MixerSliderRow(
                                label = "Ratio",
                                value = compRatio,
                                valueRange = 1.5f..10f,
                                valueText = String.format(Locale.US, "%.1f:1", compRatio),
                                accent = AccentGreen,
                                onValueChange = onCompRatioChange
                            )
                        }

                        HorizontalDivider(color = BorderSubtle)

                        DynamicsToggleRow(
                            title = "Brickwall Limiter (Master)",
                            subtitle = "Proteção contra clipagem nos fones In-Ear",
                            checked = limiterEnabled,
                            accent = AccentAmber,
                            onCheckedChange = onToggleLimiter
                        )
                    }
                }
            }

            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("EQUALIZADOR GRÁFICO 5 BANDAS", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        eqLabels.forEachIndexed { idx, bandLabel ->
                            val currentDb = eqBandsDb.getOrElse(idx) { 0f }
                            MixerSliderRow(
                                label = bandLabel,
                                value = currentDb,
                                valueRange = -12f..12f,
                                valueText = String.format(Locale.US, "%+.1f dB", currentDb),
                                accent = if (abs(currentDb) < 0.2f) TextSecondary else AccentGreen,
                                onValueChange = { onEqBandChange(idx, it) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoSyncTab(
    activeSong: SetlistSong?,
    isRecordingVideo: Boolean,
    recordingElapsedSec: Int,
    includeInputInVideo: Boolean,
    onToggleIncludeInput: (Boolean) -> Unit,
    includeVsInVideo: Boolean,
    onToggleIncludeVs: (Boolean) -> Unit,
    includeClickInVideo: Boolean,
    onToggleIncludeClick: (Boolean) -> Unit,
    useCountInForVideo: Boolean,
    onToggleCountInForVideo: (Boolean) -> Unit,
    syncOffsetMs: Int,
    onSyncOffsetChange: (Int) -> Unit,
    onStartVideoRecord: () -> Unit,
    onStopVideoRecord: () -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasCameraPermission = perms[Manifest.permission.CAMERA] == true
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ConsoleCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VÍDEO & GRAVAÇÃO SINCRONIZADA",
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = activeSong?.let { "Música: ${it.title} (${it.bpm.toInt()} BPM)" } ?: "Modo Livre (sem música selecionada)",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isRecordingVideo) {
                            val mins = recordingElapsedSec / 60
                            val secs = recordingElapsedSec % 60
                            BadgePill(
                                text = String.format(Locale.US, "REC %02d:%02d", mins, secs),
                                color = AccentRed
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF070B0E))
                            .border(
                                1.5.dp,
                                if (isRecordingVideo) AccentRed else BorderSubtle,
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!hasCameraPermission) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Text(
                                    text = "Permissão de câmera necessária para gravar ensaios e covers.",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = {
                                        permissionLauncher.launch(
                                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Liberar Câmera", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(if (isRecordingVideo) AccentRed else AccentGreen)
                                )
                                Text(
                                    text = if (isRecordingVideo) "Gravando Vídeo + Barramento de Áudio..." else "Câmera Pronta (Sincronismo Ativo)",
                                    color = if (isRecordingVideo) AccentRed else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Compensação A/V: ${syncOffsetMs} ms",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (!hasCameraPermission) {
                                permissionLauncher.launch(
                                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                )
                            } else if (isRecordingVideo) {
                                onStopVideoRecord()
                            } else {
                                onStartVideoRecord()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecordingVideo) AccentRed else AccentGreen,
                            contentColor = if (isRecordingVideo) Color.White else Color.Black
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isRecordingVideo) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRecordingVideo) "PARAR E SALVAR VÍDEO" else "GRAVAR VÍDEO SINCRONIZADO",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        item {
            ConsoleCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("FONTES DE ÁUDIO MIXADAS NO VÍDEO", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SubmenuPill(
                            label = if (includeInputInVideo) "✓ Entrada (Mic/Mesa)" else "Entrada (Mic/Mesa)",
                            selected = includeInputInVideo,
                            accent = AccentCyan,
                            onClick = { onToggleIncludeInput(!includeInputInVideo) }
                        )
                        SubmenuPill(
                            label = if (includeVsInVideo) "✓ Backing Track (VS)" else "Backing Track (VS)",
                            selected = includeVsInVideo,
                            accent = AccentGreen,
                            onClick = { onToggleIncludeVs(!includeVsInVideo) }
                        )
                        SubmenuPill(
                            label = if (includeClickInVideo) "✓ Click Metrônomo" else "Click Metrônomo",
                            selected = includeClickInVideo,
                            accent = AccentAmber,
                            onClick = { onToggleIncludeClick(!includeClickInVideo) }
                        )
                        SubmenuPill(
                            label = if (useCountInForVideo) "✓ Count-In (1-2-3-4)" else "Count-In (1-2-3-4)",
                            selected = useCountInForVideo,
                            accent = AccentCyan,
                            onClick = { onToggleCountInForVideo(!useCountInForVideo) }
                        )
                    }

                    HorizontalDivider(color = BorderSubtle)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Offset de Latência Áudio/Vídeo", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${syncOffsetMs} ms", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Slider(
                        value = syncOffsetMs.toFloat(),
                        onValueChange = { onSyncOffsetChange(it.toInt()) },
                        valueRange = -250f..250f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentCyan,
                            activeTrackColor = AccentCyan,
                            inactiveTrackColor = BorderSubtle
                        )
                    )
                }
            }
        }
    }
}

@Composable
internal fun ToolsTab(
    tunerActive: Boolean,
    onToggleTuner: (Boolean) -> Unit,
    detectedPitchHz: Float,
    detectedNoteName: String,
    detectedCents: Float,
    detectedInputDeviceName: String,
    detectedOutputDeviceName: String,
    sampleRateHz: Int,
    bufferFrames: Int,
    onRefreshAudioDevices: () -> Unit,
    onExportJsonBackup: () -> Unit,
    onImportJsonBackup: () -> Unit,
    onOpenBandsManager: () -> Unit
) {
    val inTune = tunerActive && detectedPitchHz > 20f && abs(detectedCents) <= 5f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ConsoleCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("AFINADOR CROMÁTICO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Análise de frequência fundamental em tempo real", color = TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = tunerActive,
                            onCheckedChange = onToggleTuner,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = AccentGreen
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF090E12))
                            .border(
                                1.5.dp,
                                when {
                                    !tunerActive -> BorderSubtle
                                    inTune -> AccentGreen
                                    else -> AccentAmber
                                },
                                RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 16.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (tunerActive && detectedPitchHz > 20f) detectedNoteName else "--",
                                color = when {
                                    !tunerActive -> TextSecondary
                                    inTune -> AccentGreen
                                    else -> AccentAmber
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 38.sp
                            )
                            Text(
                                text = if (tunerActive && detectedPitchHz > 20f) {
                                    String.format(Locale.US, "%.1f Hz  (%+.0f cents)", detectedPitchHz, detectedCents)
                                } else if (tunerActive) {
                                    "Toque uma nota no instrumento..."
                                } else {
                                    "Ative a chave acima para afinar"
                                },
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        item {
            ConsoleCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("INTERFACE USB & LATÊNCIA", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        OutlinedButton(
                            onClick = onRefreshAudioDevices,
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Atualizar", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text("Entrada Ativa: $detectedInputDeviceName", color = TextPrimary, fontSize = 12.sp)
                    Text("Saída Ativa: $detectedOutputDeviceName", color = TextPrimary, fontSize = 12.sp)
                    val estimatedMs = if (sampleRateHz > 0) (bufferFrames * 1000f / sampleRateHz) else 0f
                    Text(
                        text = String.format(Locale.US, "Engine: %d Hz • Buffer: %d frames (~%.1f ms)", sampleRateHz, bufferFrames, estimatedMs),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        item {
            ConsoleCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("BANDAS & BACKUP JSON", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        text = "Exporte ou restaure todas as bandas, setlists, letras e vínculos de VS em arquivo JSON.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )

                    Button(
                        onClick = onOpenBandsManager,
                        colors = ButtonDefaults.buttonColors(containerColor = CardElevated, contentColor = AccentCyan),
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Gerenciar Bandas & Playlists Spotify", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onExportJsonBackup,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Exportar JSON", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = onImportJsonBackup,
                            border = BorderStroke(1.dp, AccentAmber),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Importar JSON", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
