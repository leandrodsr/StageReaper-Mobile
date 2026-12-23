package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** V7.7 — textos e regras da barra "Playlist do Setlist • Ouvir referência" (testados na JVM). */
internal object SetlistReference {
    const val TITLE = "Playlist do Setlist • Ouvir referência"
    const val HINT_EMPTY = "Toque em Link e cole a playlist (ou álbum) do Spotify deste setlist."
    const val HINT_TRACK = "Aqui vai a playlist ou o álbum do setlist — o link de cada música fica no lápis da música."

    /** Só playlist/álbum entra aqui (o link de uma faixa é da música, no editor dela). */
    fun accepts(url: String): Boolean = isSpotifyCollectionUrl(url.trim())

    const val PREFS = "stagereaper_setlist_prefs"
    /** v7.7.1 (chave liga/desliga) — lida só para migrar: ligada vira [TapMode.APP]. */
    const val KEY_OPEN_SPOTIFY = "open_spotify_on_tap"
    const val KEY_TAP_MODE = "tap_mode"

    /** V7.7.2 — o que um toque na música faz além de selecionar. */
    enum class TapMode(val label: String) { SELECT("Só sel."), PREVIEW("Prévia"), APP("App") }

    /** Modo atual na tela (persistido em [PREFS]); padrão Só sel. — no show, tocar a música não abre nada. */
    val mode = mutableStateOf(TapMode.SELECT)
    private var loaded = false

    /** Pedido de prévia (música, contador): a barra de referência abre e carrega a faixa daquela música. */
    val previewRequest = mutableStateOf<Pair<String, Int>?>(null)

    fun parseMode(saved: String?, legacyOpenApp: Boolean): TapMode =
        TapMode.entries.firstOrNull { it.name == saved } ?: if (legacyOpenApp) TapMode.APP else TapMode.SELECT

    fun load(ctx: Context): TapMode {
        if (!loaded) {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            mode.value = parseMode(p.getString(KEY_TAP_MODE, null), p.getBoolean(KEY_OPEN_SPOTIFY, false))
            loaded = true
        }
        return mode.value
    }

    fun setMode(ctx: Context, m: TapMode) {
        mode.value = m
        loaded = true
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TAP_MODE, m.name).apply()
    }

    /** Link próprio de FAIXA (spotify:track:… ou open.spotify.com/…/track/…); playlist/álbum da música não contam. */
    fun isTrackUrl(url: String): Boolean = StageStudioExtensions.toSpotifyEmbedUrl(url)?.contains("/embed/track/") == true

    /** Prévia: o embed da faixa (open.spotify.com/embed/track/{id}); sem link de faixa, null (só a seleção acontece). */
    fun previewUrl(m: TapMode, songUrl: String): String? =
        if (m == TapMode.PREVIEW && isTrackUrl(songUrl)) StageStudioExtensions.toSpotifyEmbedUrl(songUrl) else null

    /** O que a referência toca: o link da música selecionada; sem ele, a playlist do setlist. */
    fun referenceUrl(songUrl: String, playlistUrl: String): String = songUrl.trim().ifBlank { playlistUrl.trim() }

    /** App: abre o Spotify externo só com o modo App E a música com link próprio de faixa (nunca a playlist inteira). */
    fun shouldOpenExternal(m: TapMode, songUrl: String): Boolean = m == TapMode.APP && isTrackUrl(songUrl)

    /**
     * V7.7.2 — toque na música do Setlist: sempre a seleção universal (Palco, Letra, Mapa; o VS só pelo vínculo manual —
     * quem resolve é o onSelect de sempre). Prévia: abre o mini player na faixa da música; App: o Spotify externo.
     */
    fun onTap(ctx: Context, song: SetlistSong, onSelect: (SetlistSong) -> Unit) {
        onSelect(song)
        val m = load(ctx)
        if (previewUrl(m, song.spotifyUrl) != null) previewRequest.value = song.id to ((previewRequest.value?.second ?: 0) + 1)
        if (shouldOpenExternal(m, song.spotifyUrl)) openSpotifyInApp(ctx, song.spotifyUrl)
    }
}

/** V7.7.2: seletor compacto `Só sel. | Prévia | App` (pílula de 32 dp na paleta do Cockpit). */
@Composable
internal fun SetlistTapModeSelector() {
    val context = LocalContext.current
    remember { SetlistReference.load(context) }
    val current by SetlistReference.mode
    val shape = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        SpotifyGlyph(16)
        Spacer(Modifier.width(8.dp))
        Text("Ao tocar", color = CockpitTone.Icon, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Row(Modifier.height(32.dp).clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape)) {
            for (m in SetlistReference.TapMode.entries) {
                val on = m == current
                Box(
                    Modifier.height(32.dp).clip(shape).background(if (on) CockpitTone.Border else Color.Transparent)
                        .stagePress { SetlistReference.setMode(context, m) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(m.label, color = if (on) CockpitTone.Mint else CockpitTone.Icon, fontSize = 12.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** V7.7.1: logo limpo do Spotify (círculo verde com os 3 arcos), desenhado — sem arte de terceiros embutida. */
@Composable
internal fun SpotifyGlyph(sizeDp: Int) {
    Canvas(Modifier.size(sizeDp.dp)) {
        drawCircle(CockpitTone.Mint)
        val w = size.width
        val stroke = w * 0.085f
        for ((k, y) in listOf(0.36f, 0.53f, 0.68f).withIndex()) {
            val half = w * (0.30f - 0.05f * k)
            val top = w * y
            drawArc(CockpitTone.Card, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(w / 2f - half, top), size = Size(2 * half, half * 0.9f),
                style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
    }
}

/**
 * V7.7 — referência do Spotify no Setlist (saiu do Palco > VS): recolhida por padrão numa barra fina escura; ao tocar
 * abre a prévia já existente e as ações Link / Ocultar / Abrir Completo na paleta escura. Só a playlist/álbum do setlist
 * (o vínculo Setlist ↔ VS continua manual e os botões Spotify / Letra / lápis de cada música não mudam).
 */
@Composable
internal fun SetlistReferenceBar(
    playlistUrl: String, songId: String?, songTitle: String?, songUrl: String, onSaveUrl: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val url = SetlistReference.referenceUrl(songUrl, playlistUrl)
    val embed = remember(url) { StageStudioExtensions.toSpotifyEmbedUrl(url) }
    // V7.7.2: só no modo Prévia o toque numa música com faixa abre e carrega o mini player (Só sel./App não mexem aqui)
    val request by SetlistReference.previewRequest
    LaunchedEffect(request) { if (request != null && request?.first == songId) open = true }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ReferenceHeader(open, songTitle.takeIf { songUrl.isNotBlank() }) { open = !open }
        if (open) ReferenceBody(playlistUrl, url, embed, onSaveUrl) { open = false }
    }
}

/** Linha recolhida: ícone verde sutil + "Playlist do Setlist • Ouvir referência" + chevron. */
@Composable
private fun ReferenceHeader(open: Boolean, playing: String?, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).stagePress(onClick = onToggle).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpotifyGlyph(18)
        Spacer(Modifier.width(10.dp))
        Text(playing?.let { "Referência • $it" } ?: SetlistReference.TITLE, color = CockpitTone.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(if (open) "▴" else "▾", color = CockpitTone.Icon, fontSize = 14.sp)
    }
}

/** Parte aberta: prévia + ações; Link abre a edição (helper próprio: métodos curtos no DEX). */
@Composable
private fun ReferenceBody(playlistUrl: String, url: String, embed: String?, onSaveUrl: (String) -> Unit, onHide: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (embed != null) SpotifyEmbedPlayer(embed) else Text(SetlistReference.HINT_EMPTY, color = CockpitTone.Icon, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReferenceAction(if (playlistUrl.isBlank()) "+ Link" else "Link", CockpitTone.Text) { editing = !editing }
            ReferenceAction("Ocultar", CockpitTone.Text) { editing = false; onHide() }
            if (url.isNotBlank()) ReferenceAction("Abrir Completo", CockpitTone.Mint) { openSpotifyInApp(context, url) }
        }
        if (editing) ReferenceEditor(playlistUrl, onSaveUrl) { editing = false }
    }
}

/** Edição do link: só playlist/álbum salva (o link de uma faixa é da música, no lápis dela). */
@Composable
private fun ReferenceEditor(playlistUrl: String, onSaveUrl: (String) -> Unit, onClose: () -> Unit) {
    var draft by remember(playlistUrl) { mutableStateOf(playlistUrl) }
    StageTextField(value = draft, onValueChange = { draft = it }, label = "Playlist ou álbum do Spotify",
        placeholder = "https://open.spotify.com/playlist/...")
    val ok = SetlistReference.accepts(draft)
    if (!ok && draft.isNotBlank()) Text(SetlistReference.HINT_TRACK, color = CockpitTone.Icon, fontSize = 11.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReferenceAction("Cancelar", CockpitTone.Icon) { draft = playlistUrl; onClose() }
        if (ok) ReferenceAction("Salvar", CockpitTone.Mint) { onSaveUrl(draft.trim()); onClose() }
    }
}

@Composable
private fun ReferenceAction(text: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.heightIn(min = 36.dp).clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape)
            .stagePress(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp))
}

/** Prévia embutida do Spotify (a mesma WebView que ficava no Palco > VS). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SpotifyEmbedPlayer(embedUrl: String) {
    Box(Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF121212))) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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
            update = { webView -> if (webView.url != embedUrl) webView.loadUrl(embedUrl) },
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
