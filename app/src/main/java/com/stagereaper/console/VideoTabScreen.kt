package com.stagereaper.console

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

enum class VideoQualityPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int
) {
    HD_720("720p 30fps", 1280, 720, 30, 5_000_000),
    FHD_1080("1080p 30fps", 1920, 1080, 30, 10_000_000),
    FHD_60("1080p 60fps", 1920, 1080, 60, 16_000_000),
    UHD_4K("4K 30fps", 3840, 2160, 30, 28_000_000)
}

enum class VideoAspectMode(val label: String) {
    LANDSCAPE_16_9("16:9 Paisagem"),
    PORTRAIT_9_16("9:16 Reels")
}

private fun listRecordedVideos(context: Context): List<File> {
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
    if (!dir.exists()) return emptyList()
    return dir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()
}

private fun formatDurationSec(totalSec: Int): String {
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatFileSizeMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
fun VideoTabScreen(
    isAudioOnlyRecording: Boolean,
    activeSongTitle: String?,
    defaultIncludeInput: Boolean,
    defaultIncludeVs: Boolean,
    defaultIncludeClick: Boolean,
    defaultStereo: Boolean,
    onEnableInput: () -> Unit = {},
    onStartClickAndVs: (Boolean, Boolean) -> Unit = { _, _ -> },
    onStopClickAndVs: () -> Unit = {},
    onStatusMessage: (String) -> Unit,
    onVideoRecordingStateChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPerm = result[Manifest.permission.CAMERA] ?: hasCameraPerm
        hasMicPerm = result[Manifest.permission.RECORD_AUDIO] ?: hasMicPerm
    }

    var useFrontCamera by remember { mutableStateOf(false) }
    var qualityPreset by remember { mutableStateOf(VideoQualityPreset.FHD_1080) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.LANDSCAPE_16_9) }
    var includeInput by remember { mutableStateOf(defaultIncludeInput) }
    var includeVs by remember { mutableStateOf(defaultIncludeVs) }
    var includeClick by remember { mutableStateOf(defaultIncludeClick) }
    var stereoAudio by remember { mutableStateOf(defaultStereo) }
    var autoStartPlaybackOnRec by remember { mutableStateOf(true) }
    var pendingAutoStartPlayback by remember { mutableStateOf(false) }

    var isVideoRecording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var videosList by remember { mutableStateOf(listRecordedVideos(context)) }
    var playingVideoFile by remember { mutableStateOf<File?>(null) }
    var renamingVideoFile by remember { mutableStateOf<File?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val videoController = remember { StageVideoCaptureController(context) }

    LaunchedEffect(isVideoRecording) {
        onVideoRecordingStateChanged(isVideoRecording)
        if (isVideoRecording) {
            elapsedSec = 0
            while (isVideoRecording) {
                delay(1000L)
                elapsedSec += 1
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isVideoRecording && autoStartPlaybackOnRec) {
                onStopClickAndVs()
            }
            onVideoRecordingStateChanged(false)
            videoController.release()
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
            shape = RoundedCornerShape(14.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gravação de Vídeo + Mesa/VS",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Áudio direto do motor C++ (48 kHz AAC) sincronizado com o frame 0",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    Surface(
                        onClick = {
                            if (!isVideoRecording) {
                                useFrontCamera = !useFrontCamera
                                videoController.switchCamera(useFrontCamera)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, if (isVideoRecording) BorderSubtle else AccentCyan)
                    ) {
                        Text(
                            text = if (useFrontCamera) "Câm: Frontal" else "Câm: Traseira",
                            color = if (isVideoRecording) TextSecondary else AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                val previewAspect = if (aspectMode == VideoAspectMode.PORTRAIT_9_16) 9f / 16f else 16f / 9f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(previewAspect.coerceIn(0.56f, 1.8f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (!hasCameraPerm) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "Permissão de câmera necessária para gravar vídeo",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = {
                                    permLauncher.launch(
                                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentCyan,
                                    contentColor = Color.Black
                                )
                            ) {
                                Text("Liberar Câmera", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(
                                            surface: SurfaceTexture,
                                            width: Int,
                                            height: Int
                                        ) {
                                            videoController.bindPreview(
                                                textureView = this@apply,
                                                frontCamera = useFrontCamera,
                                                preset = qualityPreset,
                                                portrait = aspectMode == VideoAspectMode.PORTRAIT_9_16
                                            )
                                        }

                                        override fun onSurfaceTextureSizeChanged(
                                            surface: SurfaceTexture,
                                            width: Int,
                                            height: Int
                                        ) {
                                            videoController.configureTransform(
                                                this@apply,
                                                width,
                                                height,
                                                aspectMode == VideoAspectMode.PORTRAIT_9_16
                                            )
                                        }

                                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                            videoController.stopPreview()
                                            return true
                                        }

                                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (isVideoRecording) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = AccentRed.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "REC ${formatDurationSec(elapsedSec)}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoAspectMode.entries.forEach { mode ->
                        FilterChip(
                            selected = aspectMode == mode,
                            onClick = {
                                if (!isVideoRecording) {
                                    aspectMode = mode
                                    videoController.reopenWithConfig(
                                        frontCamera = useFrontCamera,
                                        preset = qualityPreset,
                                        portrait = mode == VideoAspectMode.PORTRAIT_9_16
                                    )
                                }
                            },
                            label = { Text(mode.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyan.copy(alpha = 0.22f),
                                selectedLabelColor = AccentCyan
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoQualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = qualityPreset == preset,
                            onClick = {
                                if (!isVideoRecording) {
                                    qualityPreset = preset
                                    videoController.reopenWithConfig(
                                        frontCamera = useFrontCamera,
                                        preset = preset,
                                        portrait = aspectMode == VideoAspectMode.PORTRAIT_9_16
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = preset.label.substringBefore(" "),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentGreen.copy(alpha = 0.22f),
                                selectedLabelColor = AccentGreen
                            )
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Fontes de Áudio no Vídeo",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = includeInput,
                            onClick = { if (!isVideoRecording) includeInput = !includeInput },
                            label = { Text("Entrada/Mesa", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = includeVs,
                            onClick = { if (!isVideoRecording) includeVs = !includeVs },
                            label = { Text("VS", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = includeClick,
                            onClick = { if (!isVideoRecording) includeClick = !includeClick },
                            label = { Text("Click", fontSize = 11.sp) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = stereoAudio,
                            onClick = { if (!isVideoRecording) stereoAudio = !stereoAudio },
                            label = {
                                Text(
                                    text = if (stereoAudio) "Áudio Estéreo" else "Áudio Mono",
                                    fontSize = 11.sp
                                )
                            }
                        )
                        FilterChip(
                            selected = autoStartPlaybackOnRec,
                            onClick = { if (!isVideoRecording) autoStartPlaybackOnRec = !autoStartPlaybackOnRec },
                            label = {
                                Text(
                                    text = "Tocar VS/Click ao gravar",
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isVideoRecording) {
                            pendingAutoStartPlayback = false
                            if (autoStartPlaybackOnRec) {
                                onStopClickAndVs()
                            }
                            scope.launch {
                                val saved = videoController.stopRecording()
                                isVideoRecording = false
                                videosList = listRecordedVideos(context)
                                onStatusMessage(
                                    if (saved != null) "Vídeo salvo: ${saved.name}"
                                    else "Gravação de vídeo finalizada"
                                )
                            }
                        } else {
                            if (isAudioOnlyRecording) {
                                onStatusMessage("Pare a gravação de áudio na aba Gravar antes de gravar vídeo.")
                                return@Button
                            }
                            if (!hasCameraPerm || !hasMicPerm) {
                                permLauncher.launch(
                                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                )
                                return@Button
                            }
                            if (!includeInput && !includeVs && !includeClick) {
                                onStatusMessage("Ative pelo menos 1 fonte de áudio (Entrada, VS ou Click).")
                                return@Button
                            }
                            if (includeInput) {
                                onEnableInput()
                            }
                            val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
                            dir.mkdirs()
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            val safeSong = activeSongTitle
                                ?.replace(Regex("[^A-Za-z0-9_-]"), "_")
                                ?.take(20)
                                ?.takeIf { it.isNotBlank() }
                            val fileName = if (safeSong != null) "VID_${safeSong}_$stamp.mp4" else "VID_$stamp.mp4"
                            val outFile = File(dir, fileName)

                            pendingAutoStartPlayback = autoStartPlaybackOnRec
                            val started = videoController.startRecording(
                                outputFile = outFile,
                                preset = qualityPreset,
                                portrait = aspectMode == VideoAspectMode.PORTRAIT_9_16,
                                includeInput = includeInput,
                                includeVs = includeVs,
                                includeClick = includeClick,
                                stereo = stereoAudio
                            )
                            if (started) {
                                isVideoRecording = true
                                onStatusMessage("Gravando vídeo (${qualityPreset.label})...")
                            } else {
                                pendingAutoStartPlayback = false
                                onStatusMessage("Não foi possível iniciar o gravador de vídeo.")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVideoRecording) AccentRed else AccentGreen,
                        contentColor = if (isVideoRecording) Color.White else Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = if (isVideoRecording) "PARAR E SALVAR VÍDEO" else "GRAVAR VÍDEO AGORA",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        DisposableEffect(videoController) {
            videoController.onFirstVideoFrameReady = {
                if (pendingAutoStartPlayback) {
                    pendingAutoStartPlayback = false
                    onStartClickAndVs(includeVs, includeClick)
                }
            }
            onDispose {
                videoController.onFirstVideoFrameReady = null
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Vídeos Gravados (${videosList.size})",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    TextButton(onClick = { videosList = listRecordedVideos(context) }) {
                        Text("Atualizar", color = AccentCyan, fontSize = 12.sp)
                    }
                }

                if (videosList.isEmpty()) {
                    Text(
                        text = "Nenhum vídeo gravado ainda.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    videosList.forEach { file ->
                        VideoItemCard(
                            file = file,
                            onPlay = { playingVideoFile = file },
                            onRename = {
                                renamingVideoFile = file
                                renameDraft = file.nameWithoutExtension
                            },
                            onExportGallery = {
                                scope.launch {
                                    val ok = exportVideoToGallery(context, file)
                                    onStatusMessage(
                                        if (ok) "Vídeo salvo na Galeria (Movies/StageReaper)!"
                                        else "Falha ao exportar vídeo para a Galeria."
                                    )
                                }
                            },
                            onShare = { shareVideoFile(context, file) },
                            onDelete = {
                                if (file.exists()) file.delete()
                                videosList = listRecordedVideos(context)
                                onStatusMessage("Vídeo excluído.")
                            }
                        )
                    }
                }
            }
        }
    }

    if (playingVideoFile != null) {
        VideoPlayerDialog(
            file = playingVideoFile!!,
            onDismiss = { playingVideoFile = null }
        )
    }

    if (renamingVideoFile != null) {
        Dialog(onDismissRequest = { renamingVideoFile = null }) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardDark,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Renomear Vídeo", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    StageTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = "Nome do arquivo",
                        placeholder = "Ex: Ensaio_Pieta_Noir"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { renamingVideoFile = null }) {
                            Text("Cancelar", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                val target = renamingVideoFile
                                val clean = renameDraft.trim().replace(Regex("[^A-Za-z0-9 _-]"), "_")
                                if (target != null && clean.isNotBlank()) {
                                    val newFile = File(target.parentFile, "$clean.mp4")
                                    if (!newFile.exists() && target.renameTo(newFile)) {
                                        videosList = listRecordedVideos(context)
                                        onStatusMessage("Vídeo renomeado para ${newFile.name}")
                                    }
                                }
                                renamingVideoFile = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                        ) {
                            Text("Salvar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoItemCard(
    file: File,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onExportGallery: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var thumbBitmap by remember(file.absolutePath, file.lastModified()) { mutableStateOf<Bitmap?>(null) }
    var durationMs by remember(file.absolutePath, file.lastModified()) { mutableStateOf(0L) }

    LaunchedEffect(file.absolutePath, file.lastModified()) {
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                thumbBitmap = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.clickable { onPlay() }
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 84.dp, height = 52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbBitmap != null) {
                        Image(
                            bitmap = thumbBitmap!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("MP4", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.nameWithoutExtension,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatDurationSec((durationMs / 1000L).toInt())} • ${formatFileSizeMb(file.length())}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onPlay,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Assistir", color = AccentGreen, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExportGallery,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Galeria", color = AccentCyan, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRename,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Nome", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onShare,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Enviar", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("X", color = AccentRed, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun VideoPlayerDialog(file: File, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Black,
            border = BorderStroke(1.dp, AccentCyan),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = file.nameWithoutExtension,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = AccentCyan, fontWeight = FontWeight.Bold)
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(Uri.fromFile(file))
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
        }
    }
}

private suspend fun exportVideoToGallery(context: Context, sourceFile: File): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/StageReaper")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
            } ?: return@withContext false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            true
        }.getOrDefault(false)
    }

private fun shareVideoFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar vídeo"))
    }
}

private class StageVideoCaptureController(private val context: Context) {

    var onFirstVideoFrameReady: (() -> Unit)? = null

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewTextureView: TextureView? = null

    private var currentFront = false
    private var currentPreset = VideoQualityPreset.FHD_1080
    private var currentPortrait = false
    private var chosenSize = Size(1920, 1080)

    private val isRecordingFlag = AtomicBoolean(false)
    private var videoEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var audioEncoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private val muxerLock = Any()
    private var activeOutputFile: File? = null
    private var encodingThread: Thread? = null

    private fun ensureCameraThread() {
        if (cameraThread == null) {
            cameraThread = HandlerThread("StageCameraThread").apply { start() }
            cameraHandler = Handler(cameraThread!!.looper)
        }
    }

    fun bindPreview(
        textureView: TextureView,
        frontCamera: Boolean,
        preset: VideoQualityPreset,
        portrait: Boolean
    ) {
        previewTextureView = textureView
        currentFront = frontCamera
        currentPreset = preset
        currentPortrait = portrait
        openCameraInternal()
    }

    fun switchCamera(frontCamera: Boolean) {
        currentFront = frontCamera
        openCameraInternal()
    }

    fun reopenWithConfig(
        frontCamera: Boolean,
        preset: VideoQualityPreset,
        portrait: Boolean
    ) {
        currentFront = frontCamera
        currentPreset = preset
        currentPortrait = portrait
        openCameraInternal()
    }

    fun stopPreview() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
    }

    fun release() {
        if (isRecordingFlag.get()) {
            stopRecordingSync()
        }
        stopPreview()
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal() {
        val tv = previewTextureView ?: return
        if (!tv.isAvailable) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        ensureCameraThread()
        stopPreview()

        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val targetFacing = if (currentFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val chars = manager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == targetFacing
        } ?: manager.cameraIdList.firstOrNull() ?: return

        val chars = manager.getCameraCharacteristics(cameraId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val supportedSizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        chosenSize = selectBestVideoSize(supportedSizes, currentPreset.width, currentPreset.height)

        Handler(Looper.getMainLooper()).post {
            configureTransform(tv, tv.width, tv.height, currentPortrait)
        }

        manager.openCamera(
            cameraId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (cameraDevice == camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (cameraDevice == camera) cameraDevice = null
                }
            },
            cameraHandler
        )
    }

    private fun createPreviewSession() {
        val camera = cameraDevice ?: return
        val tv = previewTextureView ?: return
        val st = tv.surfaceTexture ?: return
        st.setDefaultBufferSize(chosenSize.width, chosenSize.height)
        val previewSurface = Surface(st)

        val targets = mutableListOf(previewSurface)
        val recSurface = encoderInputSurface
        if (isRecordingFlag.get() && recSurface != null) {
            targets.add(recSurface)
        }

        runCatching {
            val template = if (isRecordingFlag.get() && recSurface != null) {
                CameraDevice.TEMPLATE_RECORD
            } else {
                CameraDevice.TEMPLATE_PREVIEW
            }
            val builder = camera.createCaptureRequest(template).apply {
                addTarget(previewSurface)
                if (isRecordingFlag.get() && recSurface != null) {
                    addTarget(recSurface)
                }
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }

            camera.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        runCatching {
                            session.setRepeatingRequest(builder.build(), null, cameraHandler)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) = Unit
                },
                cameraHandler
            )
        }
    }

    fun configureTransform(textureView: TextureView, viewWidth: Int, viewHeight: Int, portrait: Boolean) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val matrix = android.graphics.Matrix()
        val centerX = viewWidth / 2f
        val centerY = viewHeight / 2f
        val bufW = if (portrait) chosenSize.height.toFloat() else chosenSize.width.toFloat()
        val bufH = if (portrait) chosenSize.width.toFloat() else chosenSize.height.toFloat()
        val scale = maxOf(viewWidth / bufW, viewHeight / bufH)
        matrix.setScale(
            (bufW * scale) / viewWidth,
            (bufH * scale) / viewHeight,
            centerX,
            centerY
        )
        textureView.setTransform(matrix)
    }

    private fun selectBestVideoSize(sizes: List<Size>, targetW: Int, targetH: Int): Size {
        if (sizes.isEmpty()) return Size(targetW, targetH)
        return sizes.minByOrNull { s ->
            abs(s.width - targetW) + abs(s.height - targetH)
        } ?: Size(targetW, targetH)
    }

    fun startRecording(
        outputFile: File,
        preset: VideoQualityPreset,
        portrait: Boolean,
        includeInput: Boolean,
        includeVs: Boolean,
        includeClick: Boolean,
        stereo: Boolean
    ): Boolean {
        if (isRecordingFlag.get()) return false
        if (!NativeAudioBridge.isLoaded) return false

        val encWidth = if (portrait) chosenSize.height else chosenSize.width
        val encHeight = if (portrait) chosenSize.width else chosenSize.height
        val sampleRate = 48000
        val channels = if (stereo) 2 else 1

        return runCatching {
            val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encWidth, encHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, preset.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, preset.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val inSurface = vCodec.createInputSurface()
            vCodec.start()

            val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, if (stereo) 192_000 else 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            val m = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            videoEncoder = vCodec
            encoderInputSurface = inSurface
            audioEncoder = aCodec
            muxer = m
            videoTrackIndex = -1
            audioTrackIndex = -1
            muxerStarted = false
            activeOutputFile = outputFile
            isRecordingFlag.set(true)

            NativeAudioBridge.startRecording(
                includeInput = includeInput,
                includeVs = includeVs,
                includeClick = includeClick,
                stereo = stereo
            )

            createPreviewSession()

            encodingThread = Thread(
                { runMuxerLoop(vCodec, aCodec, m, sampleRate, channels) },
                "StageVideoMuxerThread"
            ).apply { start() }

            true
        }.getOrElse {
            cleanupEncodersOnError()
            false
        }
    }

    suspend fun stopRecording(): File? = withContext(Dispatchers.IO) {
        stopRecordingSync()
    }

    private fun stopRecordingSync(): File? {
        if (!isRecordingFlag.getAndSet(false)) return activeOutputFile
        runCatching { NativeAudioBridge.stopRecording() }
        runCatching { videoEncoder?.signalEndOfInputStream() }
        runCatching { encodingThread?.join(3500L) }
        encodingThread = null

        val finishedFile = activeOutputFile
        activeOutputFile = null
        encoderInputSurface = null
        createPreviewSession()
        return finishedFile?.takeIf { it.exists() && it.length() > 0L }
    }

    private fun runMuxerLoop(
        vCodec: MediaCodec,
        aCodec: MediaCodec,
        m: MediaMuxer,
        sampleRate: Int,
        channels: Int
    ) {
        val vInfo = MediaCodec.BufferInfo()
        val aInfo = MediaCodec.BufferInfo()
        var videoEos = false
        var audioEos = false
        var audioInputEosSent = false
        var firstFrameNotified = false
        var firstVideoPtsUs = -1L
        var totalAudioFramesWritten = 0L

        val scratchShorts = ShortArray(4096 * channels)
        val scratchBytes = ByteArray(scratchShorts.size * 2)

        try {
            while (!videoEos || !audioEos) {
                // Drena o vídeo primeiro para capturar o timestamp exato do frame 0 da câmera
                if (!videoEos) {
                    val vOutIdx = vCodec.dequeueOutputBuffer(vInfo, 2000L)
                    when {
                        vOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            synchronized(muxerLock) {
                                if (videoTrackIndex < 0) {
                                    videoTrackIndex = m.addTrack(vCodec.outputFormat)
                                    maybeStartMuxerLocked(m)
                                }
                            }
                        }
                        vOutIdx >= 0 -> {
                            val outBuf = vCodec.getOutputBuffer(vOutIdx)
                            if ((vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                vInfo.size = 0
                            }
                            if (outBuf != null && vInfo.size > 0) {
                                if (!firstFrameNotified) {
                                    firstFrameNotified = true
                                    firstVideoPtsUs = vInfo.presentationTimeUs
                                    totalAudioFramesWritten = 0L
                                    Handler(Looper.getMainLooper()).post {
                                        onFirstVideoFrameReady?.invoke()
                                    }
                                }
                                synchronized(muxerLock) {
                                    if (muxerStarted && videoTrackIndex >= 0) {
                                        val adjInfo = MediaCodec.BufferInfo().apply {
                                            set(
                                                vInfo.offset,
                                                vInfo.size,
                                                maxOf(0L, vInfo.presentationTimeUs - firstVideoPtsUs),
                                                vInfo.flags
                                            )
                                        }
                                        outBuf.position(adjInfo.offset)
                                        outBuf.limit(adjInfo.offset + adjInfo.size)
                                        m.writeSampleData(videoTrackIndex, outBuf, adjInfo)
                                    }
                                }
                            }
                            vCodec.releaseOutputBuffer(vOutIdx, false)
                            if ((vInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                videoEos = true
                            }
                        }
                    }
                }

                // Alimenta o encoder AAC alinhado ao frame 0 do vídeo (descarta pré-roll antes da câmera abrir)
                if (!audioInputEosSent) {
                    if (!firstFrameNotified && isRecordingFlag.get()) {
                        if (NativeAudioBridge.isLoaded) {
                            NativeAudioBridge.readRecordingPcm16(scratchShorts, scratchShorts.size)
                        }
                    } else {
                        val inIdx = aCodec.dequeueInputBuffer(2000L)
                        if (inIdx >= 0) {
                            val inBuf = aCodec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val maxSamples = minOf(scratchShorts.size, inBuf.remaining() / 2)
                                val readSamples = if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.readRecordingPcm16(scratchShorts, maxSamples)
                                } else 0

                                if (readSamples > 0) {
                                    ByteBuffer.wrap(scratchBytes, 0, readSamples * 2)
                                        .order(ByteOrder.LITTLE_ENDIAN)
                                        .asShortBuffer()
                                        .put(scratchShorts, 0, readSamples)
                                    inBuf.put(scratchBytes, 0, readSamples * 2)
                                    val ptsUs = (totalAudioFramesWritten * 1_000_000L) / sampleRate
                                    totalAudioFramesWritten += (readSamples / channels)
                                    aCodec.queueInputBuffer(inIdx, 0, readSamples * 2, ptsUs, 0)
                                } else if (!isRecordingFlag.get()) {
                                    val ptsUs = (totalAudioFramesWritten * 1_000_000L) / sampleRate
                                    aCodec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        ptsUs,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    audioInputEosSent = true
                                } else {
                                    aCodec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                                }
                            }
                        }
                    }
                }

                if (!audioEos) {
                    val aOutIdx = aCodec.dequeueOutputBuffer(aInfo, 2000L)
                    when {
                        aOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            synchronized(muxerLock) {
                                if (audioTrackIndex < 0) {
                                    audioTrackIndex = m.addTrack(aCodec.outputFormat)
                                    maybeStartMuxerLocked(m)
                                }
                            }
                        }
                        aOutIdx >= 0 -> {
                            val outBuf = aCodec.getOutputBuffer(aOutIdx)
                            if ((aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                aInfo.size = 0
                            }
                            if (outBuf != null && aInfo.size > 0) {
                                synchronized(muxerLock) {
                                    if (muxerStarted && audioTrackIndex >= 0) {
                                        outBuf.position(aInfo.offset)
                                        outBuf.limit(aInfo.offset + aInfo.size)
                                        m.writeSampleData(audioTrackIndex, outBuf, aInfo)
                                    }
                                }
                            }
                            aCodec.releaseOutputBuffer(aOutIdx, false)
                            if ((aInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioEos = true
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { vCodec.stop() }
            runCatching { vCodec.release() }
            runCatching { aCodec.stop() }
            runCatching { aCodec.release() }
            synchronized(muxerLock) {
                if (muxerStarted) {
                    runCatching { m.stop() }
                }
                runCatching { m.release() }
                muxerStarted = false
            }
            videoEncoder = null
            audioEncoder = null
            muxer = null
        }
    }

    private fun maybeStartMuxerLocked(m: MediaMuxer) {
        if (!muxerStarted && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
            m.start()
            muxerStarted = true
        }
    }

    private fun cleanupEncodersOnError() {
        isRecordingFlag.set(false)
        runCatching { videoEncoder?.release() }
        runCatching { audioEncoder?.release() }
        runCatching { muxer?.release() }
        videoEncoder = null
        audioEncoder = null
        muxer = null
        encoderInputSurface = null
    }
}
