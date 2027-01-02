package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.7.3 — medidas do Setlist compacto (4–6 músicas na tela em pé; testadas na JVM). */
internal object SetlistCompact {
    const val HEADER_DP = 34
    const val ACTION_DP = 34
    const val SEARCH_DP = 42
    const val SPOTIFY_COLLAPSED_DP = 42
    const val CARD_MIN_DP = 64
    const val CARD_MAX_DP = 70
    const val GAP_DP = 8
    const val LIST_PAD_DP = 12

    /** Na coluna estreita (deitado) "SETLIST •" sai: a aba já diz, e o nome da banda aparecia "THRI…". */
    fun title(bandName: String, count: Int, narrow: Boolean = false): String = (if (narrow) "" else "SETLIST • ") + "${bandName.uppercase()} ($count)"

    /** Deitado com o teclado aberto sobra menos de meia tela: fica só a busca (o título sai), e o campo aparece inteiro. */
    fun searchOnly(landscape: Boolean, searching: Boolean, keyboardPx: Int): Boolean = landscape && searching && keyboardPx > 0
    fun searchHint(count: Int): String = "Buscar nas $count músicas..."

    /** Linha 2 do card: "Artista • 170 BPM" (vazio vira só o que existir). */
    fun subtitle(artist: String, bpm: String?): String = listOfNotNull(artist.takeIf { it.isNotBlank() }, bpm?.takeIf { it.isNotBlank() })
        .joinToString(" • ")

    /** Altura do chrome acima da lista (cabeçalho + busca + Spotify recolhido + espaços). */
    fun chromeDp(): Int = LIST_PAD_DP + HEADER_DP + GAP_DP + SEARCH_DP + GAP_DP + SPOTIFY_COLLAPSED_DP + GAP_DP

    /** Quantos cards inteiros cabem numa área de [heightDp]. */
    fun visibleCards(heightDp: Int): Int = ((heightDp - chromeDp()) + GAP_DP) / (CARD_MAX_DP + GAP_DP)
}

/** Cabeçalho (1 linha) + busca + bloco único do Spotify — fora do lambda do SetlistTab (dex-guard). */
@Composable
internal fun SetlistHeaderBlock(
    band: BandProfile, activeSongId: String?, query: String, onQuery: (String) -> Unit,
    onSyncPlaylistNow: (String) -> Unit, onOpenOnlineSearch: () -> Unit, onNewSong: () -> Unit, onSavePlaylistUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(SetlistCompact.GAP_DP.dp)) {
        SetlistTopBlock(band, query, onQuery, onSyncPlaylistNow, onOpenOnlineSearch, onNewSong)
        SetlistReferenceHost(band, activeSongId, onSavePlaylistUrl)
    }
}

/** Título com os números do repertório, Desfazer (quando houver) e busca — o que fica fixo em pé. */
@Composable
internal fun SetlistTopBlock(
    band: BandProfile, query: String, onQuery: (String) -> Unit, onSyncPlaylistNow: (String) -> Unit, onOpenOnlineSearch: () -> Unit,
    onNewSong: () -> Unit
) {
    var searching by remember { mutableStateOf(false) }
    val searchOnly = SetlistCompact.searchOnly(LocalStageWindow.current.landscape, searching, WindowInsets.ime.getBottom(LocalDensity.current))
    Column(verticalArrangement = Arrangement.spacedBy(SetlistCompact.GAP_DP.dp)) {
        if (!searchOnly) SetlistTitleRow(band, onSyncPlaylistNow, onOpenOnlineSearch, onNewSong)
        VsMismatchNotice()
        SetlistUndoBar(band.id)
        if (band.songs.isNotEmpty()) SetlistSearchField(band.songs.size, query, onQuery) { searching = it }
    }
}

@Composable
private fun SetlistTitleRow(band: BandProfile, onSync: (String) -> Unit, onOnline: () -> Unit, onNew: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(SetlistCompact.HEADER_DP.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(SetlistCompact.title(band.name, band.songs.size, LocalStageWindow.current.landscape), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SetlistTotalsLine(band)
        }
        if (isSpotifyCollectionUrl(band.spotifyPlaylistUrl)) {
            SetlistRoundAction(Icons.Default.Refresh, "Sincronizar a playlist", AccentGreen) { onSync(band.spotifyPlaylistUrl) }
        }
        SetlistPillAction(Icons.Default.Search, "Online", AccentCyan, onOnline)
        SetlistRoundAction(Icons.Default.Add, "Nova música", Color.Black, AccentGreen, onNew)
    }
}

/** "7/40 prontas · 28 min (7 VS)" (só leitura do vínculo manual). */
@Composable
private fun SetlistTotalsLine(band: BandProfile) {
    if (band.songs.isEmpty()) return
    val text = remember(band.songs, band.vsLibrary) { SetlistPlan.summary(SetlistPlan.totals(band)) }
    Text(text, color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SetlistRoundAction(icon: ImageVector, label: String, tint: Color, fill: Color = CockpitTone.Card, onClick: () -> Unit) {
    Box(
        Modifier.size(SetlistCompact.ACTION_DP.dp).clip(CircleShape).background(fill)
            .then(if (fill == CockpitTone.Card) Modifier.border(1.dp, CockpitTone.Border, CircleShape) else Modifier)
            .stagePress(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun SetlistPillAction(icon: ImageVector, text: String, tint: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(SetlistCompact.ACTION_DP.dp).clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape)
            .stagePress(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Busca de 42 dp (o OutlinedTextField do Material tem 56 dp de mínimo). */
@Composable
private fun SetlistSearchField(count: Int, query: String, onQuery: (String) -> Unit, onFocus: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().height(SetlistCompact.SEARCH_DP.dp).onFocusChanged { onFocus(it.hasFocus) }.clip(shape).background(CockpitTone.Card)
            .border(1.dp, CockpitTone.Border, shape).padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Search, contentDescription = null, tint = CockpitTone.Icon, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        SearchInput(count, query, onQuery, Modifier.weight(1f))
        if (query.isNotEmpty()) SearchClear { onQuery("") }
    }
}

@Composable
private fun SearchInput(count: Int, query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) Text(SetlistCompact.searchHint(count), color = CockpitTone.Icon.copy(alpha = 0.75f), fontSize = 13.sp, lineHeight = 17.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(query, onQuery, singleLine = true, cursorBrush = SolidColor(AccentCyan),
            textStyle = TextStyle(color = CockpitTone.Text, fontSize = 13.sp), modifier = Modifier.fillMaxWidth()
                .semantics { contentDescription = SetlistCompact.searchHint(count) })
    }
}

@Composable
private fun SearchClear(onClear: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).stagePress(onClick = onClear).semantics { contentDescription = "Limpar a busca" },
        contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Clear, contentDescription = null, tint = CockpitTone.Icon, modifier = Modifier.size(18.dp))
    }
}

/**
 * Card de música compacto (64–70 dp): título (1 linha) + "Artista • BPM" à esquerda; à direita, numa linha só, os
 * atalhos curtos ▶ VS (se vinculado — o vínculo continua manual), Spotify, Letra e o lápis.
 */
@Composable
internal fun SetlistCompactSongCard(
    song: SetlistSong, band: BandProfile, activeSongId: String?, recordingsList: List<java.io.File>,
    onSelectSong: (SetlistSong) -> Unit, onQuickLoadVs: (SetlistSong) -> Unit, onQuickOpenSpotify: (SetlistSong) -> Unit,
    onEditSong: (SetlistSong) -> Unit
) {
    val linkedVs = band.vsLibrary.firstOrNull { it.id == song.vsTrackId }
    val hasLinkedRecording = song.linkedRecordingFileName?.let { fn -> recordingsList.any { it.name == fn && it.exists() } } == true
    val selected = song.id == activeSongId
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = SetlistCompact.CARD_MIN_DP.dp).clip(shape)
            .background(if (selected) CardElevated else CardDark)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) AccentGreen else BorderSubtle, shape)
            .stagePress { SetlistReference.onTap(context, song, onSelectSong) }.semantics { this.selected = selected }
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StageTrackColors.of(song.colorTag)?.let { SongColorBar(it) }
        Column(Modifier.weight(1f)) {
            Text(song.title.ifBlank { "Sem título" }, color = if (selected) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold,
                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(SetlistCompact.subtitle(song.artist, song.displayBpmLabel(linkedVs)), color = TextSecondary, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            SongCardNote(song, selected)
            if (selected) SelectedSongRow(song, SetlistPlan.stageLink(song, band, hasLinkedRecording), onQuickLoadVs)
        }
        Spacer(Modifier.width(6.dp))
        SongCardActions(song, band, linkedVs != null || hasLinkedRecording, selected && linkedVs != null, onSelectSong, onQuickLoadVs, onQuickOpenSpotify, onEditSong)
    }
}

/** v7.8e: só na música selecionada. Com VS vinculado, o botão que leva ao Palco; sem, um selo que não leva a lugar nenhum. */
@Composable
private fun SelectedSongRow(song: SetlistSong, link: SetlistPlan.StageLink, onPalco: (SetlistSong) -> Unit) {
    if (link == SetlistPlan.StageLink.RECORDING) return
    if (link == SetlistPlan.StageLink.CLICK_ONLY) {
        Text("Sem VS · só Click", color = TextSecondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp)
            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        return
    }
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.padding(top = 6.dp).height(40.dp).clip(shape).background(AccentCyan).stagePress { onPalco(song) }
        .semantics { contentDescription = "Abrir ${song.title.ifBlank { "a música" }} no Palco" }.padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center) {
        Text("► Palco", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
    }
}

/** 3ª linha (só quando existe): seção atual da música aberta e a nota curta. O card continua dentro dos 70 dp. */
@Composable
private fun SongCardNote(song: SetlistSong, selected: Boolean) {
    val line = SetlistPlan.cardLine(if (selected) StageSections.current else null, song.note) ?: return
    Text(line, color = AccentAmber, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Tarja da cor escolhida nos ajustes da música. */
@Composable
private fun SongColorBar(color: Color) {
    Box(Modifier.padding(end = 8.dp).width(4.dp).height(36.dp).clip(RoundedCornerShape(50)).background(color))
}

@Composable
private fun SongCardActions(
    song: SetlistSong, band: BandProfile, hasAudio: Boolean, palcoShown: Boolean, onSelectSong: (SetlistSong) -> Unit,
    onQuickLoadVs: (SetlistSong) -> Unit, onQuickOpenSpotify: (SetlistSong) -> Unit, onEditSong: (SetlistSong) -> Unit
) {
    val name = song.title.ifBlank { "música sem título" }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hasAudio && !palcoShown) SongChip("▶ VS", "Carregar o VS de $name", AccentCyan) { onQuickLoadVs(song) }
        if (song.spotifyUrl.isNotBlank() || band.spotifyPlaylistUrl.isNotBlank()) {
            Box(Modifier.size(34.dp).clip(CircleShape).stagePress { onQuickOpenSpotify(song) }.semantics { contentDescription = "Mostrar $name no player do Spotify" },
                contentAlignment = Alignment.Center) { SpotifyGlyph(20) }
        }
        val karaoke = song.syncedLines.isNotEmpty() && hasAudio
        if (karaoke || song.lyricsAndChords.isNotBlank()) SongChip("Letra", "Abrir a letra de $name", if (karaoke) AccentAmber else TextSecondary) { onSelectSong(song) }
        Box(Modifier.size(34.dp).clip(CircleShape).stagePress { onEditSong(song) }.semantics { contentDescription = "Editar $name" },
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Edit, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SongChip(text: String, spoken: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.height(28.dp).clip(shape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.6f), shape)
        .stagePress(onClick = onClick).semantics { contentDescription = spoken }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, color = color, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
