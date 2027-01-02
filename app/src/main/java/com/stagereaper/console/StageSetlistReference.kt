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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** V7.7 — textos e regras da barra "Playlist do Setlist • Ouvir referência" (testados na JVM). */
internal object SetlistReference {
    const val TITLE = "Playlist do Setlist • Ouvir referência"
    /** V7.7.3: rótulo curto da linha recolhida (o seletor divide a mesma linha). */
    const val SHORT_TITLE = "Ref."
    /** V7.7.4: o card do Spotify abre expandido (preferência do usuário no S25); recolher continua pelo ▴/▾. */
    const val OPEN_BY_DEFAULT = true
    val expanded = mutableStateOf(OPEN_BY_DEFAULT)
    /** O card rola junto com a lista e nunca prende só 1 música na tela (v7.8d-1: fora do LazyColumn, ver [SetlistPortrait]). */
    const val SCROLLS_WITH_LIST = true
    const val PILL_DP = 32
    /** V7.7.3: só 2 ações com o bloco aberto (o ▴ já recolhe — "Ocultar" saiu). */
    val ACTIONS = listOf("Link", "Abrir no Spotify")

    /**
     * V7.7.3 (correção): a prévia só recarrega quando o embed pedido muda. Antes comparava com webView.url — o Spotify
     * reescreve a URL do embed (parâmetros/redirecionamento), então cada recomposição podia recarregar o player.
     */
    fun needsReload(lastLoaded: Any?, embedUrl: String): Boolean = lastLoaded != embedUrl

    /** V7.7.3 (correção): a prévia recebe só a mídia protegida (DRM do Spotify) — antes concedia tudo (até microfone/câmera). */
    fun allowedResources(requested: Array<String>?): Array<String> =
        requested.orEmpty().filter { it == android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }.toTypedArray()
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

    /** v7.8d-1 — ícone do Spotify de uma música: (música, música aberta naquele momento). Só muda a referência, não o Palco. */
    val picked = mutableStateOf<Pair<String, String?>?>(null)
    /** Contador: cada pedido rola a lista até o player. */
    val scrollRequest = androidx.compose.runtime.mutableIntStateOf(0)

    /** Música da referência: a do ícone, enquanto a música aberta não mudar; senão a aberta. */
    fun shownSong(songs: List<SetlistSong>, activeId: String?): SetlistSong? {
        val byIcon = picked.value?.takeIf { it.second == activeId }?.first
        return songs.firstOrNull { it.id == byIcon } ?: songs.firstOrNull { it.id == activeId }
    }

    /** Mostra o player com a música do ícone e volta ao topo. Não troca a música do Palco (o VS tocando não para). */
    fun onIcon(songId: String, activeId: String?) {
        picked.value = songId to activeId
        expanded.value = true
        scrollRequest.intValue++
    }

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
        picked.value = null
        onSelect(song)
        val m = load(ctx)
        if (previewUrl(m, song.spotifyUrl) != null) previewRequest.value = song.id to ((previewRequest.value?.second ?: 0) + 1)
        if (shouldOpenExternal(m, song.spotifyUrl)) openSpotifyInApp(ctx, song.spotifyUrl)
    }
}

/** V7.7.3: pílula `Só sel. | Prévia | App` (32 dp) dentro da linha recolhida do bloco do Spotify. */
@Composable
internal fun SetlistTapModePill() {
    val context = LocalContext.current
    remember { SetlistReference.load(context) }
    val current by SetlistReference.mode
    val shape = RoundedCornerShape(50)
    Row(Modifier.height(SetlistReference.PILL_DP.dp).clip(shape).background(CockpitTone.Card).border(1.dp, CockpitTone.Border, shape)) {
        for (m in SetlistReference.TapMode.entries) {
            val on = m == current
            Box(
                Modifier.height(SetlistReference.PILL_DP.dp).clip(shape).background(if (on) CockpitTone.Border else Color.Transparent)
                    .stagePress { SetlistReference.setMode(context, m) }.semantics { selected = on }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(m.label, color = if (on) CockpitTone.Mint else CockpitTone.Icon, fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1, softWrap = false)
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
 * V7.7.4 — referência do Spotify no Setlist: aberta por padrão (prévia + Link / Abrir no Spotify), recolhe pelo ▴/▾ —
 * sem botão Ocultar. É o item de topo da lista, então rola junto com as músicas. Só a playlist/álbum do setlist
 * (o vínculo Setlist ↔ VS continua manual e os botões Spotify / Letra / lápis de cada música não mudam).
 */
@Composable
internal fun SetlistReferenceBar(
    playlistUrl: String, songId: String?, songUrl: String, onSaveUrl: (String) -> Unit
) {
    // V7.7.4: aberto por padrão (o ▴/▾ recolhe); o estado vive no objeto e sobrevive à troca de aba
    var open by SetlistReference.expanded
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
        ReferenceHeader(open) { open = !open }
        if (open) ReferenceBody(playlistUrl, url, embed, onSaveUrl)
    }
}

/** v7.8d-1: a barra de referência com a música certa (ícone do Spotify ou música aberta). */
@Composable
internal fun SetlistReferenceHost(band: BandProfile, activeSongId: String?, onSaveUrl: (String) -> Unit) {
    val song = SetlistReference.shownSong(band.songs, activeSongId)
    SetlistReferenceBar(band.spotifyPlaylistUrl, song?.id, song?.spotifyUrl.orEmpty(), onSaveUrl)
}

/** V7.7.3 — linha recolhida (~42 dp): [logo] Ref. + seletor Só sel. | Prévia | App + ▾ (um card só). */
@Composable
private fun ReferenceHeader(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 42.dp).stagePress(haptic = false, onClick = onToggle).padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpotifyGlyph(18)
        Spacer(Modifier.width(8.dp))
        Text(SetlistReference.SHORT_TITLE, color = CockpitTone.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            modifier = Modifier.weight(1f))
        SetlistTapModePill()
        Spacer(Modifier.width(8.dp))
        Text(if (open) "▴" else "▾", color = CockpitTone.Icon, fontSize = 14.sp,
            modifier = Modifier.semantics { contentDescription = if (open) "Recolher o Spotify" else "Abrir o Spotify do Setlist" })
    }
}

/** Parte aberta: prévia + só Link e Abrir no Spotify (helper próprio: métodos curtos no DEX). */
@Composable
private fun ReferenceBody(playlistUrl: String, url: String, embed: String?, onSaveUrl: (String) -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (embed != null) SpotifyEmbedPlayer(embed) else Text(SetlistReference.HINT_EMPTY, color = CockpitTone.Icon, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReferenceAction(if (playlistUrl.isBlank()) "+ Link" else SetlistReference.ACTIONS[0], CockpitTone.Text) { editing = !editing }
            if (url.isNotBlank()) ReferenceAction(SetlistReference.ACTIONS[1], CockpitTone.Mint) { openSpotifyInApp(context, url) }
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

/** v7.8c-ui — encaixe do player embutido do Spotify (a página é do Spotify; aqui só a largura e o letreiro do título). */
internal object SpotifyFit {
    const val HEIGHT_DP = 80
    /** Abaixo desta largura a página do Spotify corta o botão ▶ (print do S25 deitado, ~251 dp). */
    const val MIN_WIDTH_DP = 300f
    fun scale(widthDp: Float): Float = if (widthDp <= 0f) 1f else (widthDp / MIN_WIDTH_DP).coerceIn(0.5f, 1f)

    /**
     * O título comprido é um letreiro da própria página: parado no meio do caminho ele perdia a 1ª letra ("HRILLER SET BASE").
     * Marca os letreiros (texto com esfumado ou classe "marquee") e desliga neles animação, deslocamento e esfumado, então o
     * texto volta ao começo; se a página do Spotify mudar, nada quebra.
     */
    const val STEADY_TITLE = "(function(){try{" +
        "var c=new CSSStyleSheet();c.replaceSync('[data-sr-steady],[data-sr-steady] *{animation:none!important;transform:none!important;" +
        "translate:none!important;transition:none!important;-webkit-mask-image:none!important;mask-image:none!important}');" +
        "document.adoptedStyleSheets=[].concat([].slice.call(document.adoptedStyleSheets||[]),c);" +
        "var fix=function(){var all=document.querySelectorAll('a,span,div,h1,h2,p');for(var i=0;i<all.length;i++){var e=all[i];" +
        "if(!e.textContent||e.querySelector('button,img,svg,input'))continue;var s=getComputedStyle(e);" +
        "var m=s.maskImage||s.webkitMaskImage;if((m&&m!=='none')||/marquee/i.test(String(e.className))){" +
        "e.setAttribute('data-sr-steady','');e.scrollLeft=0;}}};" +
        "[0,300,1200,3000,6000].forEach(function(t){setTimeout(fix,t);});" +
        "document.addEventListener('click',function(){setTimeout(fix,600);setTimeout(fix,2500);},true);" +
        "}catch(x){}})();"

    /** A página é montada em [MIN_WIDTH_DP] e encolhida por igual; escala da View nativa, que também corrige o ponto do toque. */
    fun apply(web: WebView, widthDp: Float) {
        val fit = scale(widthDp)
        val d = web.resources.displayMetrics.density
        web.layoutParams = FrameLayout.LayoutParams(Math.round(widthDp / fit * d), Math.round(HEIGHT_DP / fit * d))
        web.pivotX = 0f
        web.pivotY = 0f
        web.scaleX = fit
        web.scaleY = fit
    }
}

/** Prévia embutida do Spotify (a mesma WebView que ficava no Palco > VS). */
@Composable
internal fun SpotifyEmbedPlayer(embedUrl: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(SpotifyFit.HEIGHT_DP.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF121212))) {
        val widthDp = maxWidth.value
        AndroidView(
            factory = { ctx -> FrameLayout(ctx).apply { addView(spotifyWebView(ctx, embedUrl)) } },
            update = { frame ->
                val web = frame.getChildAt(0) as WebView
                SpotifyFit.apply(web, widthDp)
                if (SetlistReference.needsReload(web.tag, embedUrl)) { web.tag = embedUrl; web.loadUrl(embedUrl) }
            },
            onRelease = { frame ->
                runCatching {
                    val web = frame.getChildAt(0) as WebView
                    web.stopLoading()
                    web.loadUrl("about:blank")
                    frame.removeAllViews()
                    web.destroy()
                }
            },
            modifier = Modifier.matchParentSize()
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun spotifyWebView(ctx: Context, embedUrl: String): WebView = WebView(ctx).apply {
    contentDescription = "Player do Spotify"
    setBackgroundColor(android.graphics.Color.parseColor("#121212"))
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.mediaPlaybackRequiresUserGesture = false
    webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView?, url: String?) {
            view?.evaluateJavascript(SpotifyFit.STEADY_TITLE, null)
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest?) {
            val ok = SetlistReference.allowedResources(request?.resources)
            if (ok.isEmpty()) request?.deny() else request?.grant(ok)
        }
    }
    tag = embedUrl
    loadUrl(embedUrl)
}
