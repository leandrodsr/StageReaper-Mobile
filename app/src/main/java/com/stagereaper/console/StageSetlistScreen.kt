package com.stagereaper.console

import android.net.Uri
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import android.content.res.Configuration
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private fun computeNormalizedSimilarity(aRaw: String, bRaw: String): Float {
    val a = StageStudioExtensions.normalizeTitleForMatch(aRaw)
    val b = StageStudioExtensions.normalizeTitleForMatch(bRaw)
    if (a.isBlank() || b.isBlank()) return 0f
    if (a == b) return 1f
    val maxLen = maxOf(a.length, b.length)
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = dp[0]
        dp[0] = i
        for (j in 1..b.length) {
            val temp = dp[j]
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
            prev = temp
        }
    }
    return (1f - dp[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetlistTab(
    band: BandProfile?,
    activeSongId: String?,
    recordingsList: List<File>,
    onSelectSong: (SetlistSong) -> Unit,
    onQuickLoadVs: (SetlistSong) -> Unit,
    onQuickOpenSpotify: (SetlistSong) -> Unit,
    onSyncPlaylistNow: (String) -> Unit,
    onNewSong: () -> Unit,
    onOpenOnlineSearch: () -> Unit,
    onEditSong: (SetlistSong) -> Unit,
    onImportVs: () -> Unit,
    onSavePlaylistUrl: (String) -> Unit = {}
) {
    if (band == null) return
    var searchQuery by remember { mutableStateOf("") }

    val filteredSongs = remember(band.songs, searchQuery) {
        if (searchQuery.isBlank()) {
            band.songs
        } else {
            val q = searchQuery.trim().lowercase(Locale.getDefault())
            band.songs.filter {
                it.title.lowercase(Locale.getDefault()).contains(q) ||
                    it.artist.lowercase(Locale.getDefault()).contains(q)
            }
        }
    }

    val hasSongList = filteredSongs.isNotEmpty()

    val setlistHeader = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SETLIST • ${band.name.uppercase()} (${band.songs.size})",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Toque na música para selecionar — Palco, Letra, Mapa e VS seguem",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSpotifyCollectionUrl(band.spotifyPlaylistUrl)) {
                    OutlinedButton(
                        onClick = { onSyncPlaylistNow(band.spotifyPlaylistUrl) },
                        border = BorderStroke(1.dp, AccentGreen),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Playlist", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                OutlinedButton(
                    onClick = onOpenOnlineSearch,
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Online", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                Button(
                    onClick = onNewSong,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Música", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            // V7.7: referência do Spotify (saiu do Palco > VS) + filtro, num helper fora deste lambda (dex-guard)
            SetlistReferenceAndFilter(band, activeSongId, searchQuery, { searchQuery = it }, onSavePlaylistUrl)
        }
    }

    val setlistEmptyState = @Composable {
        if (band.songs.isEmpty()) {
            ConsoleCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Nenhuma música neste setlist ainda.",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Use \"Online\" para buscar letras/karaokê da internet, vincule uma playlist do Spotify ou toque em \"+ Música\".",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = onImportVs,
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Importar Backing Track (.MP3 / .WAV)", color = AccentCyan)
                    }
                }
            }
        } else if (filteredSongs.isEmpty()) {
            ConsoleCard {
                Text(
                    text = "Nenhuma música salva encontrada para \"$searchQuery\". Toque em \"Online\" acima para buscar na internet.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }

    val songCard = @Composable { song: SetlistSong ->
        SetlistSongCard(
            song = song,
            band = band,
            activeSongId = activeSongId,
            recordingsList = recordingsList,
            onSelectSong = onSelectSong,
            onQuickLoadVs = onQuickLoadVs,
            onQuickOpenSpotify = onQuickOpenSpotify,
            onEditSong = onEditSong
        )
    }

    // Etapa 4 (UI): paisagem → cabeçalho, ações e filtro à esquerda; lista de músicas à direita.
    val configuration = LocalConfiguration.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= TWO_PANE_MIN_WIDTH &&
            (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || maxWidth > maxHeight)
        if (twoPane) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    setlistHeader()
                }
                LazyColumn(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!hasSongList) {
                        item { setlistEmptyState() }
                    } else {
                        items(filteredSongs, key = { it.id }) { song -> songCard(song) }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { setlistHeader() }
                if (!hasSongList) {
                    item { setlistEmptyState() }
                } else {
                    items(filteredSongs, key = { it.id }) { song -> songCard(song) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetlistSongCard(
    song: SetlistSong,
    band: BandProfile,
    activeSongId: String?,
    recordingsList: List<File>,
    onSelectSong: (SetlistSong) -> Unit,
    onQuickLoadVs: (SetlistSong) -> Unit,
    onQuickOpenSpotify: (SetlistSong) -> Unit,
    onEditSong: (SetlistSong) -> Unit
) {
    val isSelected = song.id == activeSongId
    val linkedVs = band.vsLibrary.firstOrNull { it.id == song.vsTrackId }
    val linkedRec = song.linkedRecordingFileName?.let { fn ->
        recordingsList.firstOrNull { it.name == fn && it.exists() }
    }
    val hasPlayableAudio = linkedVs != null || linkedRec != null
    val hasSpotify = song.spotifyUrl.isNotBlank() || band.spotifyPlaylistUrl.isNotBlank()

    val context = LocalContext.current
    Surface(
        onClick = { SetlistReference.onTap(context, song, onSelectSong) },
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) CardElevated else CardDark,
        border = BorderStroke(1.5.dp, if (isSelected) AccentGreen else BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title.ifBlank { "Sem título" },
                        color = if (isSelected) AccentGreen else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Exibição condicional: BPM/compasso só se manuais ou vindos do .beatmap do VS
                    // vinculado; tom só se digitado. Sem dado → "-- BPM" e nada de 4/4 ou "Em".
                    val meta = listOfNotNull(
                        song.artist.takeIf { it.isNotBlank() },
                        song.displayBpmLabel(linkedVs),
                        song.displayTimeSignature(linkedVs),
                        song.displayMusicalKey()
                    ).joinToString(" • ")
                    Text(text = meta, color = TextSecondary, fontSize = 12.sp)
                }

                Surface(
                    onClick = { onEditSong(song) },
                    shape = CircleShape,
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Editar",
                        tint = AccentCyan,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(16.dp)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (linkedVs != null) {
                    SetlistTagChip(
                        text = "▶ VS: ${linkedVs.title}",
                        color = AccentCyan,
                        onClick = { onQuickLoadVs(song) }
                    )
                } else if (linkedRec != null) {
                    SetlistTagChip(
                        text = "▶ Gravação Vinculada",
                        color = AccentCyan,
                        onClick = { onQuickLoadVs(song) }
                    )
                }
                if (hasSpotify) {
                    SetlistTagChip(
                        text = "Spotify",
                        color = AccentGreen,
                        onClick = { onQuickOpenSpotify(song) }
                    )
                }
                if (song.syncedLines.isNotEmpty() && hasPlayableAudio) {
                    SetlistTagChip(
                        text = "Karaokê",
                        color = AccentAmber,
                        onClick = { onSelectSong(song) }
                    )
                } else if (song.lyricsAndChords.isNotBlank()) {
                    SetlistTagChip(
                        text = "Letra",
                        color = TextSecondary,
                        onClick = { onSelectSong(song) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SetlistTagChip(
    text: String,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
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
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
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
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Pesquise no catálogo online e adicione direto ao Setlist com letra sincronizada:",
                    color = TextSecondary,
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
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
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
                    Text(text = statusText!!, color = AccentCyan, fontSize = 12.sp)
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
                        color = CardElevated,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(item.artist, color = TextSecondary, fontSize = 12.sp)
                            }
                            BadgePill(
                                text = if (item.hasSynced) "+ Karaokê" else "+ Letra",
                                color = if (item.hasSynced) AccentGreen else AccentCyan
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = TextSecondary)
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
    // Campos começam VAZIOS quando a música não tem metadado manual (sem 120 / 4/4 / Em de fábrica).
    var bpmText by remember { mutableStateOf(song.manualBpm?.let { Math.round(it).toString() }.orEmpty()) }
    var timeSigText by remember { mutableStateOf(SetlistSong.normalizeTimeSignature(song.timeSignature)) }
    var keySig by remember { mutableStateOf(song.musicalKey) }
    var metaError by remember { mutableStateOf<String?>(null) }
    var spotifyUrl by remember { mutableStateOf(song.spotifyUrl) }
    // Vínculo VS ↔ música: só muda pelo botão "Vincular VS" abaixo (e vale ao tocar em Salvar).
    var selectedVsId by remember(song.vsTrackId) { mutableStateOf(song.vsTrackId) }
    var showVsLinkPicker by remember(song.vsTrackId) { mutableStateOf(false) }
    val selectedVs = vsLibrary.firstOrNull { it.id == selectedVsId }
    var selectedRecFileName by remember(song.linkedRecordingFileName) { mutableStateOf(song.linkedRecordingFileName) }
    var lyrics by remember { mutableStateOf(song.lyricsAndChords) }
    var syncedLines by remember { mutableStateOf(song.syncedLines) }

    var isSearchingLyrics by remember { mutableStateOf(false) }
    var searchStatus by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    val sortedVsLibrary = remember(vsLibrary, title) {
        if (title.isBlank()) {
            vsLibrary
        } else {
            vsLibrary.sortedByDescending { vs ->
                val sim = computeNormalizedSimilarity(title, vs.title)
                if (sim >= 0.80f) 10f + sim else sim
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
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
                    color = AccentCyan,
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StageTextField(
                        value = bpmText,
                        onValueChange = {
                            bpmText = it.filter { ch -> ch.isDigit() }.take(3)
                            metaError = null
                        },
                        label = "BPM",
                        placeholder = "--",
                        modifier = Modifier.weight(1f)
                    )
                    StageTextField(
                        value = timeSigText,
                        onValueChange = {
                            timeSigText = it.filter { ch -> ch.isDigit() || ch == '/' }.take(5)
                            metaError = null
                        },
                        label = "Compasso",
                        placeholder = "Ex: 6/8",
                        modifier = Modifier.weight(1f)
                    )
                    StageTextField(
                        value = keySig,
                        onValueChange = { keySig = it },
                        label = "Tom",
                        placeholder = "Ex: G, Am",
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Vazio = não informado. Com VS vinculado, BPM e compasso vêm do .beatmap.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                if (metaError != null) {
                    Text(text = metaError!!, color = AccentRed, fontSize = 12.sp)
                }

                StageTextField(
                    value = spotifyUrl,
                    onValueChange = { spotifyUrl = it },
                    label = "Link do Spotify (opcional)",
                    placeholder = "Cole aqui o link da música ou playlist"
                )

                Text("VS Vinculado a esta Música (manual):", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedVs?.title ?: "Nenhum VS vinculado",
                            color = if (selectedVs != null) AccentGreen else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedVs != null) {
                            Text(
                                text = if (selectedVs.hasLinkedBeatMap) {
                                    String.format(
                                        Locale.US,
                                        ".beatmap: %d BPM • %d/%d",
                                        Math.round(selectedVs.detectedBpm),
                                        selectedVs.detectedTimeSigNum,
                                        selectedVs.detectedTimeSigDen
                                    )
                                } else {
                                    "Sem .beatmap confiável (revise o mapa no Palco)"
                                },
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (selectedVs != null) {
                        TextButton(onClick = {
                            selectedVsId = null
                            showVsLinkPicker = false
                        }) {
                            Text("Desvincular", color = AccentRed, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { showVsLinkPicker = !showVsLinkPicker },
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (showVsLinkPicker) "Fechar" else "Vincular VS",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                if (showVsLinkPicker) {
                    Text("Escolha o VS para vincular (vale ao Salvar):", color = TextSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sortedVsLibrary.forEach { vs ->
                            val selected = selectedVsId == vs.id
                            val isHighMatch = title.isNotBlank() && computeNormalizedSimilarity(title, vs.title) >= 0.80f
                            Surface(
                                onClick = {
                                    selectedVsId = vs.id
                                    showVsLinkPicker = false
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = when {
                                    selected -> AccentGreen.copy(alpha = 0.2f)
                                    isHighMatch -> AccentAmber.copy(alpha = 0.14f)
                                    else -> CardElevated
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        selected -> AccentGreen
                                        isHighMatch -> AccentAmber
                                        else -> BorderSubtle
                                    }
                                )
                            ) {
                                Text(
                                    text = if (isHighMatch) "★ ${vs.title}" else vs.title,
                                    color = when {
                                        selected -> AccentGreen
                                        isHighMatch -> AccentAmber
                                        else -> TextPrimary
                                    },
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onImportVs,
                            shape = RoundedCornerShape(8.dp),
                            color = CardElevated,
                            border = BorderStroke(1.dp, AccentCyan)
                        ) {
                            Text(
                                text = "+ Novo Áudio",
                                color = AccentCyan,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                if (recordings.isNotEmpty()) {
                    Text("Ou Vincular Gravação Salva (para Palco/Karaokê):", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { selectedRecFileName = null },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRecFileName == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selectedRecFileName == null) AccentCyan else BorderSubtle)
                        ) {
                            Text(
                                text = "Nenhuma Gravação",
                                color = if (selectedRecFileName == null) AccentCyan else TextSecondary,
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
                                color = if (selected) AccentAmber.copy(alpha = 0.2f) else CardElevated,
                                border = BorderStroke(1.dp, if (selected) AccentAmber else BorderSubtle)
                            ) {
                                Text(
                                    text = recTitle,
                                    color = if (selected) AccentAmber else TextPrimary,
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
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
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
                    Text(text = searchStatus!!, color = AccentCyan, fontSize = 12.sp)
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
                                color = CardElevated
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
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = item.artist,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    BadgePill(
                                        text = if (item.hasSynced) "Karaokê" else "Letra",
                                        color = if (item.hasSynced) AccentGreen else AccentCyan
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
                            Text("Excluir", color = AccentRed, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancelar", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                // Vazio continua vazio: nada de 120 BPM / 4/4 / tom padrão ao salvar.
                                val parsedBpm = bpmText.toFloatOrNull()?.coerceIn(30f, 300f)
                                val cleanTimeSig = SetlistSong.normalizeTimeSignature(timeSigText)
                                if (timeSigText.isNotBlank() && cleanTimeSig.isBlank()) {
                                    metaError = "Compasso inválido. Use N/4 ou N/8 (N de 2 a 12), ex.: 3/4, 6/8."
                                    return@Button
                                }
                                onSave(
                                    song.copy(
                                        title = title.trim().ifBlank { "Música sem título" },
                                        artist = artist.trim(),
                                        bpm = parsedBpm,
                                        timeSignature = cleanTimeSig,
                                        musicalKey = keySig.trim(),
                                        spotifyUrl = spotifyUrl.trim(),
                                        vsTrackId = selectedVsId,
                                        linkedRecordingFileName = selectedRecFileName,
                                        lyricsAndChords = lyrics,
                                        syncedLines = syncedLines
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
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
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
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
                    color = AccentCyan,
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
                        color = if (isCurrent) AccentGreen.copy(alpha = 0.18f) else CardElevated,
                        border = BorderStroke(1.dp, if (isCurrent) AccentGreen else BorderSubtle)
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
                                        .background(CardDark)
                                        .border(1.dp, if (isCurrent) AccentGreen else BorderSubtle, RoundedCornerShape(8.dp)),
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
                                            color = if (isCurrent) AccentGreen else TextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Text(
                                    text = band.name,
                                    color = if (isCurrent) AccentGreen else TextPrimary,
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
                                    color = CardDark,
                                    border = BorderStroke(1.dp, AccentCyan)
                                ) {
                                    Text(
                                        text = if (band.logoBase64 == null) "+ Logo" else "Logo",
                                        color = AccentCyan,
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
                                        tint = AccentRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeBand != null) {
                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = "Playlist Spotify da Banda (${activeBand.name})",
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Ao salvar o link de uma playlist pública, as músicas são importadas automaticamente para o Setlist.",
                        color = TextSecondary,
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
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Criar Nova Banda",
                    color = AccentCyan,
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
                            .background(CardElevated)
                            .border(1.dp, AccentCyan, RoundedCornerShape(10.dp))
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
                            Text("+Logo", color = AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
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
                        Text("Fechar", color = AccentCyan, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** V7.7 — barra recolhida da referência do Spotify e, com músicas, o filtro do setlist. */
@Composable
private fun SetlistReferenceAndFilter(
    band: BandProfile, activeSongId: String?, query: String, onQuery: (String) -> Unit, onSavePlaylistUrl: (String) -> Unit
) {
    SetlistSpotifyTapToggle()
    val active = band.songs.firstOrNull { it.id == activeSongId }
    SetlistReferenceBar(band.spotifyPlaylistUrl, active?.id, active?.title, active?.spotifyUrl.orEmpty(), onSavePlaylistUrl)
    if (band.songs.isEmpty()) return
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = {
            Text(
                "Filtrar músicas já salvas neste setlist...",
                color = TextSecondary.copy(alpha = 0.7f),
                fontSize = 12.sp
            )
        },
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Clear, contentDescription = "Limpar", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        } else null,
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentCyan,
            unfocusedBorderColor = BorderSubtle,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    )
}
