package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** v7.8d-1 — regras da barrinha fixa do Spotify e do player que acompanha a rolagem sem ser destruído. */
internal object SpotifyMiniBar {
    const val HEIGHT_DP = 46
    const val TOP = "↑ Player"
    const val OPEN = "Abrir"

    /** Só em Prévia, com link para tocar e o card inteiro fora da tela. */
    fun visible(mode: SetlistReference.TapMode, hasPlayer: Boolean, cardOffScreen: Boolean): Boolean =
        mode == SetlistReference.TapMode.PREVIEW && hasPlayer && cardOffScreen

    /** O espaço reservado ao card é o item 0 da lista: saiu inteiro quando o 1º item visível já é outro. */
    fun cardOffScreen(firstVisible: Int): Boolean = firstVisible > 0

    /** Posição vertical do card: anda junto com o item 0; depois fica estacionado logo acima da área visível. */
    fun cardY(firstVisible: Int, offsetPx: Int, cardPx: Int): Int = if (cardOffScreen(firstVisible)) -cardPx else -offsetPx

    fun title(song: SetlistSong?): String = song?.takeIf { it.spotifyUrl.isNotBlank() }?.title?.ifBlank { null } ?: "Playlist do setlist"
}

/** Lista em pé: título e busca fixos; o card do Spotify rola com as músicas, mas mora fora da lista (o WebView não morre). */
@Composable
internal fun SetlistPortrait(
    band: BandProfile, activeSongId: String?, hasSongs: Boolean, songs: List<SetlistSong>, top: @Composable () -> Unit,
    empty: @Composable () -> Unit, card: @Composable (SetlistSong) -> Unit, onSavePlaylistUrl: (String) -> Unit
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val toTop: () -> Unit = { scope.launch { state.animateScrollToItem(0) } }
    ReferenceScrollRequests(toTop)
    Column(Modifier.fillMaxSize().padding(horizontal = SetlistCompact.LIST_PAD_DP.dp).padding(top = SetlistCompact.LIST_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(SetlistCompact.GAP_DP.dp)) {
        top()
        SetlistMiniBarSlot(band, activeSongId, state, toTop)
        SongsWithReference(band, activeSongId, state, hasSongs, songs, empty, card, onSavePlaylistUrl, Modifier.weight(1f))
    }
}

/** O ícone do Spotify de uma música pede a volta ao topo. */
@Composable
private fun ReferenceScrollRequests(toTop: () -> Unit) {
    val n by SetlistReference.scrollRequest
    val seen = remember { intArrayOf(n) }
    androidx.compose.runtime.LaunchedEffect(n) { if (n != seen[0]) { seen[0] = n; toTop() } }
}

@Composable
private fun SongsWithReference(
    band: BandProfile, activeSongId: String?, state: LazyListState, hasSongs: Boolean, songs: List<SetlistSong>,
    empty: @Composable () -> Unit, card: @Composable (SetlistSong) -> Unit, onSavePlaylistUrl: (String) -> Unit, modifier: Modifier
) {
    var cardPx by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxWidth().clipToBounds()) {
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = SetlistCompact.LIST_PAD_DP.dp),
            verticalArrangement = Arrangement.spacedBy(SetlistCompact.GAP_DP.dp)) {
            item(key = "referencia") { Spacer(Modifier.height(with(LocalDensity.current) { cardPx.toDp() })) }
            if (!hasSongs) item(key = "vazio") { empty() } else {
                items(songs, key = { it.id }) { card(it) }
                item(key = "exportar") { SetlistExportRow(band) }
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, SpotifyMiniBar.cardY(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, cardPx)) }
                .onSizeChanged { cardPx = it.height }
                .scrollable(state, Orientation.Vertical, reverseDirection = true)
        ) { SetlistReferenceHost(band, activeSongId, onSavePlaylistUrl) }
    }
}

@Composable
private fun SetlistMiniBarSlot(band: BandProfile, activeSongId: String?, state: LazyListState, onTop: () -> Unit) {
    val off by remember { derivedStateOf { SpotifyMiniBar.cardOffScreen(state.firstVisibleItemIndex) } }
    val song = SetlistReference.shownSong(band.songs, activeSongId)
    val url = SetlistReference.referenceUrl(song?.spotifyUrl.orEmpty(), band.spotifyPlaylistUrl)
    val playable = remember(url) { StageStudioExtensions.toSpotifyEmbedUrl(url) != null }
    if (!SpotifyMiniBar.visible(SetlistReference.mode.value, playable, off)) return
    val context = LocalContext.current
    SpotifyMiniRow(SpotifyMiniBar.title(song), onTop) { openSpotifyInApp(context, url) }
}

@Composable
private fun SpotifyMiniRow(title: String, onTop: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().height(SpotifyMiniBar.HEIGHT_DP.dp).stageEnter().clip(shape).background(CockpitTone.Card)
            .border(1.dp, CockpitTone.Border, shape).padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SpotifyGlyph(18)
        Text(title, color = CockpitTone.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp))
        MiniAction(SpotifyMiniBar.TOP, "Voltar ao player do Spotify", CockpitTone.Mint, onTop)
        MiniAction(SpotifyMiniBar.OPEN, "Abrir no app do Spotify", CockpitTone.Text, onOpen)
    }
}

@Composable
private fun MiniAction(text: String, spoken: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(Modifier.height(SpotifyMiniBar.HEIGHT_DP.dp).clip(RoundedCornerShape(10.dp)).stagePress(onClick = onClick)
        .semantics { contentDescription = spoken }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** "“X” removida  ↺ Desfazer  ✕": fica até usar, dispensar ou mudar outra coisa. */
@Composable
internal fun SetlistUndoBar(bandId: String) {
    val step = SetlistUndo.last?.takeIf { it.bandId == bandId } ?: return
    Row(Modifier.fillMaxWidth().height(44.dp).stageEnter(), verticalAlignment = Alignment.CenterVertically) {
        // a barra aparece sozinha: o TalkBack avisa sem o músico ter de achar
        Text(step.label, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        MiniAction("↺ Desfazer", "Desfazer: ${step.label}", AccentAmber) { SetlistCommands.edit?.invoke { SetlistUndo.undo(it) } }
        MiniAction("✕", "Dispensar", CockpitTone.Icon) { SetlistUndo.clear() }
    }
}
