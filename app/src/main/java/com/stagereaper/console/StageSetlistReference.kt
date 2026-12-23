package com.stagereaper.console

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
}

/**
 * V7.7 — referência do Spotify no Setlist (saiu do Palco > VS): recolhida por padrão numa barra fina escura; ao tocar
 * abre a prévia já existente e as ações Link / Ocultar / Abrir Completo na paleta escura. Só a playlist/álbum do setlist
 * (o vínculo Setlist ↔ VS continua manual e os botões Spotify / Letra / lápis de cada música não mudam).
 */
@Composable
internal fun SetlistReferenceBar(playlistUrl: String, onSaveUrl: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val embed = remember(playlistUrl) { StageStudioExtensions.toSpotifyEmbedUrl(playlistUrl) }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ReferenceHeader(open) { open = !open }
        if (open) ReferenceBody(playlistUrl, embed, onSaveUrl) { open = false }
    }
}

/** Linha recolhida: ícone verde sutil + "Playlist do Setlist • Ouvir referência" + chevron. */
@Composable
private fun ReferenceHeader(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).stagePress(onClick = onToggle).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(CockpitTone.Mint), contentAlignment = Alignment.Center) {
            Text("≋", color = CockpitTone.Card, fontSize = 11.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(10.dp))
        Text(SetlistReference.TITLE, color = CockpitTone.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(if (open) "▴" else "▾", color = CockpitTone.Icon, fontSize = 14.sp)
    }
}

/** Parte aberta: prévia + ações; Link abre a edição (helper próprio: métodos curtos no DEX). */
@Composable
private fun ReferenceBody(playlistUrl: String, embed: String?, onSaveUrl: (String) -> Unit, onHide: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (embed != null) SpotifyEmbedPlayer(embed) else Text(SetlistReference.HINT_EMPTY, color = CockpitTone.Icon, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReferenceAction(if (playlistUrl.isBlank()) "+ Link" else "Link", CockpitTone.Text) { editing = !editing }
            ReferenceAction("Ocultar", CockpitTone.Text) { editing = false; onHide() }
            if (playlistUrl.isNotBlank()) ReferenceAction("Abrir Completo", CockpitTone.Mint) { openSpotifyInApp(context, playlistUrl) }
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
