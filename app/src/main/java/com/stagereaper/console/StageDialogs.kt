package com.stagereaper.console

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.File

private val DlgCardDark = Color(0xFF121A1F)
private val DlgCardElevated = Color(0xFF18232A)
private val DlgAccentCyan = Color(0xFF00E5FF)
private val DlgAccentGreen = Color(0xFF1DB954)
private val DlgAccentAmber = Color(0xFFFFB300)
private val DlgAccentRed = Color(0xFFFF453A)
private val DlgTextPrimary = Color(0xFFF2F6F8)
private val DlgTextSecondary = Color(0xFF8FA3B0)
private val DlgBorderSubtle = Color(0xFF23323C)

@Composable
internal fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    currentVersion: String,
    isDownloading: Boolean,
    downloadProgress: Int,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.5.dp, DlgAccentCyan),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Atualização Disponível • v${release.versionName}",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Versão instalada: v$currentVersion",
                    color = DlgTextSecondary,
                    fontSize = 12.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DlgCardElevated,
                    border = BorderStroke(1.dp, DlgBorderSubtle)
                ) {
                    Text(
                        text = release.releaseNotes,
                        color = DlgTextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Baixando APK: $downloadProgress%",
                            color = DlgAccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            color = DlgAccentGreen,
                            trackColor = DlgCardElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (!isDownloading) {
                        TextButton(onClick = onDismiss) {
                            Text("Depois", color = DlgTextSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Button(
                        onClick = onStartDownload,
                        enabled = !isDownloading,
                        colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isDownloading) "Baixando..." else "Atualizar Agora",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuickOnlineSongDialog(
    onDismiss: () -> Unit,
    onAddSong: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var queryTitle by remember { mutableStateOf("") }
    var queryArtist by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.dp, DlgBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Buscar Música Online (+ Karaokê)",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Pesquise no catálogo online e adicione direto ao Setlist com letra sincronizada:",
                    color = DlgTextSecondary,
                    fontSize = 12.sp
                )

                StageTextField(
                    value = queryTitle,
                    onValueChange = { queryTitle = it },
                    label = "Nome da Música",
                    placeholder = "Ex: Tempo Perdido, Paranoid..."
                )
                StageTextField(
                    value = queryArtist,
                    onValueChange = { queryArtist = it },
                    label = "Banda / Artista (opcional)",
                    placeholder = "Ex: Legião Urbana, Black Sabbath..."
                )

                Button(
                    onClick = {
                        if (queryTitle.isBlank()) {
                            statusText = "Digite o nome da música para buscar."
                        } else {
                            isSearching = true
                            statusText = "Buscando no catálogo online..."
                            results = emptyList()
                            scope.launch {
                                val found = StageStudioExtensions.searchLyricsOnline(queryTitle, queryArtist)
                                isSearching = false
                                if (found.isEmpty()) {
                                    statusText = "Nenhuma letra encontrada para \"${queryTitle.trim()}\"."
                                } else {
                                    statusText = "Toque em uma versão para adicionar ao Setlist:"
                                    results = found
                                }
                            }
                        }
                    },
                    enabled = !isSearching,
                    colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSearching) "Buscando..." else "Pesquisar Agora",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (statusText != null) {
                    Text(text = statusText!!, color = DlgAccentCyan, fontSize = 12.sp)
                }

                results.take(8).forEach { item ->
                    Surface(
                        onClick = {
                            onAddSong(
                                SetlistSong(
                                    title = item.title,
                                    artist = item.artist,
                                    lyricsAndChords = item.plainLyrics,
                                    syncedLines = item.syncedLines
                                )
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = DlgCardElevated,
                        border = BorderStroke(1.dp, DlgBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = DlgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(item.artist, color = DlgTextSecondary, fontSize = 12.sp)
                            }
                            BadgePill(
                                text = if (item.hasSynced) "+ Karaokê" else "+ Letra",
                                color = if (item.hasSynced) DlgAccentGreen else DlgAccentCyan
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = DlgTextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SongEditorDialog(
    song: SetlistSong,
    isNew: Boolean,
    vsLibrary: List<VsTrackItem>,
    recordings: List<File>,
    recordingsMeta: List<RecordingMetadata>,
    onImportVs: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var bpmText by remember { mutableStateOf(song.bpm.toInt().toString()) }
    var keySig by remember { mutableStateOf(song.keySignature) }
    var spotifyUrl by remember { mutableStateOf(song.spotifyUrl) }
    var selectedVsId by remember(song.vsTrackId) { mutableStateOf(song.vsTrackId) }
    var selectedRecFileName by remember(song.linkedRecordingFileName) { mutableStateOf(song.linkedRecordingFileName) }
    var lyrics by remember { mutableStateOf(song.lyricsAndChords) }
    var syncedLines by remember { mutableStateOf(song.syncedLines) }

    var isSearchingLyrics by remember { mutableStateOf(false) }
    var searchStatus by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.dp, DlgBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isNew) "Nova Música & Vínculo VS" else "Editar Música & Vínculo VS",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                StageTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "Nome da Música",
                    placeholder = "Ex: Have You Ever Seen The Rain"
                )

                StageTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = "Artista Original (opcional para busca)",
                    placeholder = "Ex: Creedence Clearwater Revival"
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StageTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it.filter { ch -> ch.isDigit() } },
                        label = "BPM",
                        placeholder = "120",
                        modifier = Modifier.weight(1f)
                    )
                    StageTextField(
                        value = keySig,
                        onValueChange = { keySig = it },
                        label = "Tom",
                        placeholder = "Ex: Em, G, Am",
                        modifier = Modifier.weight(1f)
                    )
                }

                StageTextField(
                    value = spotifyUrl,
                    onValueChange = { spotifyUrl = it },
                    label = "Link do Spotify (opcional)",
                    placeholder = "Cole aqui o link da música ou playlist"
                )

                Text("VS Associado a esta Música:", color = DlgAccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { selectedVsId = null },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedVsId == null) DlgAccentCyan.copy(alpha = 0.2f) else DlgCardElevated,
                        border = BorderStroke(1.dp, if (selectedVsId == null) DlgAccentCyan else DlgBorderSubtle)
                    ) {
                        Text(
                            text = "Nenhum VS",
                            color = if (selectedVsId == null) DlgAccentCyan else DlgTextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    vsLibrary.forEach { vs ->
                        val selected = selectedVsId == vs.id
                        Surface(
                            onClick = { selectedVsId = vs.id },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) DlgAccentGreen.copy(alpha = 0.2f) else DlgCardElevated,
                            border = BorderStroke(1.dp, if (selected) DlgAccentGreen else DlgBorderSubtle)
                        ) {
                            Text(
                                text = vs.title,
                                color = if (selected) DlgAccentGreen else DlgTextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onImportVs,
                        shape = RoundedCornerShape(8.dp),
                        color = DlgCardElevated,
                        border = BorderStroke(1.dp, DlgAccentCyan)
                    ) {
                        Text(
                            text = "+ Novo Áudio",
                            color = DlgAccentCyan,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                if (recordings.isNotEmpty()) {
                    Text("Ou Vincular Gravação Salva (para Palco/Karaokê):", color = DlgAccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { selectedRecFileName = null },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRecFileName == null) DlgAccentCyan.copy(alpha = 0.2f) else DlgCardElevated,
                            border = BorderStroke(1.dp, if (selectedRecFileName == null) DlgAccentCyan else DlgBorderSubtle)
                        ) {
                            Text(
                                text = "Nenhuma Gravação",
                                color = if (selectedRecFileName == null) DlgAccentCyan else DlgTextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }

                        recordings.forEach { recFile ->
                            val selected = selectedRecFileName == recFile.name
                            val recTitle = recordingsMeta.firstOrNull { it.fileName == recFile.name }
                                ?.customTitle?.takeIf { it.isNotBlank() } ?: recFile.nameWithoutExtension
                            Surface(
                                onClick = { selectedRecFileName = recFile.name },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) DlgAccentAmber.copy(alpha = 0.2f) else DlgCardElevated,
                                border = BorderStroke(1.dp, if (selected) DlgAccentAmber else DlgBorderSubtle)
                            ) {
                                Text(
                                    text = recTitle,
                                    color = if (selected) DlgAccentAmber else DlgTextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        if (title.isBlank()) {
                            searchStatus = "Digite o nome da música antes de buscar."
                        } else {
                            isSearchingLyrics = true
                            searchStatus = "Buscando letras online..."
                            candidates = emptyList()
                            scope.launch {
                                val found = StageStudioExtensions.searchLyricsOnline(title, artist)
                                isSearchingLyrics = false
                                if (found.isEmpty()) {
                                    searchStatus = "Nenhuma letra encontrada para \"${title.trim()}\"."
                                } else {
                                    searchStatus = "Toque em uma versão abaixo para importar:"
                                    candidates = found
                                }
                            }
                        }
                    },
                    enabled = !isSearchingLyrics,
                    colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSearchingLyrics) "Buscando..." else "Buscar Letra Online (+ Karaokê)",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (searchStatus != null) {
                    Text(text = searchStatus!!, color = DlgAccentCyan, fontSize = 12.sp)
                }

                if (candidates.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B1115))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidates.take(6).forEach { item ->
                            Surface(
                                onClick = {
                                    lyrics = item.plainLyrics
                                    syncedLines = item.syncedLines
                                    if (artist.isBlank() && item.artist.isNotBlank()) {
                                        artist = item.artist
                                    }
                                    candidates = emptyList()
                                    searchStatus = if (item.hasSynced) {
                                        "Importado com Karaokê Sincronizado (${item.artist})!"
                                    } else {
                                        "Letra importada (${item.artist})!"
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = DlgCardElevated
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            color = DlgTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = item.artist,
                                            color = DlgTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    BadgePill(
                                        text = if (item.hasSynced) "Karaokê" else "Letra",
                                        color = if (item.hasSynced) DlgAccentGreen else DlgAccentCyan
                                    )
                                }
                            }
                        }
                    }
                }

                StageTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = "Letra / Cifra / Deixas",
                    placeholder = "[Intro]\nEm  C  G  D\n\nCole ou edite a letra aqui...",
                    singleLine = false,
                    minLines = 4
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDelete != null) {
                        TextButton(onClick = onDelete) {
                            Text("Excluir", color = DlgAccentRed, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancelar", color = DlgTextSecondary)
                        }
                        Button(
                            onClick = {
                                val parsedBpm = bpmText.toFloatOrNull()?.coerceIn(30f, 300f) ?: 120f
                                onSave(
                                    song.copy(
                                        title = title.trim().ifBlank { "Música sem título" },
                                        artist = artist.trim(),
                                        bpm = parsedBpm,
                                        keySignature = keySig.trim(),
                                        spotifyUrl = spotifyUrl.trim(),
                                        vsTrackId = selectedVsId,
                                        linkedRecordingFileName = selectedRecFileName,
                                        lyricsAndChords = lyrics,
                                        syncedLines = syncedLines
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp)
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
internal fun ProfileAndBackupDialog(
    profile: MusicianProfile,
    splashEnabled: Boolean,
    currentVersionName: String,
    isCheckingUpdate: Boolean,
    updateStatusMessage: String?,
    onCheckForUpdates: () -> Unit,
    onToggleSplash: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (MusicianProfile) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var tuningNotes by remember { mutableStateOf(profile.tuningNotes) }
    var photoBase64 by remember { mutableStateOf(profile.photoBase64) }

    val previewBitmap = remember(photoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(photoBase64)
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val encoded = StageStudioExtensions.encodeAvatarToBase64(context, uri)
                if (encoded != null) {
                    photoBase64 = encoded
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.dp, DlgBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Perfil & Backup Completo",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(DlgCardElevated)
                            .border(1.5.dp, DlgAccentCyan, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("Foto", color = DlgTextSecondary, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { pickPhotoLauncher.launch("image/*") },
                        border = BorderStroke(1.dp, DlgAccentCyan),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Escolher Foto da Galeria", color = DlgAccentCyan, fontSize = 12.sp)
                    }
                }

                StageTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Nome do Músico",
                    placeholder = "Ex: Seu nome"
                )
                StageTextField(
                    value = instrument,
                    onValueChange = { instrument = it },
                    label = "Instrumento",
                    placeholder = "Ex: Bateria, Guitarra, Voz"
                )
                StageTextField(
                    value = tuningNotes,
                    onValueChange = { tuningNotes = it },
                    label = "Notas de Afinação (opcional)",
                    placeholder = "Ex: Caixa 196 Hz • Bumbo 60 Hz",
                    singleLine = false,
                    minLines = 2
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DlgCardElevated,
                    border = BorderStroke(1.dp, DlgBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Abertura Animada + Riff Rock",
                                color = DlgTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Exibe vinheta rápida ao abrir o app",
                                color = DlgTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = splashEnabled,
                            onCheckedChange = onToggleSplash,
                            colors = SwitchDefaults.colors(checkedTrackColor = DlgAccentCyan)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DlgCardElevated,
                    border = BorderStroke(1.dp, DlgBorderSubtle)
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Versão Instalada: v$currentVersionName",
                                    color = DlgTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = updateStatusMessage ?: "Atualizações diretas via GitHub Releases",
                                    color = DlgTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckForUpdates,
                                enabled = !isCheckingUpdate,
                                border = BorderStroke(1.dp, DlgAccentCyan),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isCheckingUpdate) "Buscando..." else "Verificar",
                                    color = DlgAccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportJson,
                        border = BorderStroke(1.dp, DlgAccentGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exportar .JSON", color = DlgAccentGreen, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onImportJson,
                        border = BorderStroke(1.dp, DlgAccentCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restaurar .JSON", color = DlgAccentCyan, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = DlgTextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                profile.copy(
                                    name = name.trim(),
                                    instrument = instrument.trim(),
                                    tuningNotes = tuningNotes.trim(),
                                    photoBase64 = photoBase64
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Salvar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BandsManagerDialog(
    bands: List<BandProfile>,
    activeBandId: String,
    onDismiss: () -> Unit,
    onSelectBand: (String) -> Unit,
    onCreateBand: (String, String?, String) -> Unit,
    onUpdateBandLogo: (String, String) -> Unit,
    onUpdateBandPlaylist: (String, String) -> Unit,
    onDeleteBand: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var newBandName by remember { mutableStateOf("") }
    var newBandLogoBase64 by remember { mutableStateOf<String?>(null) }
    var newBandPlaylistUrl by remember { mutableStateOf("") }
    var targetBandIdForLogo by remember { mutableStateOf<String?>(null) }

    val activeBand = bands.firstOrNull { it.id == activeBandId }
    var activePlaylistDraft by remember(activeBand?.id, activeBand?.spotifyPlaylistUrl) {
        mutableStateOf(activeBand?.spotifyPlaylistUrl ?: "")
    }

    val newLogoPreview = remember(newBandLogoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(newBandLogoBase64)
    }

    val pickLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val targetId = targetBandIdForLogo
            scope.launch {
                val encoded = StageStudioExtensions.encodeAvatarToBase64(context, uri)
                if (encoded != null) {
                    if (targetId != null) {
                        onUpdateBandLogo(targetId, encoded)
                    } else {
                        newBandLogoBase64 = encoded
                    }
                }
                targetBandIdForLogo = null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.dp, DlgBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Minhas Bandas",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                bands.forEach { band ->
                    val isCurrent = band.id == activeBandId
                    val logoBmp = remember(band.logoBase64) {
                        StageStudioExtensions.decodeBase64ToImageBitmap(band.logoBase64)
                    }
                    Surface(
                        onClick = { onSelectBand(band.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) DlgAccentGreen.copy(alpha = 0.18f) else DlgCardElevated,
                        border = BorderStroke(1.dp, if (isCurrent) DlgAccentGreen else DlgBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(DlgCardDark)
                                        .border(1.dp, if (isCurrent) DlgAccentGreen else DlgBorderSubtle, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (logoBmp != null) {
                                        Image(
                                            bitmap = logoBmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = band.name.take(2).uppercase(),
                                            color = if (isCurrent) DlgAccentGreen else DlgTextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Text(
                                    text = band.name,
                                    color = if (isCurrent) DlgAccentGreen else DlgTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        targetBandIdForLogo = band.id
                                        pickLogoLauncher.launch("image/*")
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = DlgCardDark,
                                    border = BorderStroke(1.dp, DlgAccentCyan)
                                ) {
                                    Text(
                                        text = if (band.logoBase64 == null) "+ Logo" else "Logo",
                                        color = DlgAccentCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onDeleteBand(band.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remover",
                                        tint = DlgAccentRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeBand != null) {
                    HorizontalDivider(color = DlgBorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = "Playlist Spotify da Banda (${activeBand.name})",
                        color = DlgAccentGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Ao salvar o link de uma playlist pública, as músicas são importadas automaticamente para o Setlist.",
                        color = DlgTextSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StageTextField(
                            value = activePlaylistDraft,
                            onValueChange = { activePlaylistDraft = it },
                            label = "Link da Playlist / Álbum",
                            placeholder = "https://open.spotify.com/playlist/...",
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onUpdateBandPlaylist(activeBand.id, activePlaylistDraft) },
                            colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = DlgBorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Criar Nova Banda",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DlgCardElevated)
                            .border(1.dp, DlgAccentCyan, RoundedCornerShape(10.dp))
                            .clickable {
                                targetBandIdForLogo = null
                                pickLogoLauncher.launch("image/*")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (newLogoPreview != null) {
                            Image(
                                bitmap = newLogoPreview,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("+Logo", color = DlgAccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    StageTextField(
                        value = newBandName,
                        onValueChange = { newBandName = it },
                        label = "Nome da Banda",
                        placeholder = "Digite o nome da banda",
                        modifier = Modifier.weight(1f)
                    )
                }

                StageTextField(
                    value = newBandPlaylistUrl,
                    onValueChange = { newBandPlaylistUrl = it },
                    label = "Playlist Spotify da Banda (opcional)",
                    placeholder = "https://open.spotify.com/playlist/..."
                )

                Button(
                    onClick = {
                        if (newBandName.isNotBlank()) {
                            onCreateBand(newBandName, newBandLogoBase64, newBandPlaylistUrl)
                            newBandName = ""
                            newBandLogoBase64 = null
                            newBandPlaylistUrl = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Criar Banda", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = DlgAccentCyan, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HardwareStatusDialog(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    outputEnabled: Boolean,
    isInStreamActive: Boolean,
    isOutStreamActive: Boolean,
    clickRouting: Int,
    vsRouting: Int,
    onToggleInput: () -> Unit,
    onToggleOutput: () -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    fun routeText(mode: Int): String = when (mode) {
        NativeAudioBridge.ROUTE_LR -> "Estéreo (L + R)"
        NativeAudioBridge.ROUTE_L -> "Canal Esquerdo (L)"
        NativeAudioBridge.ROUTE_R -> "Canal Direito (R)"
        else -> "Mudo"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlgCardDark,
            border = BorderStroke(1.dp, DlgBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Fluxo de Áudio & Hardware",
                    color = DlgAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Text(
                    text = if (hwStatus.isUsbConnected) {
                        "Interface USB detectada: ${hwStatus.usbName}"
                    } else {
                        "Modo Celular S25 (${hwStatus.outputLabel})"
                    },
                    color = if (hwStatus.isUsbConnected) DlgAccentGreen else DlgTextSecondary,
                    fontSize = 12.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DlgCardElevated,
                    border = BorderStroke(1.dp, DlgBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("1. ENTRADA (VU, Afinador, Gravar)", color = DlgAccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Origem: ${hwStatus.usbName.takeIf { hwStatus.isUsbConnected } ?: hwStatus.inputLabel}", color = DlgTextPrimary, fontSize = 13.sp)
                            Text(
                                text = if (isInStreamActive) {
                                    "Stream ativo (${NativeAudioBridge.getInputSampleRate()} Hz)"
                                } else {
                                    "Stream parado — toque em Reescanear"
                                },
                                color = if (isInStreamActive) DlgAccentGreen else DlgAccentAmber,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = inputEnabled,
                            onCheckedChange = { onToggleInput() },
                            colors = SwitchDefaults.colors(checkedTrackColor = DlgAccentCyan)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DlgCardElevated,
                    border = BorderStroke(1.dp, DlgBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("2. SAÍDA DO APP (Cabo Y / Fone)", color = DlgAccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Destino: ${hwStatus.usbName.takeIf { hwStatus.isUsbConnected } ?: hwStatus.outputLabel}", color = DlgTextPrimary, fontSize = 13.sp)
                            Text(
                                text = if (isOutStreamActive) {
                                    "Click: ${routeText(clickRouting)} • VS: ${routeText(vsRouting)}"
                                } else {
                                    "Saída parada — toque em Reescanear"
                                },
                                color = if (isOutStreamActive) DlgTextSecondary else DlgAccentAmber,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = outputEnabled,
                            onCheckedChange = { onToggleOutput() },
                            colors = SwitchDefaults.colors(checkedTrackColor = DlgAccentGreen)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = DlgTextSecondary)
                    }
                    Button(
                        onClick = onRescan,
                        colors = ButtonDefaults.buttonColors(containerColor = DlgAccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reescanear Hardware", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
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
        placeholder = { Text(placeholder, color = DlgTextSecondary.copy(alpha = 0.6f), fontSize = 13.sp) },
        singleLine = singleLine,
        minLines = minLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DlgAccentGreen,
            unfocusedBorderColor = DlgBorderSubtle,
            focusedLabelColor = DlgAccentGreen,
            unfocusedLabelColor = DlgTextSecondary,
            focusedTextColor = DlgTextPrimary,
            unfocusedTextColor = DlgTextPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    )
}
